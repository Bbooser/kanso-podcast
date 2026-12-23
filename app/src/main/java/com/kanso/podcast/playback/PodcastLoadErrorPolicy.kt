package com.kanso.podcast.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.IOException

/** ExoPlayer owns retries, retaining its timeline, position and the user's pause intent. */
@UnstableApi
internal class PodcastLoadErrorPolicy(private val onRetry: (Int) -> Unit = {}) : DefaultLoadErrorHandlingPolicy(3) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val delay = retryDelay(loadErrorInfo.exception, loadErrorInfo.errorCount)
        if (delay != C.TIME_UNSET) onRetry(loadErrorInfo.errorCount)
        return delay
    }
}

@UnstableApi
internal fun retryDelay(error: IOException, attempt: Int): Long {
    if (attempt !in 1..3) return C.TIME_UNSET
    val transient = when (error) {
        is HttpDataSource.InvalidResponseCodeException -> error.responseCode in listOf(408, 429, 500, 502, 503, 504)
        is HttpDataSource.HttpDataSourceException -> error.type != HttpDataSource.HttpDataSourceException.TYPE_CLOSE &&
            error.reason in listOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, PlaybackException.ERROR_CODE_IO_UNSPECIFIED) &&
            error !is HttpDataSource.InvalidContentTypeException && error !is HttpDataSource.CleartextNotPermittedException && error.cause !is javax.net.ssl.SSLException
        else -> false
    }
    return if (transient) (1L shl (attempt - 1)) * 1_000 else C.TIME_UNSET
}
