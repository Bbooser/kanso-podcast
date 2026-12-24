package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.kanso.podcast.data.db.DownloadEntity
import java.io.File
import java.net.URI
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException

internal data class DownloadRetrySummary(val requested: Int, val skipped: Int, val failed: Int)
internal data class DownloadCancelSummary(val cancelled: Int, val skipped: Int, val failed: Int)

/** Single place for download naming, enqueueing and lookup, shared by the UI and the worker. */
object EpisodeDownloads {
    private val enqueueLock = Mutex()
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "mp4", "m4b", "wav", "flac")

    fun extensionFor(url: String): String {
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        val ext = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return if (ext in audioExtensions) ext else "mp3"
    }

    fun fileName(episodeId: String, audioUrl: String) = "${episodeId.hashCode()}.${extensionFor(audioUrl)}"
    fun filePrefix(episodeId: String) = "${episodeId.hashCode()}."

    /** Downloaded file for an episode, if any (also finds files saved with a legacy .mp3 name). */
    fun localFile(context: Context, episodeId: String): File? {
        return completedFiles(context).firstOrNull { it.name.startsWith(filePrefix(episodeId)) }
    }

    fun availableEpisodeIds(context: Context, ids: Set<String>): Set<String> {
        return localUris(context, ids).keys
    }

    /** One directory/provider scan for a whole queue, rather than one scan per episode. */
    fun localUris(context: Context, ids: Set<String>): Map<String, Uri> {
        if (ids.isEmpty()) return emptyMap()
        val files = completedFiles(context).associateBy { it.name.substringBeforeLast('.') }
        return ids.mapNotNull { id -> files[id.hashCode().toString()]?.let { id to Uri.fromFile(it) } }.toMap()
    }

    private fun completedFiles(context: Context): List<File> {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_PODCASTS) ?: return emptyList()
        val files = dir.listFiles()?.filter { it.isFile && it.length() > 0 } ?: return emptyList()
        if (files.isEmpty()) return emptyList()
        // DownloadManager creates the destination before it has finished writing audio.
        // Preserve legacy completed files, but never play known pending/failed downloads.
        val incomplete = runCatching {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.query(DownloadManager.Query()).use { cursor ->
                val uri = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
                val status = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                buildSet<String> {
                    while (cursor.moveToNext()) {
                        if (cursor.getInt(status) != DownloadManager.STATUS_SUCCESSFUL)
                            cursor.getString(uri)?.let { value ->
                                Uri.parse(value).path?.replace('\\', '/')?.substringAfterLast('/')?.let { add(it) }
                            }
                    }
                }
            }
        }.getOrElse { return emptyList() }
        // Only our podcast directory is searched; compare destination names to avoid
        // storage-path aliases (and platform-specific separators in JVM tests).
        return files.filter { it.name !in incomplete }
    }

    fun playableUri(context: Context, episodeId: String, audioUrl: String): Uri =
        localFile(context, episodeId)?.let(Uri::fromFile) ?: Uri.parse(audioUrl)

    private fun wifiOnly(context: Context) = context.getSharedPreferences("automation", 0).getBoolean("wifi_only", true)

    private fun request(context: Context, url: String, name: String, title: String, description: String?): DownloadManager.Request {
        val wifiOnly = wifiOnly(context)
        return DownloadManager.Request(Uri.parse(url)).setTitle(title)
            .apply { if (description != null) setDescription(description) }
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_PODCASTS, name)
            .setAllowedOverMetered(!wifiOnly)
            .setAllowedOverRoaming(!wifiOnly)
    }

    suspend fun enqueue(context: Context, episodeId: String, audioUrl: String, title: String, description: String?): Long = withContext(Dispatchers.IO) { enqueueLock.withLock {
        val repo = KansoRepository.get(context)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val existing = repo.downloadFor(episodeId)
        if (existing != null) {
            val status = manager.query(DownloadManager.Query().setFilterById(existing.downloadId)).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
            }
            if (status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PAUSED ||
                (status == DownloadManager.STATUS_SUCCESSFUL && localFile(context, episodeId) != null)) return@withLock existing.downloadId
            manager.remove(existing.downloadId)
            repo.removeDownload(existing.downloadId)
        }
        val name = fileName(episodeId, audioUrl)
        val id = (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request(context, audioUrl, name, title, description))
        KansoRepository.get(context).recordDownload(DownloadEntity(episodeId, id, name, audioUrl, title))
        id
    } }

    /** Re-enqueues a failed download keeping the same file name, so playback can find it later. */
    suspend fun retry(context: Context, downloadId: Long, sourceUrl: String, title: String) = withContext(Dispatchers.IO) { enqueueLock.withLock {
        val repo = KansoRepository.get(context)
        val known = repo.downloadById(downloadId) ?: return@withLock false
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val status = manager.query(DownloadManager.Query().setFilterById(downloadId)).use { c ->
            if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else 0
        }
        if (status in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED) ||
            (status == DownloadManager.STATUS_SUCCESSFUL && localFile(context, known.episodeId) != null)) return@withLock false
        withContext(NonCancellable) {
            manager.remove(downloadId)
            val newId = manager.enqueue(request(context, sourceUrl, known.fileName, title, null))
            // A command already accepted by Android must remain tracked if its UI closes.
            repo.recordDownload(known.copy(downloadId = newId))
        }
        true
    } }

    internal suspend fun retryFailed(context: Context, ids: List<Long>): DownloadRetrySummary {
        var requested = 0; var skipped = 0; var failed = 0
        val repo = KansoRepository.get(context)
        ids.distinct().forEach { id ->
            try {
                val known = repo.downloadById(id)
                if (known == null || !retry(context, id, known.sourceUrl, known.title)) skipped++ else requested++
            } catch (failure: Exception) { if (failure is CancellationException) throw failure; failed++ }
        }
        return DownloadRetrySummary(requested, skipped, failed)
    }

    /** Recheck Android's state after confirmation; complete files are never batch-deleted. */
    internal suspend fun cancelActive(context: Context, ids: List<Long>): DownloadCancelSummary = withContext(Dispatchers.IO) {
        var cancelled = 0; var skipped = 0; var failed = 0
        val repo = KansoRepository.get(context)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        ids.distinct().forEach { id ->
            try {
                val removed = enqueueLock.withLock {
                    if (repo.downloadById(id) == null) return@withLock false
                    val status = manager.query(DownloadManager.Query().setFilterById(id)).use { c ->
                        if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else 0
                    }
                    if (status !in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)) return@withLock false
                    withContext(NonCancellable) { manager.remove(id); repo.removeDownload(id) }
                    true
                }
                if (removed) cancelled++ else skipped++
            } catch (failure: Exception) { if (failure is CancellationException) throw failure; failed++ }
        }
        DownloadCancelSummary(cancelled, skipped, failed)
    }

    suspend fun remove(context: Context, downloadId: Long) = withContext(Dispatchers.IO) { enqueueLock.withLock {
        (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(downloadId)
        KansoRepository.get(context).removeDownload(downloadId)
    } }
}
