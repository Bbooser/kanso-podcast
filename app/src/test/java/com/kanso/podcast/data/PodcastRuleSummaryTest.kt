package com.kanso.podcast.data

import com.kanso.podcast.data.db.PodcastEntity
import org.junit.Assert.*
import org.junit.Test

class PodcastRuleSummaryTest {
    private val podcast = PodcastEntity("feed", "id", "Podcast", "Author", null, "Genre")
    @Test fun inheritedRulesShowTheirEffectiveValues() {
        val summary = podcastRuleSummary(podcast, 3, false, "END")
        assertTrue(summary.any { it == "Descargas: general · 3 episodios nuevos" })
        assertTrue(summary.any { it == "Archivar al terminar: general · no" })
        assertTrue(summary.any { it == "Cola: general · Al final" })
    }
    @Test fun explicitDisabledOverridesRemainDistinctFromGeneralRules() {
        val summary = podcastRuleSummary(podcast.copy(autoDownloadCount = 0, autoArchive = false, autoQueue = "NONE", playbackSpeed = 1.5f), 3, true, "END")
        assertTrue(summary.any { it == "Descargas: propias · desactivadas" })
        assertTrue(summary.any { it == "Cola: propia · No" })
        assertTrue(summary.any { it.contains("propia · 1.5×") })
    }
}
