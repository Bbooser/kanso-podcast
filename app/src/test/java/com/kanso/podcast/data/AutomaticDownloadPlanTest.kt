package com.kanso.podcast.data

import org.junit.Assert.*
import org.junit.Test

class AutomaticDownloadPlanTest {
    private fun candidate(id: String, feed: String = "a") = AutomaticCandidate(id, "https://audio/$id", id, feed, feed)

    @Test fun countsExistingDownloadsAndDoesNotLetOnePodcastExceedItsMaximum() {
        val plan = planAutomaticDownloads(listOf(candidate("1"), candidate("2"), candidate("3", "b")), mapOf("a" to 2), emptySet(), 3, 10 * AUTO_AUDIO_ESTIMATE)
        assertEquals(listOf("1", "3"), plan.selected.map { it.id })
        assertEquals(1, plan.capped)
    }

    @Test fun excludesSeenAndDuplicateAudioWithoutUsingExtraSlots() {
        val one = candidate("1")
        val plan = planAutomaticDownloads(listOf(one, one.copy(id = "duplicate"), candidate("2"), candidate("3")), emptyMap(), setOf("https://audio/2"), 2, 2 * AUTO_AUDIO_ESTIMATE)
        assertEquals(listOf("1", "3"), plan.selected.map { it.id })
    }

    @Test fun reservesPendingBytesAndFreeSpaceBeforePlanningNewRequests() {
        val unit = AUTO_AUDIO_ESTIMATE
        val budget = automaticBudget(10 * unit, 2 * unit, 3 * unit, 6 * unit, 2 * unit)
        assertEquals(unit, budget)
        val plan = planAutomaticDownloads(listOf(candidate("1"), candidate("2")), emptyMap(), emptySet(), 0, budget)
        assertEquals(listOf("1"), plan.selected.map { it.id })
        assertEquals(1, plan.spaceLimited)
        assertEquals(0L, automaticBudget(unit, 2 * unit, 0, 0, 0))
        assertEquals(7 * unit, automaticBudget(10 * unit, unit, 0, 0, 2 * unit))
    }
}
