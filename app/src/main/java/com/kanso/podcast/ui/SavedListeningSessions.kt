@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kanso.podcast.data.ListeningSessions
import com.kanso.podcast.data.ListeningSession
import com.kanso.podcast.data.KansoRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

@Composable internal fun SavedListeningSessions(player: PlayerConnection) {
    val context = LocalContext.current
    val store = remember { ListeningSessions(context.applicationContext) }
    var save by remember { mutableStateOf(false) }
    var browse by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var sessions by remember { mutableStateOf(emptyList<ListeningSession>()) }
    var deleting by remember { mutableStateOf<ListeningSession?>(null) }
    val scope = rememberCoroutineScope()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = player.queue.isNotEmpty(), onClick = { save = true; name = ""; error = null }) { Text("Guardar sesión") }
        TextButton(onClick = {
            scope.launch { runCatching { withContext(Dispatchers.IO) { store.all() } }.onSuccess { sessions = it; browse = true; error = null }.onFailure { player.notifyAction("No se pudieron leer las sesiones") } }
        }) { Text("Mis sesiones") }
    }
    if (save) AlertDialog(onDismissRequest = { save = false }, title = { Text("Guardar sesión de escucha") }, text = {
        Column {
            Text("Guarda el episodio actual y los siguientes, en ese orden. Los audios no se duplican.")
            OutlinedTextField(name, { name = it }, label = { Text("Nombre: Noticias, Viaje…") }, singleLine = true)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = {
        val ids = player.queue.drop(player.currentIndex).map { it.id }
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { store.save(name, ids) } }
                .onSuccess { save = false; player.notifyAction("Sesión guardada") }
                .onFailure { error = it.message ?: "No se pudo guardar la sesión" }
        }
    }) { Text("Guardar") } }, dismissButton = { TextButton(onClick = { save = false }) { Text("Cancelar") } })
    if (browse) AlertDialog(onDismissRequest = { browse = false }, title = { Text("Mis sesiones") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            Text("Toca una sesión para añadirla después del episodio actual; conserva el resto de la cola.")
            if (sessions.isEmpty()) Text("Aún no has guardado sesiones.")
            sessions.forEach { session ->
                Row(Modifier.fillMaxWidth()) {
                    TextButton(modifier = Modifier.weight(1f), enabled = player.controller != null, onClick = {
                        browse = false
                        player.scope.launch {
                            val repo = KansoRepository.get(context)
                            val rows = session.ids.mapNotNull { repo.episodeRow(it) }
                            if (rows.isEmpty()) player.notifyAction("Los episodios de esta sesión no están en la biblioteca. Actualiza sus podcasts.")
                            else {
                                player.enqueueBatch(rows, next = true)
                                if (rows.size < session.ids.size) player.notifyAction("${session.ids.size - rows.size} episodios ya no están en la biblioteca")
                            }
                        }
                    }) { Text("${session.name} · ${session.ids.size} episodios") }
                    IconButton(onClick = { deleting = session }) { Icon(Icons.Outlined.Delete, "Eliminar ${session.name}") }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { browse = false }) { Text("Cerrar") } })
    deleting?.let { session -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("¿Eliminar ${session.name}?") }, text = { Text("No elimina los episodios ni las descargas.") },
        confirmButton = { TextButton(onClick = { scope.launch {
            runCatching { withContext(Dispatchers.IO) { store.delete(session.name); store.all() } }
                .onSuccess { sessions = it; deleting = null }
                .onFailure { player.notifyAction("No se pudo eliminar la sesión"); deleting = null }
        } }) { Text("Eliminar") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Conservar") } }) }
}
