package com.kanso.podcast.data

import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

class BoundedRefreshTest {
    @Test fun largeLibraryKeepsThreeRefreshesAtMostAndPreservesOrder() = runBlocking {
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val output = refreshInBatches((0 until 30).toList()) { i ->
            val n = active.incrementAndGet(); peak.updateAndGet { maxOf(it, n) }
            try { delay(10); i * 2 } finally { active.decrementAndGet() }
        }
        assertEquals((0 until 30).map { it * 2 }, output)
        assertTrue(peak.get() in 2..3)
        assertEquals(0, active.get())
    }

    @Test fun cancellationStopsRunningAndWaitingRefreshes() = runBlocking {
        val active = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        val job = launch {
            refreshInBatches((0 until 50).toList()) {
                active.incrementAndGet(); started.complete(Unit)
                try { delay(10_000) } finally { active.decrementAndGet() }
            }
        }
        started.await(); job.cancelAndJoin()
        assertEquals(0, active.get())
    }
}
