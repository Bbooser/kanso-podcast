package com.kanso.podcast.data

internal fun sleepFadeFraction(remainingMs: Long): Float = (remainingMs / 10_000f).coerceIn(0f, 1f)

internal fun episodeShareText(title: String, podcast: String, audioUrl: String, positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0) / 1_000
    val stamp = "%d:%02d:%02d".format(java.util.Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60)
    return "$title\n$podcast\nEscucha desde $stamp\n${audioUrl.substringBefore('#')}#t=$seconds"
}
