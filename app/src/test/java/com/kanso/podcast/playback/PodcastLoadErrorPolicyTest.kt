package com.kanso.podcast.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileNotFoundException
import java.io.IOException

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PodcastLoadErrorPolicyTest {
    private val spec = DataSpec.Builder().setUri("https://example.com/episode.mp3").build()

    @Test fun networkFailuresBackOffAndStopAfterThreeRetries() {
        val error = HttpDataSource.HttpDataSourceException(IOException("offline"), spec, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, C.TIME_UNSET), (1..4).map { retryDelay(error, it) })
    }

    @Test fun retriesTemporaryServerFailuresButNotMissingOrForbiddenAudio() {
        fun response(code: Int) = HttpDataSource.InvalidResponseCodeException(code, "HTTP", null, emptyMap(), spec, ByteArray(0))
        assertEquals(1_000L, retryDelay(response(503), 1))
        assertEquals(1_000L, retryDelay(response(429), 1))
        assertEquals(C.TIME_UNSET, retryDelay(response(404), 1))
        assertEquals(C.TIME_UNSET, retryDelay(response(403), 1))
        assertEquals(C.TIME_UNSET, retryDelay(FileNotFoundException(), 1))
    }
}
