package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kanso.podcast.data.db.EpisodeEntity
import com.kanso.podcast.data.db.KansoDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDownloadManager.ShadowRequest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutomationHistoryTest {
    @Test fun startsEmptyAndKeepsOnlyTwoHundredMostRecentActions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(AutomationHistory.recent(context).isEmpty())
        repeat(205) { AutomationHistory.record(context, "rule", "$it", "reason") }
        val events = AutomationHistory.recent(context)
        assertEquals(200, events.size)
        assertEquals("204", events.first().title)
        assertEquals("5", events.last().title)
        AutomationHistory.clear(context)
        assertTrue(AutomationHistory.recent(context).isEmpty())
    }

    @Test fun aRequestIsNotReportedCompletedUntilAndroidConfirmsIt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = EpisodeDownloads.enqueue(context, "journal", "https://example.com/journal.mp3", "Journal", null)
        val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(id))
        try {
            request.setStatus(DownloadManager.STATUS_RUNNING)
            repeat(2) { AutomationHistory.record(context, "download_requested", "Journal", "Automatic rule", id) }
            assertEquals(listOf("download_requested"), AutomationHistory.recent(context).map { it.kind })
            request.setStatus(DownloadManager.STATUS_SUCCESSFUL)
            assertEquals(listOf("download_done"), AutomationHistory.recent(context).map { it.kind })
        } finally { EpisodeDownloads.remove(context, id) }
    }

    @Test fun archivesAreLoggedOnlyWhenTheRuleActuallyArchivesAnEpisode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        repo.awaitReady()
        val episode = EpisodeEntity("archive-event", "feed", "Archive", "", "https://example.com/a.mp3", "", 0, "10:00", null, 0)
        KansoDatabase.get(context).dao().insertEpisodes(listOf(episode, episode.copy(id = "favorite-event", favorite = true)))
        repo.markFinished("archive-event")
        repo.markFinished("archive-event")
        repo.markFinished("favorite-event")
        assertEquals(1, AutomationHistory.recent(context).count { it.kind == "archived" })
    }
}
