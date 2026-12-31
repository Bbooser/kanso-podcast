package com.kanso.podcast.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Keep refresh work bounded so a large library cannot saturate CPU, disk and sockets. */
internal suspend fun <T, R> refreshInBatches(items: List<T>, concurrency: Int = 3, action: suspend (T) -> R): List<R> = coroutineScope {
    val permits = Semaphore(concurrency)
    items.map { item -> async { permits.withPermit { action(item) } } }.awaitAll()
}
