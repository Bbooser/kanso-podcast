package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDownloadManager.ShadowRequest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadDeduplicationTest {
    @Test fun playbackSwitchesToCompletedFileAndRejectsPartialAudio() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val remote = "https://example.com/offline.mp3"
        val id = EpisodeDownloads.enqueue(context, "offline-test", remote, "Offline", null)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = Shadows.shadowOf(manager).getRequest(id)
        val shadow = Shadow.extract<ShadowRequest>(request)
        val file = java.io.File(shadow.destination.path!!)
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        try {
            shadow.setStatus(DownloadManager.STATUS_RUNNING)
            assertTrue(EpisodeDownloads.availableEpisodeIds(context, setOf("offline-test")).isEmpty())
            assertEquals(android.net.Uri.parse(remote), EpisodeDownloads.playableUri(context, "offline-test", remote))
            shadow.setStatus(DownloadManager.STATUS_SUCCESSFUL)
            assertEquals(setOf("offline-test"), EpisodeDownloads.availableEpisodeIds(context, setOf("offline-test", "missing")))
            assertEquals(android.net.Uri.fromFile(file), EpisodeDownloads.playableUri(context, "offline-test", remote))
            file.delete()
            assertTrue(EpisodeDownloads.availableEpisodeIds(context, setOf("offline-test")).isEmpty())
            assertEquals(android.net.Uri.parse(remote), EpisodeDownloads.playableUri(context, "offline-test", remote))
        } finally { EpisodeDownloads.remove(context, id); file.delete() }
    }
    @Test fun repeatedRetryDoesNotCreateOrphanDownloads() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = EpisodeDownloads.enqueue(context, "retry-test", "https://example.com/retry.mp3", "Retry", null)
        val request = Shadows.shadowOf(context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).getRequest(id)
        Shadow.extract<ShadowRequest>(request).setStatus(DownloadManager.STATUS_FAILED)
        EpisodeDownloads.retry(context, id, "https://example.com/retry.mp3", "Retry")
        EpisodeDownloads.retry(context, id, "https://example.com/retry.mp3", "Retry")
        val replacement = KansoRepository.get(context).downloadFor("retry-test")!!
        try {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            assertEquals(1, Shadows.shadowOf(manager).requestCount)
            assertTrue(replacement.downloadId != id)
        } finally { EpisodeDownloads.remove(context, replacement.downloadId) }
    }
    @Test fun concurrentRequestsForSameEpisodeReuseDownload() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val first = EpisodeDownloads.enqueue(context, "dedup-test", "https://example.com/test.mp3", "Test", null)
        val request = Shadows.shadowOf(manager).getRequest(first)
        Shadow.extract<ShadowRequest>(request).setStatus(DownloadManager.STATUS_PENDING)
        val ids = List(3) { async {
            EpisodeDownloads.enqueue(context, "dedup-test", "https://example.com/test.mp3", "Test", null)
        } }.awaitAll()
        try {
            assertEquals(1, ids.distinct().size)
            assertEquals(first, ids.first())
            manager.query(DownloadManager.Query().setFilterById(ids.first())).use { cursor -> assertEquals(1, cursor.count) }
        } finally {
            ids.distinct().forEach { EpisodeDownloads.remove(context, it) }
        }
    }

    @Test fun bulkRetryOnlyRestartsFailedDownloadsAndDeduplicatesRequests() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val ids = (1..3).map { index -> EpisodeDownloads.enqueue(context, "bulk-retry-$index", "https://example.com/$index.mp3", "Episode $index", null) }
        ids.forEachIndexed { index, id ->
            val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(id))
            request.setStatus(if (index == 1) DownloadManager.STATUS_RUNNING else DownloadManager.STATUS_FAILED)
        }
        try {
            val result = EpisodeDownloads.retryFailed(context, ids + ids.first())
            assertEquals(2, result.requested)
            assertEquals(1, result.skipped)
            assertEquals(0, result.failed)
            assertEquals(ids[1], KansoRepository.get(context).downloadFor("bulk-retry-2")!!.downloadId)
            assertEquals(3, Shadows.shadowOf(manager).requestCount)
        } finally {
            (1..3).forEach { index -> KansoRepository.get(context).downloadFor("bulk-retry-$index")?.let { EpisodeDownloads.remove(context, it.downloadId) } }
        }
    }
}
