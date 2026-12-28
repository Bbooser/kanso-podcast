package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import android.os.Environment
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/** One downloaded episode on disk. */
data class StorageItem(
    val episodeId: String,
    val downloadId: Long,
    val feedUrl: String?,
    val podcastTitle: String,
    val bytes: Long,
    val listened: Boolean,
    val favorite: Boolean,
    val publishedAt: Long,
    val retained: Boolean = false,
)

data class PodcastUsage(val feedUrl: String?, val title: String, val bytes: Long, val episodes: Int)
data class StorageReport(val items: List<StorageItem>, val limitBytes: Long) {
    val totalBytes get() = items.sumOf { it.bytes }
    val byPodcast: List<PodcastUsage> get() = items.groupBy { it.feedUrl }.map { (feed, list) -> PodcastUsage(feed, list.first().podcastTitle, list.sumOf { it.bytes }, list.size) }.sortedByDescending { it.bytes }
    val playedBytes get() = items.filter(KansoStorage::cleanable).sumOf { it.bytes }
    val overLimit get() = limitBytes > 0 && totalBytes > limitBytes
}

/** Space used by downloads, a size limit and one-tap cleanup. Favorites and unplayed episodes are never removed automatically. */
object KansoStorage {
    const val GB = 1024L * 1024 * 1024
    private const val PREFS = "automation"
    private const val KEY_LIMIT = "storage_limit_gb"

    fun limitGb(context: Context): Float = context.getSharedPreferences(PREFS, 0).getFloat(KEY_LIMIT, 0f)
    fun setLimitGb(context: Context, gb: Float) = context.getSharedPreferences(PREFS, 0).edit().putFloat(KEY_LIMIT, gb.coerceAtLeast(0f)).apply()

    fun cleanable(item: StorageItem) = item.listened && !item.favorite && !item.retained

    /** Oldest played, non-favorite downloads to delete until [items] fit in [limitBytes]. */
    fun pickForLimit(items: List<StorageItem>, limitBytes: Long): List<StorageItem> {
        if (limitBytes <= 0) return emptyList()
        var total = items.sumOf { it.bytes }
        if (total <= limitBytes) return emptyList()
        val picked = mutableListOf<StorageItem>()
        for (item in items.filter(::cleanable).sortedBy { it.publishedAt }) {
            if (total <= limitBytes) break
            picked += item; total -= item.bytes
        }
        return picked
    }

    suspend fun report(context: Context): StorageReport = withContext(Dispatchers.IO) {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_PODCASTS)
        val rows = KansoRepository.get(context).downloadRows()
        val retained = DownloadRetention.ids(context)
        val items = rows.mapNotNull { row ->
            val file = dir?.let { File(it, row.download.fileName) }?.takeIf { it.exists() } ?: EpisodeDownloads.localFile(context, row.download.episodeId) ?: return@mapNotNull null
            StorageItem(row.download.episodeId, row.download.downloadId, row.podcastFeedUrl, row.podcastTitle ?: "Sin podcast", file.length(),
                row.listened ?: false, row.favorite ?: false, row.publishedAt ?: 0, row.download.episodeId in retained)
        }
        StorageReport(items, (limitGb(context) * GB).toLong())
    }

    suspend fun delete(context: Context, items: List<StorageItem>, protect: Boolean = false, automaticReason: String? = null): Long = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val repo = KansoRepository.get(context)
        var freed = 0L
        items.forEach { item ->
            DownloadRetention.lock.withLock {
                if (protect) {
                    val current = repo.episode(item.episodeId)
                    val currentId = context.getSharedPreferences("playback_session", 0).getString("episode_id", null)
                    if (item.episodeId in DownloadRetention.ids(context) || current == null || !current.listened || current.favorite || currentId == item.episodeId) return@withLock
                    val status = manager.query(DownloadManager.Query().setFilterById(item.downloadId)).use { c -> if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else 0 }
                    if (status != DownloadManager.STATUS_SUCCESSFUL && status != 0) return@withLock
                }
                val file = EpisodeDownloads.localFile(context, item.episodeId)
                if (protect && file == null) return@withLock
                manager.remove(item.downloadId)
                if (file?.exists() == true && !file.delete()) return@withLock
                repo.removeDownload(item.downloadId); freed += item.bytes
                if (automaticReason != null) AutomationHistory.record(context, "download_deleted", repo.episode(item.episodeId)?.title ?: item.podcastTitle, automaticReason)
            }
        }
        freed
    }

    suspend fun cleanupPlayed(context: Context): Long = report(context).let { r -> delete(context, r.items.filter(::cleanable), protect = true) }
    suspend fun deletePodcast(context: Context, feedUrl: String?): Long = report(context).let { r -> delete(context, r.items.filter { it.feedUrl == feedUrl }) }
    /** Enforces the limit; returns true when downloads still exceed it (new automatic downloads are then skipped). */
    suspend fun enforceLimit(context: Context): Boolean {
        val r = report(context)
        val freed = delete(context, pickForLimit(r.items, r.limitBytes), protect = true, automaticReason = "Limpieza automática por límite de almacenamiento · escuchado y no protegido")
        return r.limitBytes > 0 && r.totalBytes - freed > r.limitBytes
    }

    fun format(bytes: Long): String = when {
        bytes >= GB -> String.format(java.util.Locale.US, "%.1f GB", bytes / GB.toDouble())
        bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
        else -> "${bytes / 1024} KB"
    }
}
