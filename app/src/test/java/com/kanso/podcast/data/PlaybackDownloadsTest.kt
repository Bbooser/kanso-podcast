package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kanso.podcast.model.*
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackDownloadsTest {
    private suspend fun prepare(context: Context, prefix: String): List<String> {
        context.getSharedPreferences("automation", 0).edit().clear().putBoolean("download_on_play", true)
            .putBoolean("wifi_only", true).putInt("reserve_free_mb", 0).commit()
        val p = PodcastSearchResult(prefix, prefix, "Author", "https://example.com/$prefix")
        val repo = KansoRepository.get(context)
        repo.subscribe(p)
        val episodes = (1..2).map { FeedEpisode("$prefix-$it", "Episode $it", "", "https://example.com/$prefix-$it.mp3", "", "10:00") }
        repo.saveFeed(PodcastFeed(p, episodes))
        return episodes.map { it.id }
    }

    @Test fun startedPlaybackEnqueuesOnceAndRespectsUnmeteredSetting() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val episode = prepare(context, "on-play-dedup").first()
        val repo = KansoRepository.get(context)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        assertEquals(PlaybackDownloadOutcome.REQUESTED, downloadOnPlayback(context, episode))
        val download = repo.downloadFor(episode)!!
        try {
            val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(download.downloadId))
            request.setStatus(DownloadManager.STATUS_PAUSED)
            assertFalse(request.allowedOverMetered)
            assertFalse(request.allowedOverRoaming)
            assertEquals(PlaybackDownloadOutcome.ACTIVE, downloadOnPlayback(context, episode))
            assertEquals(download.downloadId, repo.downloadFor(episode)!!.downloadId)
            assertEquals(1, Shadows.shadowOf(manager).requestCount)
        } finally { EpisodeDownloads.remove(context, download.downloadId) }
    }

    @Test fun disabledOrMissingEpisodesNeverEnqueue() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val episode = prepare(context, "on-play-disabled").first()
        context.getSharedPreferences("automation", 0).edit().putBoolean("download_on_play", false).commit()
        assertEquals(PlaybackDownloadOutcome.DISABLED, downloadOnPlayback(context, episode))
        assertNull(KansoRepository.get(context).downloadFor(episode))
        context.getSharedPreferences("automation", 0).edit().putBoolean("download_on_play", true).commit()
        assertEquals(PlaybackDownloadOutcome.MISSING, downloadOnPlayback(context, "not-in-library"))
    }

    @Test fun completedDownloadIsReusedWithoutNetworkRequest() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val episode = prepare(context, "on-play-local").first()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = EpisodeDownloads.enqueue(context, episode, "https://example.com/local.mp3", "Local", null)
        val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(id))
        val file = File(request.destination.path!!)
        file.parentFile!!.mkdirs(); file.writeBytes(byteArrayOf(1, 2, 3))
        request.setStatus(DownloadManager.STATUS_SUCCESSFUL)
        try {
            assertEquals(PlaybackDownloadOutcome.AVAILABLE, downloadOnPlayback(context, episode))
            assertEquals(id, KansoRepository.get(context).downloadFor(episode)!!.downloadId)
            assertEquals(1, Shadows.shadowOf(manager).requestCount)
        } finally { EpisodeDownloads.remove(context, id); file.delete() }
    }

    @Test fun storageLimitPreventsNewAutomaticDownload() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val episode = prepare(context, "on-play-space").first()
        KansoStorage.setLimitGb(context, .000001f)
        try {
            assertEquals(PlaybackDownloadOutcome.LIMITED, downloadOnPlayback(context, episode))
            assertNull(KansoRepository.get(context).downloadFor(episode))
        } finally { KansoStorage.setLimitGb(context, 0f) }
    }

    @Test fun perPodcastMaximumCountsPendingRequests() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val episodes = prepare(context, "on-play-maximum")
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = EpisodeDownloads.enqueue(context, episodes.first(), "https://example.com/pending.mp3", "Pending", null)
        Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(id)).setStatus(DownloadManager.STATUS_PENDING)
        context.getSharedPreferences("automation", 0).edit().putInt("auto_max_per_podcast", 1).commit()
        try {
            assertEquals(PlaybackDownloadOutcome.LIMITED, downloadOnPlayback(context, episodes.last()))
            assertNull(KansoRepository.get(context).downloadFor(episodes.last()))
        } finally { EpisodeDownloads.remove(context, id) }
    }
}
