package com.kanso.podcast.ui

internal enum class PlayerSwipe { None, Library, Queue }

/** Positive screen Y points down. Small or cancelled gestures never navigate. */
internal fun playerSwipe(distancePx: Float, thresholdPx: Float, cancelled: Boolean = false): PlayerSwipe = when {
    cancelled || !distancePx.isFinite() || thresholdPx <= 0f -> PlayerSwipe.None
    distancePx >= thresholdPx -> PlayerSwipe.Library
    distancePx <= -thresholdPx -> PlayerSwipe.Queue
    else -> PlayerSwipe.None
}
