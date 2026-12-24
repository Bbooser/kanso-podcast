package com.kanso.podcast.data

internal enum class QueueBulkEdit { NEXT, LAST, REMOVE }

/** Only changes episodes after the current one, retaining their relative order. */
internal fun editedQueue(ids: List<String>, currentIndex: Int, selected: Set<String>, action: QueueBulkEdit): List<String> {
    val start = (currentIndex + 1).coerceIn(0, ids.size)
    val head = ids.take(start)
    val future = ids.drop(start)
    val picked = future.filter { it in selected }
    val rest = future.filterNot { it in selected }
    return head + when (action) {
        QueueBulkEdit.NEXT -> picked + rest
        QueueBulkEdit.LAST -> rest + picked
        QueueBulkEdit.REMOVE -> rest
    }
}

/** Remove excess occurrences too, even when a selected id also occurs in the protected head. */
internal fun queueRemovalIndices(ids: List<String>, currentIndex: Int, target: List<String>): List<Int> {
    val base = (currentIndex + 1).coerceIn(0, ids.size)
    val counts = target.drop(base).groupingBy { it }.eachCount().toMutableMap()
    return (ids.lastIndex downTo base).filter { index ->
        val count = counts.getOrDefault(ids[index], 0)
        if (count > 0) { counts[ids[index]] = count - 1; false } else true
    }
}
