package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
}
