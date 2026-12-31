@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.kanso.podcast.data.EpisodeDownloads
import com.kanso.podcast.data.KansoRepository
import com.kanso.podcast.data.db.EpisodeEntity
import com.kanso.podcast.data.db.EpisodeRow
import com.kanso.podcast.data.db.PodcastEntity
import com.kanso.podcast.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.kanso.podcast.playback.KansoPlaybackService
import com.kanso.podcast.widget.KansoWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

internal data class QueueItem(val id: String, val title: String, val podcast: String, val artwork: String?, val automatic: Boolean = false)
internal data class ActionFeedback(val message: String, val undo: (() -> Unit)? = null)

internal val SPEEDS = listOf(0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f, 2.5f, 3f)

/** UI-side mirror of the playback session. State lives in the service; this only observes and sends commands. */
internal class PlayerConnection(private val context: Context) {
    private val repo = KansoRepository.get(context)
    private val preview = com.kanso.podcast.playback.PlaybackPreview.read(context.getSharedPreferences("playback_session", 0))
    val scope: CoroutineScope = MainScope() + kotlinx.coroutines.CoroutineExceptionHandler { _, failure ->
        preparing = false
        error = "No pudimos preparar el episodio. Intenta de nuevo."
        android.util.Log.e("KansoPlayer", "Playback command failed", failure)
        com.kanso.podcast.diagnostics.LocalDiagnostics.record(context, com.kanso.podcast.diagnostics.DiagnosticKind.COMMAND, failure)
    }
    var controller: MediaController? = null
    var title by mutableStateOf(preview?.title.orEmpty())
    var podcast by mutableStateOf(preview?.artist.orEmpty())
    var restoring by mutableStateOf(true)
    var restorationFailed by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var wantsPlayback by mutableStateOf(false)
    var retryAttempt by mutableIntStateOf(0)
    val pauseAvailable get() = error == null && (playing || wantsPlayback || preparing)
    val transportLabel get() = if (error != null) "Reintentar" else if (pauseAvailable) "Pausar" else "Reproducir"
    var episodeId by mutableStateOf(preview?.id.orEmpty())
    var artwork by mutableStateOf(preview?.artwork)
    var position by mutableLongStateOf(preview?.position ?: 0L)
    var duration by mutableLongStateOf(preview?.duration ?: 0L)
    var openRequest by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)
    var preparing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var localSource by mutableStateOf(false)
    private val feedbackChannel = kotlinx.coroutines.channels.Channel<ActionFeedback>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val feedback = feedbackChannel.receiveAsFlow()
    fun notifyAction(message: String, undo: (() -> Unit)? = null) { feedbackChannel.trySend(ActionFeedback(message, undo)) }
    private fun undoInsertion(c: MediaController, id: String) {
        val index = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == id } ?: return
        if (index == c.currentMediaItemIndex && c.playWhenReady) { notifyAction("El episodio ya está reproduciéndose"); return }
        c.removeMediaItem(index)
    }
    var speed by mutableFloatStateOf(1f)
    var currentIndex by mutableIntStateOf(0)
    var sleepAt by mutableLongStateOf(0L)
    var sleepEndOfEpisode by mutableStateOf(false)
    var trimSilence by mutableStateOf(false)
    var boost by mutableIntStateOf(0)
    var casting by mutableStateOf(false)
    val queue = mutableStateListOf<QueueItem>()
    val upNext: List<QueueItem> get() = queue.drop(currentIndex + 1)
    private data class PendingPlay(val episode: EpisodeEntity, val podcast: String, val artwork: String?, val startMs: Long?)
    private var pending: PendingPlay? = null
    private var sourceRequest = 0

    private fun mediaItemFor(e: EpisodeEntity, podcastTitle: String, fallbackArtwork: String?): MediaItem {
        // Keep a durable URL in the timeline. The service resolves the downloaded
        // file when opening audio, including notification/Auto playback and seeks.
        return MediaItem.Builder().setMediaId(e.id).setUri(e.audioUrl)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(e.title).setArtist(podcastTitle).setArtworkUri((e.artworkUrl ?: fallbackArtwork)?.let(Uri::parse))
                .setExtras(Bundle().apply { putLong(com.kanso.podcast.playback.EXTRA_EPISODE_DURATION, com.kanso.podcast.data.LibrarySearch.durationMs(e.duration)) }).build()).build()
    }

    private fun mediaItemsFor(rows: List<EpisodeRow>): List<MediaItem> =
        rows.map { mediaItemFor(it.episode, it.podcastTitle.orEmpty(), it.podcastArtwork) }

    /** Plays [e] next to the current item without clearing the queue (or jumps to it if already queued). */
    fun play(e: EpisodeEntity, podcastTitle: String, fallbackArtwork: String? = null, startMs: Long? = null) {
        title = e.title; podcast = podcastTitle; artwork = e.artworkUrl ?: fallbackArtwork; episodeId = e.id; openRequest++
        preparing = true; error = null
        val request = ++sourceRequest
        val c = controller ?: run { pending = PendingPlay(e, podcastTitle, fallbackArtwork, startMs); return }
        scope.launch {
            val saved = startMs ?: repo.episode(e.id)?.takeIf { !it.listened }?.progressMs ?: 0L
            error = null
            val item = mediaItemFor(e, podcastTitle, fallbackArtwork)
            if (request != sourceRequest || controller !== c) return@launch
            localSource = item.localConfiguration?.uri?.scheme == "file"
            val existing = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == e.id }
            val replaces = com.kanso.podcast.data.shouldReplaceQueue(context.getSharedPreferences("playback_options", 0).getString("play_now_mode", "KEEP"), c.currentMediaItem?.mediaId, e.id)
            val previous = if (replaces) (0 until c.mediaItemCount).map { c.getMediaItemAt(it) } else emptyList()
            val previousIndex = c.currentMediaItemIndex.coerceAtLeast(0)
            val previousPosition = c.currentPosition.coerceAtLeast(0)
            val previousPlaying = c.playWhenReady
            when {
                replaces -> c.setMediaItem(item, saved)
                existing != null -> { c.replaceMediaItem(existing, item); c.seekTo(existing, saved) }
                c.mediaItemCount == 0 -> c.setMediaItem(item, saved)
                else -> { val target = c.currentMediaItemIndex + 1; c.addMediaItem(target, item); c.seekTo(target, saved) }
            }
            c.prepare(); c.playWhenReady = true
            preparing = false
            if (replaces && previous.isNotEmpty()) notifyAction("Cola reemplazada") {
                if (c.mediaItemCount == 1 && c.currentMediaItem?.mediaId == e.id) {
                    c.setMediaItems(previous, previousIndex.coerceIn(previous.indices), previousPosition)
                    c.prepare(); c.playWhenReady = previousPlaying
                } else notifyAction("La cola cambió; no se reemplazó al deshacer")
            }
            context.getSharedPreferences("now_playing", 0).edit().putString("title", e.title).putString("podcast", podcastTitle).apply()
            launch(Dispatchers.IO) { KansoWidget().updateAll(context) }
        }
    }
    fun enqueue(e: EpisodeEntity, podcastTitle: String, fallbackArtwork: String? = null) {
        val c = controller ?: return
        scope.launch {
            val item = mediaItemFor(e, podcastTitle, fallbackArtwork)
            val existing = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == e.id }
            if (existing != null) {
                if (existing != c.currentMediaItemIndex) c.replaceMediaItem(existing, item)
                notifyAction("Este episodio ya está en la cola")
                return@launch
            }
            c.addMediaItem(item)
            if (c.mediaItemCount == 1) c.prepare()
            notifyAction("Añadido al final de la cola") { undoInsertion(c, e.id) }
        }
    }
    /** Inserts or moves an episode directly after the current one without interrupting it. */
    fun enqueueBatch(rows: List<EpisodeRow>, next: Boolean) {
        val c = controller ?: return
        scope.launch {
            val items = mediaItemsFor(rows.distinctBy { it.episode.id })
            val before = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            val anchor = c.currentMediaItem?.mediaId
            var placed = 0
            for (item in items) {
                val existing = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == item.mediaId }
                if (existing == c.currentMediaItemIndex) continue
                if (!next) {
                    if (existing == null) { c.addMediaItem(item); placed++ }
                } else {
                    val target = com.kanso.podcast.data.nextQueueIndex(c.currentMediaItemIndex, existing, c.mediaItemCount) + placed
                    if (existing == null) c.addMediaItem(target.coerceAtMost(c.mediaItemCount), item)
                    else { c.replaceMediaItem(existing, item); c.moveMediaItem(existing, target.coerceAtMost(c.mediaItemCount - 1)) }
                    placed++
                }
            }
            if (c.mediaItemCount > 0 && c.playbackState == Player.STATE_IDLE) c.prepare()
            val after = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            notifyAction(if (next) "$placed episodios colocados a continuación" else "$placed episodios nuevos añadidos al final") {
                val live = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
                val sameAnchor = c.currentMediaItem?.mediaId == anchor || (anchor == null && !c.playWhenReady)
                if (live != after || !sameAnchor) notifyAction("La cola cambió; no se deshizo el lote para conservar la reproducción")
                else {
                    for (index in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(index).mediaId !in before) c.removeMediaItem(index)
                    before.forEachIndexed { target, id ->
                        val source = (0 until c.mediaItemCount).first { c.getMediaItemAt(it).mediaId == id }
                        if (source != target) c.moveMediaItem(source, target)
                    }
                }
            }
        }
    }

    fun enqueueNext(e: EpisodeEntity, podcastTitle: String, fallbackArtwork: String? = null) {
        val c = controller ?: return
        scope.launch {
        val item = mediaItemFor(e, podcastTitle, fallbackArtwork)
        val existing = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == e.id }
        if (existing != null && existing == c.currentMediaItemIndex) return@launch
        val target = com.kanso.podcast.data.nextQueueIndex(c.currentMediaItemIndex, existing, c.mediaItemCount)
        val anchor = c.currentMediaItem?.mediaId
        if (existing == null) c.addMediaItem(target, item)
        else {
            c.replaceMediaItem(existing, item)
            if (existing != target) c.moveMediaItem(existing, target)
        }
        if (c.mediaItemCount == 1) c.prepare()
        notifyAction("Se reproducirá después del actual") {
            if (existing == null) undoInsertion(c, e.id)
            else if (c.currentMediaItem?.mediaId == anchor) {
                val now = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == e.id }
                if (now != null && existing in 0 until c.mediaItemCount) c.moveMediaItem(now, existing)
            }
        }
        }
    }
    /** [displayIndex] is relative to [upNext]. */
    fun removeQueued(displayIndex: Int) {
        val c = controller ?: return
        val actual = c.currentMediaItemIndex + 1 + displayIndex
        if (actual !in 0 until c.mediaItemCount) return
        val item = c.getMediaItemAt(actual)
        val anchor = c.currentMediaItem?.mediaId
        c.removeMediaItem(actual)
        notifyAction("Episodio quitado de la cola") {
            if ((0 until c.mediaItemCount).none { c.getMediaItemAt(it).mediaId == item.mediaId }) {
                val at = if (c.currentMediaItem?.mediaId == anchor) actual.coerceAtMost(c.mediaItemCount) else c.mediaItemCount
                c.addMediaItem(at, item)
            }
        }
    }
    fun playQueued(id: String) {
        val c = controller ?: return
        val request = ++sourceRequest
        preparing = true; error = null
        scope.launch {
            val episode = repo.episode(id)
            if (request != sourceRequest || controller !== c) return@launch
            // Resolve identity after Room returns: reordering/automatic advancement
            // may have changed the index while the request was suspended.
            val actual = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == id }
            if (actual == null) { preparing = false; notifyAction("El episodio ya no está en la cola"); return@launch }
            val saved = com.kanso.podcast.playback.queueResumePosition(c.currentMediaItem?.mediaId, id,
                c.currentPosition, episode?.progressMs ?: 0L, episode?.listened ?: false)
            if (episode != null) {
                val old = c.getMediaItemAt(actual)
                c.replaceMediaItem(actual, mediaItemFor(episode, old.mediaMetadata.artist?.toString().orEmpty(), old.mediaMetadata.artworkUri?.toString()))
            }
            c.seekTo(actual, saved); c.prepare(); c.play()
            preparing = false; openRequest++
        }
    }
    /** Replaces the queue with [rows] (e.g. "Reproducir todo" in a playlist). */
    fun playAll(rows: List<EpisodeRow>) {
        val c = controller ?: return
        if (rows.isEmpty()) return
        val request = ++sourceRequest
        scope.launch {
        val items = mediaItemsFor(rows)
        if (request != sourceRequest || controller !== c) return@launch
        val first = rows.first().episode
        c.setMediaItems(items, 0, if (first.listened) 0 else first.progressMs); c.prepare(); c.playWhenReady = true
        openRequest++
        }
    }
    /** Reorders within [upNext]. */
    fun move(fromDisplay: Int, toDisplay: Int) {
        val c = controller ?: return
        val base = c.currentMediaItemIndex + 1
        val from = base + fromDisplay; val to = base + toDisplay
        if (from != to && from in 0 until c.mediaItemCount && to in base until c.mediaItemCount) c.moveMediaItem(from, to)
    }
    fun moveQueued(id: String, delta: Int) {
        val c = controller ?: return
        val base = c.currentMediaItemIndex + 1
        val actual = (base until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == id } ?: return
        val target = actual + delta
        if (target in base until c.mediaItemCount) c.moveMediaItem(actual, target)
    }
    fun editQueued(ids: Set<String>, action: com.kanso.podcast.data.QueueBulkEdit) {
        val c = controller ?: return
        val before = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
        val beforeIds = before.map { it.mediaId }
        val anchor = c.currentMediaItem?.mediaId
        val base = c.currentMediaItemIndex.coerceAtLeast(-1) + 1
        val future = beforeIds.drop(base).filter { it in ids }
        val target = com.kanso.podcast.data.editedQueue(beforeIds, c.currentMediaItemIndex, ids, action)
        if (target == beforeIds) { notifyAction("La cola ya está en ese orden"); return }
        val origins = context.getSharedPreferences("queue_origins", 0)
        val automatic = origins.getStringSet("automatic", emptySet()).orEmpty().toSet()
        fun arrange(items: List<MediaItem>) {
            val liveIds = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            com.kanso.podcast.data.queueRemovalIndices(liveIds, c.currentMediaItemIndex, items.map { it.mediaId }).forEach(c::removeMediaItem)
            items.drop(base).forEachIndexed { offset, item ->
                val at = base + offset
                val from = (at until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == item.mediaId }
                if (from == null) c.addMediaItem(at, item) else if (from != at) c.moveMediaItem(from, at)
            }
        }
        val occurrences = before.groupBy { it.mediaId }.mapValues { it.value.toMutableList() }
        arrange(target.map { id -> occurrences.getValue(id).removeAt(0) })
        val after = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        notifyAction(if (action == com.kanso.podcast.data.QueueBulkEdit.REMOVE) "${future.size} episodios quitados de la cola" else "${future.size} episodios movidos") {
            val live = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            if (live != after || c.currentMediaItem?.mediaId != anchor || c.currentMediaItemIndex != base - 1) notifyAction("La cola cambió; se conserva la reproducción actual")
            else {
                origins.edit().putStringSet("automatic", automatic).apply()
                arrange(before)
            }
        }
    }
    fun clearUpNext() { editQueued(upNext.map { it.id }.toSet(), com.kanso.podcast.data.QueueBulkEdit.REMOVE) }
    fun setEffects(trim: Boolean? = null, boostLevel: Int? = null) {
        val args = Bundle().apply { trim?.let { putBoolean(KansoPlaybackService.EXTRA_TRIM_SILENCE, it) }; boostLevel?.let { putInt(KansoPlaybackService.EXTRA_BOOST, it) } }
        trim?.let { trimSilence = it }; boostLevel?.let { boost = it }
        controller?.sendCustomCommand(SessionCommand(KansoPlaybackService.COMMAND_EFFECTS, Bundle.EMPTY), args)
    }
    fun enableCast() { controller?.sendCustomCommand(SessionCommand(KansoPlaybackService.COMMAND_ENABLE_CAST, Bundle.EMPTY), Bundle.EMPTY) }
    fun addBookmark() {
        val id = episodeId.takeIf { it.isNotBlank() } ?: return
        val pos = controller?.currentPosition ?: position
        scope.launch { repo.addBookmark(id, pos, "Marcador en ${formatTime(pos)}") }
    }
    fun toggle() {
        if (pauseAvailable) { sourceRequest++; pending = null; preparing = false; controller?.pause() }
        else resumeWithFreshSource()
    }
    private fun resumeWithFreshSource() {
        val c = controller ?: return
        val request = ++sourceRequest
        scope.launch {
            val current = c.currentMediaItem ?: return@launch
            preparing = true
            val e = repo.episode(current.mediaId)
            val position = c.currentPosition.coerceAtLeast(0)
            val item = e?.let { mediaItemFor(it, podcast, artwork) }
            if (request != sourceRequest || controller !== c) return@launch
            if (c.currentMediaItem?.mediaId != current.mediaId) { preparing = false; return@launch }
            localSource = (item ?: current).localConfiguration?.uri?.scheme == "file"
            if (item != null && item.localConfiguration?.uri != current.localConfiguration?.uri) {
                c.replaceMediaItem(c.currentMediaItemIndex, item); c.seekTo(position)
            }
            error = null; c.prepare(); c.play()
            preparing = false
        }
    }
    fun seekTo(ms: Long) { controller?.seekTo(ms.coerceAtLeast(0)) }
    fun seekBy(delta: Long) { controller?.let { it.seekTo((it.currentPosition + delta).coerceAtLeast(0)) } }
    val backSeconds get() = context.getSharedPreferences("playback_options", 0).getInt("back_seconds", 30).takeIf { it in listOf(10, 15, 30, 60) } ?: 30
    val forwardSeconds get() = context.getSharedPreferences("playback_options", 0).getInt("forward_seconds", 30).takeIf { it in listOf(10, 15, 30, 60) } ?: 30
    fun skipBack() { seekBy(-backSeconds * 1_000L) }
    fun skipForward() { seekBy(forwardSeconds * 1_000L) }
    fun cycleSpeed() { speed = SPEEDS.firstOrNull { it > speed + 0.01f } ?: SPEEDS.first(); controller?.setPlaybackSpeed(speed) }
    fun setSleepTimer(minutes: Int) { controller?.sendCustomCommand(SessionCommand(KansoPlaybackService.COMMAND_SLEEP_TIMER, Bundle.EMPTY), Bundle().apply { putInt(KansoPlaybackService.ARG_MINUTES, minutes) }) }
    fun readSleepExtras(extras: Bundle) {
        restoring = extras.getBoolean("restoring_session", false)
        restorationFailed = extras.getBoolean("restoration_failed", false)
        if (!restoring && controller?.mediaItemCount == 0 && pending == null && !preparing) {
            title = ""; podcast = ""; artwork = null; episodeId = ""; position = 0L; duration = 0L
        }
        retryAttempt = extras.getInt("retry_attempt", 0)
        localSource = extras.getBoolean("local_source", false)
        sleepAt = extras.getLong(KansoPlaybackService.EXTRA_SLEEP_AT, 0L); sleepEndOfEpisode = extras.getBoolean(KansoPlaybackService.EXTRA_SLEEP_END_OF_EPISODE, false)
        trimSilence = extras.getBoolean(KansoPlaybackService.EXTRA_TRIM_SILENCE, false); boost = extras.getInt(KansoPlaybackService.EXTRA_BOOST, 0)
        casting = extras.getBoolean(KansoPlaybackService.EXTRA_CASTING, false)
    }
    fun retry() { resumeWithFreshSource() }

    fun attach(c: MediaController) {
        controller = c
        fun syncQueue() { val automatic = context.getSharedPreferences("queue_origins", 0).getStringSet("automatic", emptySet()).orEmpty(); currentIndex = c.currentMediaItemIndex.coerceAtLeast(0); queue.clear(); for (i in 0 until c.mediaItemCount) { val item = c.getMediaItemAt(i); queue.add(QueueItem(item.mediaId, item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty(), item.mediaMetadata.artworkUri?.toString(), item.mediaId in automatic)) } }
        fun syncMetadata() { c.currentMediaItem?.let { item ->
            val sameEpisode = episodeId == item.mediaId
            duration = com.kanso.podcast.playback.knownPlaybackDuration(c.duration, item.mediaMetadata.extras?.getLong(com.kanso.podcast.playback.EXTRA_EPISODE_DURATION, 0) ?: 0, if (sameEpisode) duration else 0)
            title = item.mediaMetadata.title?.toString().orEmpty(); podcast = item.mediaMetadata.artist?.toString().orEmpty(); artwork = item.mediaMetadata.artworkUri?.toString(); episodeId = item.mediaId
            localSource = item.localConfiguration?.uri?.scheme == "file"
        } }
        syncQueue(); syncMetadata(); playing = c.isPlaying; speed = c.playbackParameters.speed; readSleepExtras(c.sessionExtras)
        buffering = c.playbackState == Player.STATE_BUFFERING
        wantsPlayback = c.playWhenReady
        error = c.playerError?.let { "No se pudo cargar el audio. Toca Reintentar." }
        pending?.let { (e, t, a, start) -> pending = null; play(e, t, a, start) }
        c.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { buffering = state == Player.STATE_BUFFERING; if (state == Player.STATE_READY) preparing = false }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { wantsPlayback = playWhenReady }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; context.getSharedPreferences("now_playing", 0).edit().putBoolean("is_playing", isPlaying).apply(); scope.launch(Dispatchers.IO) { KansoWidget().updateAll(context) } }
            override fun onMediaMetadataChanged(metadata: MediaMetadata) { syncMetadata(); syncQueue() }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { syncMetadata(); syncQueue() }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) { syncQueue() }
            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) { speed = playbackParameters.speed }
            override fun onPlayerError(e: PlaybackException) { preparing = false; buffering = false; error = when (e.errorCode) {
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "El servidor no ofrece este audio ahora. Reintenta o actualiza los episodios del podcast."
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "El archivo descargado ya no existe. Elimina la descarga y vuelve a descargar el episodio."
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "No hay conexión con el servidor del podcast."
                PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Este episodio usa una conexión no segura (http)."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "No pudimos leer el audio. Si está descargado, elimina la descarga y vuelve a intentarlo."
                else -> e.localizedMessage ?: "No se pudo reproducir este episodio."
            } }
        })
    }
}

@Composable internal fun rememberPlayerConnection(): PlayerConnection {
    val context = LocalContext.current
    val connection = remember { PlayerConnection(context.applicationContext) }
    DisposableEffect(Unit) {
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, KansoPlaybackService::class.java)))
            .setListener(object : MediaController.Listener { override fun onExtrasChanged(controller: MediaController, extras: Bundle) { connection.readSleepExtras(extras) } })
            .buildAsync()
        future.addListener({ runCatching { future.get() }.onSuccess(connection::attach).onFailure {
            connection.preparing = false
            connection.restoring = false
            connection.error = "No se pudo conectar con el reproductor. Cierra y vuelve a abrir la app."
        } }, ContextCompat.getMainExecutor(context))
        onDispose { MediaController.releaseFuture(future); connection.controller = null; connection.scope.cancel() }
    }
    LaunchedEffect(Unit) { while (true) { connection.controller?.takeIf { !connection.restoring && it.currentMediaItem != null }?.let {
        connection.position = it.currentPosition.coerceAtLeast(0)
        connection.duration = com.kanso.podcast.playback.knownPlaybackDuration(it.duration, it.currentMediaItem?.mediaMetadata?.extras?.getLong(com.kanso.podcast.playback.EXTRA_EPISODE_DURATION, 0) ?: 0, connection.duration)
    }; delay(500) } }
    return connection
}
