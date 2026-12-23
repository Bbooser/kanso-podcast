package com.kanso.podcast.ui

import org.junit.Assert.*
import org.junit.Test

class ActiveEpisodeFiltersTest {
    @Test fun noFiltersDoesNotShowAnActiveFilter() { assertTrue(activeEpisodeFilters("  ", false, false).isEmpty()) }
    @Test fun showsEveryCombinedFilter() { assertEquals(listOf("Búsqueda", "Descargados", "Archivados y escuchados"), activeEpisodeFilters("episodio", true, true)) }
    @Test fun distinguishesArchivedOnly() { assertEquals(listOf("Archivados y escuchados"), activeEpisodeFilters("", false, true)) }
}
