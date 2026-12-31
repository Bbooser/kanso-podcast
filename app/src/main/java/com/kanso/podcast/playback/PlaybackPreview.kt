package com.kanso.podcast.playback

import android.content.SharedPreferences

internal const val EXTRA_EPISODE_DURATION = "episode_duration_ms"

internal fun knownPlaybackDuration(live: Long, metadata: Long, cached: Long = 0): Long =
    listOf(live, metadata, cached).firstOrNull { it > 0 } ?: 0L

/** Small metadata preview only; the MediaSession remains the authority for the real queue. */
internal data class PlaybackPreview(val id: String, val title: String, val artist: String, val artwork: String?, val position: Long, val duration: Long) {
    companion object {
        fun read(prefs: SharedPreferences): PlaybackPreview? {
            if (!prefs.getBoolean("preview_valid", false)) return null
            val id = prefs.getString("episode_id", null)?.takeIf { it.isNotBlank() } ?: return null
            val title = prefs.getString("title", null)?.takeIf { it.isNotBlank() } ?: return null
            return PlaybackPreview(id, title, prefs.getString("artist", "").orEmpty(), prefs.getString("artwork", null),
                prefs.getLong("position", 0).coerceAtLeast(0), prefs.getLong("duration", 0).coerceAtLeast(0))
        }
    }
}
