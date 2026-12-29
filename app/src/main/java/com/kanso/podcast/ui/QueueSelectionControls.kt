@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kanso.podcast.data.QueueBulkEdit

/** The same controls in the full queue and the player sheet. */
@Composable internal fun QueueSelectionControls(player: PlayerConnection, items: List<QueueItem>, selected: Set<String>?, onSelection: (Set<String>?) -> Unit, modifier: Modifier = Modifier, onApplied: () -> Unit = {}) {
    if (selected == null) {
        if (items.isNotEmpty()) OutlinedButton(onClick = { onSelection(emptySet()) }, modifier = modifier.fillMaxWidth()) { Text("Seleccionar varios de la cola") }
        return
    }
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onSelection(null) }) { Icon(Icons.Default.Close, "Salir de selección de la cola") }
            Text("${selected.size} seleccionados", Modifier.weight(1f))
            TextButton(onClick = { onSelection(if (selected.size == items.map { it.id }.distinct().size) emptySet() else items.map { it.id }.toSet()) }) { Text(if (selected.size == items.map { it.id }.distinct().size) "Ninguno" else "Todos") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Siguientes" to QueueBulkEdit.NEXT, "Al final" to QueueBulkEdit.LAST, "Quitar" to QueueBulkEdit.REMOVE).forEach { (label, action) ->
                TextButton(enabled = selected.isNotEmpty() && player.controller != null, onClick = { player.editQueued(selected, action); onSelection(null); onApplied() }) { Text(label) }
            }
        }
    }
}

@Composable internal fun QueueRowActions(player: PlayerConnection, item: QueueItem, index: Int, lastIndex: Int) {
    var options by remember(item.id) { mutableStateOf(false) }
    IconButton(onClick = { player.playQueued(item.id) }) { Icon(Icons.Default.PlayArrow, "Reproducir ${item.title}") }
    Box {
        IconButton(onClick = { options = true }) { Icon(Icons.Default.MoreVert, "Ordenar o quitar ${item.title}") }
        DropdownMenu(options, { options = false }) {
            DropdownMenuItem(text = { Text("Reproducir siguiente") }, enabled = index > 0, onClick = { options = false; player.editQueued(setOf(item.id), QueueBulkEdit.NEXT) })
            DropdownMenuItem(text = { Text("Subir un lugar") }, enabled = index > 0, onClick = { options = false; player.moveQueued(item.id, -1) })
            DropdownMenuItem(text = { Text("Bajar un lugar") }, enabled = index < lastIndex, onClick = { options = false; player.moveQueued(item.id, 1) })
            DropdownMenuItem(text = { Text("Mover al final") }, enabled = index < lastIndex, onClick = { options = false; player.editQueued(setOf(item.id), QueueBulkEdit.LAST) })
            DropdownMenuItem(text = { Text("Quitar de la cola") }, onClick = { options = false; player.editQueued(setOf(item.id), QueueBulkEdit.REMOVE) })
        }
    }
}
