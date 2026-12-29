package com.kanso.podcast.playback

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.test.core.app.ApplicationProvider
import com.kanso.podcast.data.EpisodeDownloads
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDownloadManager.ShadowRequest
import java.io.File

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineAudioResolverTest {
    @Test fun downloadedAudioIsReadLocallyAndRemovedDownloadFallsBackToRemoteOnNextOpen() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = "offline-open-regression"
        val remote = "https://example.com/offline-open.mp3"
        val resolver = OfflineAudioResolver(context)
        resolver.register(listOf(MediaItem.Builder().setMediaId(id).setUri(remote).build()))
        val downloadId = EpisodeDownloads.enqueue(context, id, remote, "Offline", null)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(downloadId))
        val file = File(request.destination.path!!)
        val localBytes = byteArrayOf(10, 20, 30, 40, 50)
        file.parentFile!!.mkdirs(); file.writeBytes(localBytes)
        request.setStatus(DownloadManager.STATUS_SUCCESSFUL)
        val remoteOpens = mutableListOf<DataSpec>()
        val upstream = DataSource.Factory {
            val bytes = ByteArrayDataSource(byteArrayOf(1, 2, 3, 4, 5))
            object : DataSource by bytes {
                override fun open(dataSpec: DataSpec): Long { remoteOpens += dataSpec; return bytes.open(dataSpec) }
            }
        }
        val factory = ResolvingDataSource.Factory(DefaultDataSource.Factory(context, upstream), resolver)
        val spec = DataSpec.Builder().setUri(remote).setPosition(1).setLength(3).build()
        fun read(): ByteArray {
            val source = factory.createDataSource()
            try {
                assertEquals(3L, source.open(spec))
                val output = ByteArray(3)
                var count = 0
                while (count < output.size) {
                    val n = source.read(output, count, output.size - count)
                    check(n > 0); count += n
                }
                return output
            } finally { source.close() }
        }
        try {
            assertArrayEquals(byteArrayOf(20, 30, 40), read())
            assertTrue("A complete download must not open the network source", remoteOpens.isEmpty())
            file.delete()
            assertArrayEquals(byteArrayOf(2, 3, 4), read())
            assertEquals(Uri.parse(remote), remoteOpens.single().uri)
            assertEquals(1L, remoteOpens.single().position)
        } finally { EpisodeDownloads.remove(context, downloadId); file.delete() }
    }

    @Test fun queuedStreamUsesDownloadCompletedAfterQueueingWithoutLosingByteRange() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val remote = "https://example.com/queued-offline.mp3"
        val id = "queued-offline"
        val resolver = OfflineAudioResolver(context)
        resolver.register(listOf(MediaItem.Builder().setMediaId(id).setUri(remote).build()))
        val spec = DataSpec.Builder().setUri(remote).setPosition(10).setLength(20).build()
        assertEquals(spec, resolver.resolveDataSpec(spec))
        val downloadId = EpisodeDownloads.enqueue(context, id, remote, "Offline", null)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(downloadId))
        val file = File(request.destination.path!!)
        file.parentFile!!.mkdirs()
        file.writeBytes(ByteArray(100))
        try {
            request.setStatus(DownloadManager.STATUS_RUNNING)
            assertEquals(Uri.parse(remote), resolver.resolveDataSpec(spec).uri)
            request.setStatus(DownloadManager.STATUS_SUCCESSFUL)
            val resolved = resolver.resolveDataSpec(spec)
            assertEquals(Uri.fromFile(file), resolved.uri)
            assertEquals(10L, resolved.position)
            assertEquals(20L, resolved.length)
            assertEquals(setOf(id), EpisodeDownloads.localUris(context, setOf(id, "missing")).keys)
            file.delete()
            assertEquals(Uri.parse(remote), resolver.resolveDataSpec(spec).uri)
        } finally { EpisodeDownloads.remove(context, downloadId); file.delete() }
    }

    @Test fun unrelatedRequestsAreUnchanged() {
        val resolver = OfflineAudioResolver(ApplicationProvider.getApplicationContext())
        val spec = DataSpec.Builder().setUri("https://example.com/artwork.jpg").build()
        assertSame(spec, resolver.resolveDataSpec(spec))
    }

    @Test fun restoresEpisodeIdentityAfterQueueReordering() {
        assertEquals(2, restoredQueueIndex(listOf("b", "c", "a"), "a", 0))
        assertEquals(1, restoredQueueIndex(listOf("a", "b"), "missing", 9))
        assertEquals(0, restoredQueueIndex(listOf("a", "b"), null, -1))
        assertEquals(0, restoredQueueIndex(emptyList(), "a", 2))
    }
}
