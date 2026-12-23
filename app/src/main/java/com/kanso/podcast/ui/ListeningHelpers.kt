package com.kanso.podcast.ui

internal fun matchesDownload(query: String, title: String, podcast: String): Boolean {
    fun normalized(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(java.util.Locale.ROOT)
    val text = normalized("$title $podcast")
    return normalized(query).trim().split(Regex("\\s+")).all { it in text }
}

internal fun queueDurationLabel(durations: List<String>): String {
    val values = durations.map { parseDurationMs(it).coerceAtLeast(0) }
    val unknown = values.count { it == 0L }
    val known = values.sum()
    val time = if (known > 0) "≈ ${formatDuration(known)}" else "Duración desconocida"
    return "$time" + if (unknown > 0 && known > 0) " · $unknown sin duración" else ""
}
