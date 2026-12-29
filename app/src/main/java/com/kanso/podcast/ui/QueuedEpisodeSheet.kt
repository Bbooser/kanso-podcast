@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kanso.podcast.data.KansoRepository
import com.kanso.podcast.data.QueueBulkEdit
import com.kanso.podcast.data.db.EpisodeRow
import kotlinx.coroutines.CancellationException

/** Queue taps use the same episode actions in both queue views, without starting audio. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun QueuedEpisodeSheet(id: String?, player: PlayerConnection, onDismiss: () -> Unit) {
    if (id == null) return
    val context = LocalContext.current
    val repo = remember { KansoRepository.get(context.applicationContext) }
    var row by remember(id) { mutableStateOf<EpisodeRow?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var failed by remember(id) { mutableStateOf(false) }
    var revision by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, revision) {
        loading = true; failed = false
        try { row = repo.episodeRow(id) }
        catch (e: Exception) { if (e is CancellationException) throw e; failed = true }
        finally { loading = false }
    }
    val episode = row
    if (episode != null) {
        val downloaded by repo.downloadedIds.collectAsStateWithLifecycle(emptySet())
        EpisodeSheet(episode, player, id in downloaded, onDismiss, onOpenPodcast = null, queued = true)
    } else ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(player.queue.firstOrNull { it.id == id }?.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
            when {
                loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                failed -> {
                    Text("No pudimos cargar las opciones del episodio.")
                    OutlinedButton(onClick = { revision++ }) { Text("Reintentar") }
                }
                else -> Text("El episodio ya no está en la biblioteca. Puedes reproducirlo desde la cola o quitarlo.")
            }
            if (!loading) {
                Button(onClick = { player.playQueued(id); onDismiss() }, enabled = player.controller != null, modifier = Modifier.fillMaxWidth()) { Text("Reproducir ahora") }
                TextButton(onClick = { player.editQueued(setOf(id), QueueBulkEdit.REMOVE); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Quitar de la cola") }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
