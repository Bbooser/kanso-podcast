package com.kanso.podcast.data

import org.junit.Assert.*
import org.junit.Test

class PlaybackPersonalizationTest {
    @Test fun fadeStaysWithinVolumeRange() {
        assertEquals(1f, sleepFadeFraction(60_000), .001f)
        assertEquals(.5f, sleepFadeFraction(5_000), .001f)
        assertEquals(0f, sleepFadeFraction(-1), .001f)
    }
    @Test fun shareIncludesTimestampAndPreservesQuery() {
        val text = episodeShareText("Episode", "Podcast", "https://example.com/audio.mp3?key=abc#old", 3_661_000)
        assertTrue(text.contains("1:01:01"))
        assertTrue(text.endsWith("?key=abc#t=3661"))
        assertFalse(text.contains("#old"))
    }
    @Test fun negativePositionSharesFromStart() {
        assertTrue(episodeShareText("Episode", "Podcast", "https://example.com/audio", -1).endsWith("#t=0"))
    }
}
