package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import androidx.work.*
import com.kanso.podcast.data.db.PodcastEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import java.util.concurrent.TimeUnit

class AutomationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val repo = KansoRepository.get(applicationContext)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { runCatching {
        val automation = applicationContext.getSharedPreferences("automation", 0)
        AutomationHistory.recent(applicationContext)
        val podcasts = repo.podcastList()
        val fresh = refreshInBatches(podcasts) { p ->
            val result = repo.refreshNew(p.toModel())
            result.onFailure { failure ->
                if (failure is CancellationException) throw failure
                AutomationHistory.record(applicationContext, "error", p.title, "No se pudo actualizar el feed; se conservan los episodios guardados.")
            }
            p to result.getOrDefault(emptyList())
        }
        fresh.filter { (p, ids) -> p.notifyNewEpisodes && ids.isNotEmpty() }.forEach { (p, ids) ->
            val titles = ids.mapNotNull { repo.episode(it) }.sortedByDescending { it.publishedAt }.map { it.title }
            NewEpisodeNotifier.notify(applicationContext, p.feedUrl, p.title, titles)
        }
        queueNew(fresh, automation.getString("auto_queue", null))
        deleteExpired(automation.getInt("delete_days", 7))
        val overLimit = KansoStorage.enforceLimit(applicationContext)
        if (!overLimit) downloadNewest(podcasts, automation.getInt("download_count", 0))
        else {
            automation.edit().putString("download_status", "Automáticas en espera: se alcanzó el límite de almacenamiento").apply()
            AutomationHistory.record(applicationContext, "rule", "Descargas automáticas en espera", "Se alcanzó el límite de almacenamiento; se conservan los archivos protegidos.")
        }
        Result.success()
    }.getOrElse {
        if (it is CancellationException) throw it
        AutomationHistory.record(applicationContext, "error", "Revisión automática incompleta", "No se pudo terminar la revisión. Android volverá a intentarlo.")
        Result.retry()
    } }

    /** Hands new episodes to the playback service, which owns the live queue (see KansoPlaybackService.consumeAutoQueue). */
    private suspend fun queueNew(fresh: List<Pair<PodcastEntity, List<String>>>, global: String?) {
        val pending = fresh.flatMap { (p, ids) ->
            val mode = AutoQueueMode.resolve(p.autoQueue, global)
            if (mode == AutoQueueMode.NONE) emptyList() else ids.map { com.kanso.podcast.data.db.AutoQueuePending(it, mode == AutoQueueMode.START) }
        }
        if (pending.isNotEmpty()) repo.addAutoQueue(pending)
    }

    private suspend fun downloadNewest(podcasts: List<PodcastEntity>, globalCount: Int) {
        val seenPrefs = applicationContext.getSharedPreferences("auto_downloaded", 0)
        // Ordered (oldest first) so trimming keeps the most recent URLs.
        val seen = LinkedHashSet<String>().apply {
            seenPrefs.getString("urls_ordered", null)?.let { raw -> runCatching { JSONArray(raw).let { a -> for (i in 0 until a.length()) add(a.getString(i)) } } }
                ?: addAll(seenPrefs.getStringSet("urls", emptySet()) ?: emptySet())
        }
        val prefs = applicationContext.getSharedPreferences("automation", 0)
        val rows = repo.downloadRows()
        val known = rows.associateBy { it.download.downloadId }
        val localIds = EpisodeDownloads.availableEpisodeIds(applicationContext, rows.map { it.download.episodeId }.toSet())
        val counts = mutableMapOf<String, Int>()
        val activeUrls = mutableSetOf<String>()
        rows.filter { it.download.episodeId in localIds }.forEach { row ->
            row.podcastFeedUrl?.let { counts[it] = counts.getOrDefault(it, 0) + 1 }
            activeUrls += row.download.sourceUrl
        }
        var pendingBytes = 0L
        val manager = applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.query(DownloadManager.Query()).use { cursor ->
            val id = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val status = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val total = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val downloaded = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            while (cursor.moveToNext()) {
                val row = known[cursor.getLong(id)] ?: continue
                val inFlight = cursor.getInt(status) in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)
                if (inFlight && row.download.episodeId !in localIds) row.podcastFeedUrl?.let { counts[it] = counts.getOrDefault(it, 0) + 1 }
                if (inFlight) activeUrls += row.download.sourceUrl
                if (inFlight) pendingBytes += if (cursor.getLong(total) > 0) (cursor.getLong(total) - cursor.getLong(downloaded)).coerceAtLeast(0) else AUTO_AUDIO_ESTIMATE
            }
        }
        val candidates = podcasts.flatMap { podcast ->
            val count = podcast.autoDownloadCount ?: globalCount
            if (count <= 0) emptyList() else repo.newestUnplayed(podcast.feedUrl, count).map { row ->
                row.episode.let { AutomaticCandidate(it.id, it.audioUrl, it.title, podcast.feedUrl, podcast.title) }
            }
        }
        val dir = applicationContext.getExternalFilesDir(android.os.Environment.DIRECTORY_PODCASTS)
        val report = KansoStorage.report(applicationContext)
        val reserve = prefs.getInt("reserve_free_mb", 512).coerceIn(0, 2048) * 1024L * 1024
        val budget = automaticBudget(dir?.usableSpace ?: 0, reserve, report.totalBytes, report.limitBytes, pendingBytes)
        val plan = planAutomaticDownloads(candidates, counts, seen + activeUrls, prefs.getInt("auto_max_per_podcast", 0).coerceIn(0, 30), budget)
        var requested = 0
        var failed = 0
        plan.selected.forEach { item ->
            try {
                val id = EpisodeDownloads.enqueue(applicationContext, item.id, item.url, item.title, item.podcast)
                val own = podcasts.firstOrNull { it.feedUrl == item.feed }?.autoDownloadCount != null
                AutomationHistory.record(applicationContext, "download_requested", item.title, if (own) "Regla de descargas propia de ${item.podcast}." else "Regla general de descargas · ${item.podcast}.", id)
                seen += item.url; requested++
            } catch (failure: Exception) { if (failure is CancellationException) throw failure; failed++ }
        }
        prefs.edit().putString("download_status", "$requested descargas solicitadas · ${plan.capped} por máximo por podcast · ${plan.spaceLimited} por espacio" + if (failed > 0) " · $failed no se pudieron solicitar" else "").apply()
        if (plan.capped > 0 || plan.spaceLimited > 0 || failed > 0) AutomationHistory.record(applicationContext, "rule", "Resultado de descargas automáticas", "${plan.capped} omitidas por máximo por podcast · ${plan.spaceLimited} por espacio · $failed no se pudieron solicitar.")
        seenPrefs.edit().putString("urls_ordered", JSONArray(seen.toList().takeLast(500)).toString()).remove("urls").apply()
    }

    /** Removes downloads older than [days] only for episodes already played and not marked favorite. 0 = never. */
    private suspend fun deleteExpired(days: Int) {
        if (days <= 0) return
        val manager = applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val candidates = KansoStorage.report(applicationContext).items.filter(KansoStorage::cleanable)
        for (item in candidates) {
            val modified = manager.query(DownloadManager.Query().setFilterById(item.downloadId)).use { c ->
                if (c.moveToFirst()) c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)) else Long.MAX_VALUE
            }
            val lastPlayed = repo.episode(item.episodeId)?.lastPlayedAt ?: Long.MAX_VALUE
            if (maxOf(modified, lastPlayed) < cutoff) KansoStorage.delete(applicationContext, listOf(item), protect = true,
                automaticReason = "Borrado automático por antigüedad · escuchado, no favorito ni protegido · sin actividad reciente en $days días")
        }
    }
    companion object {
        fun ensureScheduled(context: Context, wifiOnly: Boolean) = enqueuePeriodic(context, wifiOnly, ExistingPeriodicWorkPolicy.KEEP)
        fun schedule(context: Context, wifiOnly: Boolean) {
            enqueuePeriodic(context, wifiOnly, ExistingPeriodicWorkPolicy.UPDATE)
        }
        private fun enqueuePeriodic(context: Context, wifiOnly: Boolean, policy: ExistingPeriodicWorkPolicy) {
            val constraints = Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<AutomationWorker>(6, TimeUnit.HOURS).setInitialDelay(30, TimeUnit.SECONDS).setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("kanso_feed_automation", policy, request)
        }
    }
}
