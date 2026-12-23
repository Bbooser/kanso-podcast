package com.kanso.podcast.ui

import org.junit.Assert.*
import org.junit.Test

class ListeningHelpersTest {
    @Test fun episodeSearchFindsWordsInTitleAndDescription() {
        assertTrue(matchesDownload("ciencia volcan", "Noticias de ciencia", "Una descripción del volcán"))
        assertFalse(matchesDownload("ciencia planeta", "Noticias de ciencia", "Una descripción del volcán"))
    }
    @Test fun searchMatchesAccentAndWordsAcrossTitleAndPodcast() {
        assertTrue(matchesDownload("cafe ciencia", "Café con amigos", "Ciencia diaria"))
        assertFalse(matchesDownload("café historia", "Café con amigos", "Ciencia diaria"))
        assertTrue(matchesDownload("  ", "Café", "Podcast"))
    }
    @Test fun reportsKnownAndUnknownDurationsSeparately() {
        assertEquals("≈ 1 h 30 min · 1 sin duración", queueDurationLabel(listOf("1:00:00", "30:00", "")))
        assertEquals("Duración desconocida", queueDurationLabel(listOf("", "—")))
        assertEquals("≈ 2 min", queueDurationLabel(listOf("120")))
    }
}
