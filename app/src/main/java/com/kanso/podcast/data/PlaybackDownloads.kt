package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class PlaybackDownloadOutcome { DISABLED, MISSING, AVAILABLE, ACTIVE, LIMITED, REQUESTED }

/** Called only after actual playback starts, never while restoring a paused queue. */
internal suspend fun downloadOnPlayback(context: Context, episodeId: String): PlaybackDownloadOutcome = withContext(Dispatchers.IO) {
    val prefs = context.getSharedPreferences("automation", 0)
    if (!prefs.getBoolean("download_on_play", true)) return@withContext PlaybackDownloadOutcome.DISABLED
    val repo = KansoRepository.get(context)
    val row = repo.episodeRow(episodeId) ?: return@withContext PlaybackDownloadOutcome.MISSING
    val e = row.episode
    if (EpisodeDownloads.localFile(context, e.id) != null) return@withContext PlaybackDownloadOutcome.AVAILABLE
    val known = repo.downloadFor(e.id)
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val inFlight = mutableSetOf<Long>()
    var pendingBytes = 0L
    manager.query(DownloadManager.Query()).use { c ->
        val id = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
        val state = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
        val total = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        val done = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        while (c.moveToNext()) if (c.getInt(state) in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)) {
            inFlight += c.getLong(id)
            pendingBytes += if (c.getLong(total) > 0) (c.getLong(total) - c.getLong(done)).coerceAtLeast(0) else AUTO_AUDIO_ESTIMATE
        }
    }
    if (known?.downloadId in inFlight) return@withContext PlaybackDownloadOutcome.ACTIVE
    val report = KansoStorage.report(context)
    val max = prefs.getInt("auto_max_per_podcast", 0).coerceIn(0, 30)
    val rows = repo.downloadRows()
    val available = report.items.map { it.episodeId }.toSet()
    val count = rows.count { it.podcastFeedUrl == e.podcastFeedUrl && (it.download.episodeId in available || it.download.downloadId in inFlight) }
    val reserve = prefs.getInt("reserve_free_mb", 512).coerceIn(0, 2048) * 1024L * 1024
    val directory = context.getExternalFilesDir(Environment.DIRECTORY_PODCASTS)
    val budget = automaticBudget(directory?.usableSpace ?: 0, reserve, report.totalBytes, report.limitBytes, pendingBytes)
    if ((max > 0 && count >= max) || budget < AUTO_AUDIO_ESTIMATE) {
        AutomationHistory.record(context, "rule", e.title, if (max > 0 && count >= max) "Descarga al reproducir omitida: máximo por podcast alcanzado." else "Descarga al reproducir omitida: límite o reserva de espacio.")
        return@withContext PlaybackDownloadOutcome.LIMITED
    }
    // Rechecks the current request under the common enqueue mutex. A simultaneous
    // manual/worker request therefore cannot enqueue a duplicate.
    val id = EpisodeDownloads.enqueue(context, e.id, e.audioUrl, e.title, row.podcastTitle)
    AutomationHistory.record(context, "download_requested", e.title, "Descarga al reproducir; respeta el ajuste de Wi-Fi.", id)
    PlaybackDownloadOutcome.REQUESTED
}
