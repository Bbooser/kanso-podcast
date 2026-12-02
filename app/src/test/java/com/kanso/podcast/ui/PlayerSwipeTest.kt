package com.kanso.podcast.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerSwipeTest {
    @Test fun downOpensLibraryAndUpOpensQueue() {
        assertEquals(PlayerSwipe.Library, playerSwipe(80f, 64f))
        assertEquals(PlayerSwipe.Queue, playerSwipe(-80f, 64f))
    }
    @Test fun shortDragsDoNotNavigate() {
        listOf(0f, 20f, -20f, 63f, -63f).forEach {
            assertEquals(PlayerSwipe.None, playerSwipe(it, 64f))
        }
    }
    @Test fun cancelledDragsDoNotNavigate() {
        assertEquals(PlayerSwipe.None, playerSwipe(200f, 64f, cancelled = true))
        assertEquals(PlayerSwipe.None, playerSwipe(-200f, 64f, cancelled = true))
    }
    @Test fun thresholdUsesDensityAdjustedPixels() {
        assertEquals(PlayerSwipe.None, playerSwipe(100f, 192f))
        assertEquals(PlayerSwipe.Library, playerSwipe(192f, 192f))
        assertEquals(PlayerSwipe.Queue, playerSwipe(-192f, 192f))
    }
}
