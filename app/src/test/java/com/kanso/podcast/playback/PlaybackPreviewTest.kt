package com.kanso.podcast.playback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackPreviewTest {
    @Test fun pausedTimelineUsesFeedOrCachedDurationWithoutOpeningAudio() {
        assertEquals(600_000L, knownPlaybackDuration(Long.MIN_VALUE + 1, 600_000, 500_000))
        assertEquals(500_000L, knownPlaybackDuration(0, 0, 500_000))
        assertEquals(601_234L, knownPlaybackDuration(601_234, 600_000, 500_000))
        assertEquals(0L, knownPlaybackDuration(-1, 0, -1))
    }
    @Test fun oldOrIncompleteSessionsDoNotShowInventedMetadata() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("preview-test", 0)
        prefs.edit().clear().putString("episode_id", "old").commit()
        assertNull(PlaybackPreview.read(prefs))
        prefs.edit().putBoolean("preview_valid", true).commit()
        assertNull(PlaybackPreview.read(prefs))
    }

    @Test fun completePreviewKeepsMetadataAndClampsUnsetPositions() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("preview-complete", 0)
        prefs.edit().clear().putBoolean("preview_valid", true).putString("episode_id", "episode")
            .putString("title", "Episode").putString("artist", "Podcast").putString("artwork", "https://example.com/a.jpg")
            .putLong("position", 42_000).putLong("duration", 120_000).commit()
        val preview = PlaybackPreview.read(prefs)!!
        assertEquals("episode", preview.id)
        assertEquals("Podcast", preview.artist)
        assertEquals(42_000L, preview.position)
        assertEquals(120_000L, preview.duration)
        prefs.edit().putLong("position", -1).putLong("duration", Long.MIN_VALUE).commit()
        assertEquals(0L, PlaybackPreview.read(prefs)!!.duration)
        assertEquals(0L, PlaybackPreview.read(prefs)!!.position)
    }
}
