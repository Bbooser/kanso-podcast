package com.kanso.podcast.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kanso.podcast.data.db.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibrarySearchFiltersTest {
    @Test fun wordsCanMatchPodcastTitleAndEpisodeNotesWithAccents() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, KansoDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.dao()
            dao.insertPodcasts(listOf(PodcastEntity("feed", "pod", "CAFÉ Corporativo", "Author", null, "Genre")))
            val episode = EpisodeEntity("one", "feed", "Noticias de IA", "Volcanes y ciencia", "https://example.com/a.mp3", "", 1, "10:00", null, 0)
            dao.insertEpisodes(listOf(episode, episode.copy(id = "played", listened = true), episode.copy(id = "archived", archived = true)))
            assertEquals(3, dao.searchLibraryPage(LibrarySearch.query("cafe noticias", false, 0)).size)
            assertEquals(listOf("one"), dao.searchLibraryPage(LibrarySearch.query("corporativo volcan", true, 0)).map { it.episode.id })
            assertTrue(dao.searchLibraryPage(LibrarySearch.query("cafe' OR 1=1 --", false, 0)).isEmpty())
        } finally { db.close() }
    }

    @Test fun filteringFindsDownloadedEpisodesBeyondTheFirstPage() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        repo.awaitReady()
        val dao = KansoDatabase.get(context).dao()
        dao.insertPodcasts(listOf(PodcastEntity("paged-feed", "paged", "Paged", "Author", null, "Genre")))
        dao.insertEpisodes((0 until 250).map { i -> EpisodeEntity("page-$i", "paged-feed", "Page only $i", "", "https://example.com/$i.mp3", "", (1_000 - i).toLong(), if (i == 249) "90:00" else "10:00", null, i) })
        val result = repo.searchLibraryFiltered("page only", LibrarySearchFilters(downloadedOnly = true, duration = SearchDuration.LONG), setOf("page-249"))
        assertEquals(listOf("page-249"), result.rows.map { it.episode.id })
        assertFalse(result.hasMore)
        val limited = repo.searchLibraryFiltered("page only", LibrarySearchFilters(), emptySet())
        assertEquals(200, limited.rows.size)
        assertTrue(limited.hasMore)
    }

    @Test fun durationRangesDoNotOverlapAndUnknownDurationsAreExcludedOnlyWhenFiltered() {
        assertTrue(SearchDuration.SHORT.accepts("20:00"))
        assertFalse(SearchDuration.MEDIUM.accepts("20:00"))
        assertTrue(SearchDuration.MEDIUM.accepts("1:00:00"))
        assertFalse(SearchDuration.LONG.accepts("3600"))
        assertTrue(SearchDuration.LONG.accepts("3601"))
        assertTrue(SearchDuration.ANY.accepts("—"))
        assertFalse(SearchDuration.SHORT.accepts("—"))
        assertEquals(0L, LibrarySearch.durationMs("-10"))
        assertEquals(0L, LibrarySearch.durationMs("10:99"))
        assertEquals(0L, LibrarySearch.durationMs("9999999999999999999"))
    }
}
