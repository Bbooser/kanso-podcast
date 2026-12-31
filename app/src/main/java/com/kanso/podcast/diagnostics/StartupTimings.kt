package com.kanso.podcast.diagnostics

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/** Process-local milestones, with no titles, URLs or library identifiers. */
internal object StartupTimings {
    private var started = SystemClock.elapsedRealtime()
    private val milestones = ConcurrentHashMap<String, Long>()
    fun start() { started = SystemClock.elapsedRealtime(); milestones.clear() }
    fun mark(phase: String) { milestones.putIfAbsent(phase, (SystemClock.elapsedRealtime() - started).coerceAtLeast(0)) }
    fun report(): String = milestones.toSortedMap().entries.joinToString("\n") { "${it.key}: ${it.value} ms" }
}
