package com.kanso.podcast.data

import org.junit.Assert.assertEquals
import org.junit.Test

class QueuePlacementTest {
    private fun place(ids: List<String>, current: Int, id: String): List<String> {
        val existing = ids.indexOf(id).takeIf { it >= 0 }
        val target = nextQueueIndex(current, existing, ids.size)
        return ids.toMutableList().apply { if (existing != null) removeAt(existing); add(target, id) }
    }

    @Test fun movesUpcomingEpisodeWithoutDuplication() {
        assertEquals(listOf("current", "last", "next"), place(listOf("current", "next", "last"), 0, "last"))
    }
    @Test fun movesEarlierEpisodeAfterCurrentWithoutSkippingUpcoming() {
        assertEquals(listOf("current", "past", "next"), place(listOf("past", "current", "next"), 1, "past"))
    }
    @Test fun insertsNewEpisodeWithoutReplacingQueue() {
        assertEquals(listOf("past", "current", "new", "next"), place(listOf("past", "current", "next"), 1, "new"))
    }
    @Test fun emptyQueueStartsAtZero() {
        assertEquals(listOf("first"), place(emptyList(), -1, "first"))
    }
}
