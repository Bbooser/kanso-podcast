package com.kanso.podcast.data

import org.junit.Assert.*
import org.junit.Test

class QueueBulkEditTest {
    private val queue = listOf("past", "current", "a", "b", "c", "d")

    @Test fun movingSelectedNextKeepsRelativeOrderAndProtectsCurrentAndPast() {
        assertEquals(listOf("past", "current", "b", "d", "a", "c"), editedQueue(queue, 1, setOf("past", "current", "d", "b"), QueueBulkEdit.NEXT))
    }

    @Test fun movingSelectedLastPreservesOtherEpisodes() {
        assertEquals(listOf("past", "current", "b", "d", "a", "c"), editedQueue(queue, 1, setOf("a", "c"), QueueBulkEdit.LAST))
    }

    @Test fun removalNeverDeletesCurrentOrPreviouslyPlayedItems() {
        assertEquals(listOf("past", "current", "b", "d"), editedQueue(queue, 1, setOf("past", "current", "a", "c"), QueueBulkEdit.REMOVE))
        assertEquals(listOf("past", "current"), editedQueue(queue, 1, queue.toSet(), QueueBulkEdit.REMOVE))
    }

    @Test fun staleOrEmptySelectionsAreHarmless() {
        assertEquals(queue, editedQueue(queue, 1, setOf("missing"), QueueBulkEdit.NEXT))
        assertEquals(queue, editedQueue(queue, 1, emptySet(), QueueBulkEdit.REMOVE))
        assertEquals(emptyList<String>(), editedQueue(emptyList(), -1, setOf("missing"), QueueBulkEdit.LAST))
    }

    @Test fun repeatedIdsInFutureCanBeRemovedWithoutRemovingCurrentOccurrence() {
        val repeated = listOf("a", "b", "a", "c", "a")
        val target = editedQueue(repeated, 0, setOf("a"), QueueBulkEdit.REMOVE)
        assertEquals(listOf("a", "b", "c"), target)
        assertEquals(listOf(4, 2), queueRemovalIndices(repeated, 0, target))
        assertEquals(emptyList<Int>(), queueRemovalIndices(repeated, 0, repeated))
    }
}
