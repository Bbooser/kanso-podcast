package com.kanso.podcast.data

internal const val AUTO_AUDIO_ESTIMATE = 128L * 1024 * 1024
internal data class AutomaticCandidate(val id: String, val url: String, val title: String, val feed: String, val podcast: String)
internal data class AutomaticPlan(val selected: List<AutomaticCandidate>, val capped: Int, val spaceLimited: Int)

internal fun automaticBudget(free: Long, reserve: Long, used: Long, limit: Long, pending: Long): Long =
    minOf((free - reserve - pending).coerceAtLeast(0), if (limit > 0) (limit - used - pending).coerceAtLeast(0) else Long.MAX_VALUE)

/** Counts both complete and in-flight downloads; never removes episodes to make room. */
internal fun planAutomaticDownloads(candidates: List<AutomaticCandidate>, existing: Map<String, Int>, seen: Set<String>, maximum: Int, budget: Long): AutomaticPlan {
    val counts = existing.toMutableMap()
    val urls = seen.toMutableSet()
    var left = budget
    var capped = 0
    var space = 0
    val selected = candidates.filter { item ->
        when {
            item.url in urls -> false
            maximum > 0 && counts.getOrDefault(item.feed, 0) >= maximum -> { capped++; false }
            left < AUTO_AUDIO_ESTIMATE -> { space++; false }
            else -> { urls += item.url; counts[item.feed] = counts.getOrDefault(item.feed, 0) + 1; left -= AUTO_AUDIO_ESTIMATE; true }
        }
    }
    return AutomaticPlan(selected, capped, space)
}
