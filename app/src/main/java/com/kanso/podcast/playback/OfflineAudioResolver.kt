package com.kanso.podcast.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.kanso.podcast.data.EpisodeDownloads
import java.util.concurrent.ConcurrentHashMap

/** Resolves again on the playback loader thread: a queued stream may now be downloaded. */
@UnstableApi
internal class OfflineAudioResolver(
    private val context: Context,
    private val onSource: (String, Boolean) -> Unit = { _, _ -> }
) : ResolvingDataSource.Resolver {
    private val episodesByUrl = ConcurrentHashMap<String, String>()

    fun register(items: List<MediaItem>) {
        items.forEach { item ->
            item.localConfiguration?.uri?.takeIf { it.scheme == "https" || it.scheme == "http" }
                ?.let { episodesByUrl[it.toString()] = item.mediaId }
        }
    }

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val id = episodesByUrl[dataSpec.uri.toString()] ?: return dataSpec
        val uri = EpisodeDownloads.playableUri(context, id, dataSpec.uri.toString())
        onSource(id, uri.scheme == "file")
        return if (uri == dataSpec.uri) dataSpec else dataSpec.withUri(uri)
    }
}

/** Prefer identity when queue order changed between the last position and queue writes. */
internal fun restoredQueueIndex(ids: List<String>, episodeId: String?, fallbackIndex: Int): Int =
    ids.indexOf(episodeId).takeIf { it >= 0 } ?: fallbackIndex.coerceIn(0, (ids.size - 1).coerceAtLeast(0))
