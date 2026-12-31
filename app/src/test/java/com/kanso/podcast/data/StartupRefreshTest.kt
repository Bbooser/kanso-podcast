package com.kanso.podcast.data

import android.content.Context
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.kanso.podcast.data.db.*
import com.kanso.podcast.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupRefreshTest {
    @Test fun unchangedFeedDoesNotWriteTablesOrRebuildFts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        val p = PodcastSearchResult("noops", "Noops", "Author", "https://example.com/noops", "https://example.com/art.jpg")
        repo.subscribe(p)
        val episode = FeedEpisode("noops-ep", "Title", "Notes", "https://example.com/a.mp3", "", "10:00")
        val feed = PodcastFeed(p, listOf(episode, episode.copy(title = "Ignored duplicate")))
        assertEquals(listOf(episode.id), repo.saveFeed(feed))
        val db = KansoDatabase.get(context)
        db.withTransaction {
            fun changes() = db.openHelper.writableDatabase.query("SELECT total_changes()").use { it.moveToFirst(); it.getLong(0) }
            val before = changes()
            assertTrue(repo.saveFeed(feed).isEmpty())
            assertEquals("An identical refresh must not write or fire FTS triggers", before, changes())
        }
        assertEquals("Title", repo.episode(episode.id)!!.title)
    }

    @Test fun changedFeedUpdatesMetadataAndFtsWithoutOverwritingListeningState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        val p = PodcastSearchResult("changed", "Changed", "Author", "https://example.com/changed")
        repo.subscribe(p)
        val episode = FeedEpisode("changed-ep", "Before", "Old notes", "https://example.com/old.mp3", "", "10:00")
        repo.saveFeed(PodcastFeed(p, listOf(episode)))
        KansoDatabase.get(context).dao().applyState(episode.id, true, true, true, 1234)
        assertTrue(repo.saveFeed(PodcastFeed(p, listOf(episode.copy(title = "Newvolcanic", audioUrl = "https://example.com/new.mp3")))).isEmpty())
        val updated = repo.episode(episode.id)!!
        assertEquals("Newvolcanic", updated.title)
        assertEquals(1234, updated.progressMs)
        assertTrue(updated.listened && updated.favorite && updated.archived)
        assertEquals(listOf(episode.id), repo.searchLibrary("Newvolcanic").map { it.episode.id })
    }

    @Test fun queueRestoreJoinsLatestUrlsInOrderAndPreservesOrphansWithoutWrites() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        val p = PodcastSearchResult("queue-join", "Queue", "Author", "https://example.com/queue-join")
        repo.subscribe(p)
        repo.saveFeed(PodcastFeed(p, listOf(FeedEpisode("joined-ep", "Title", "", "https://example.com/latest.mp3", "", "10:00"))))
        val entries = listOf(QueueEntry(0, "joined-ep", "file:///deleted.mp3", "Title", "Queue", null),
            QueueEntry(1, "orphan-ep", "https://example.com/orphan.mp3", "Orphan", "Queue", null))
        repo.replaceQueue(entries)
        val restored = repo.restorableQueue()
        assertEquals(entries.map { it.episodeId }, restored.map { it.entry.episodeId })
        assertEquals("https://example.com/latest.mp3", restored.first().entry.uri)
        assertEquals("10:00", restored.first().duration)
        assertNull(restored.last().duration)
        assertEquals(entries.last(), restored.last().entry)
        assertEquals(entries, repo.queue())
    }
}
