package com.kanso.podcast.data

/** Destination after removing an existing item; the current episode stays current. */
internal fun nextQueueIndex(current: Int, existing: Int?, count: Int): Int {
    if (count == 0) return 0
    return current + 1 - if (existing != null && existing < current) 1 else 0
}
