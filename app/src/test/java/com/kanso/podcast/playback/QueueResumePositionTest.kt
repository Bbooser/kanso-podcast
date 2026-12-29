package com.kanso.podcast.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueResumePositionTest {
    @Test fun queuedEpisodeResumesItsOwnProgressInsteadOfRestarting() {
        assertEquals(123_000L, queueResumePosition("current", "queued", 9_000L, 123_000L, false))
        assertEquals(0L, queueResumePosition("current", "finished", 9_000L, 123_000L, true))
    }

    @Test fun automaticAdvanceWhileMenuWasOpenKeepsTheLivePosition() {
        assertEquals(7_000L, queueResumePosition("queued", "queued", 7_000L, 123_000L, false))
        assertEquals(7_000L, queueResumePosition("queued", "queued", 7_000L, 123_000L, true))
        assertEquals(0L, queueResumePosition(null, "missing", -1L, -1L, false))
    }
}
