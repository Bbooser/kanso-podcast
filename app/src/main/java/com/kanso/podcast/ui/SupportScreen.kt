@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kanso.podcast.BuildConfig
import com.kanso.podcast.diagnostics.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun SupportScreen(player: PlayerConnection, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var description by rememberSaveable { mutableStateOf("") }
    var preview by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var technical by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(revision) {
        technical = null; loading = true
        val snapshot = PlaybackDiagnosticSnapshot(when {
            player.restoring -> "Recuperando sesión"
            player.controller == null -> "Sin conexión al servicio"
            player.error != null -> "Error"
            player.preparing || player.buffering -> "Cargando"
            player.playing -> "Reproduciendo"
            else -> "En pausa"
        }, player.localSource, player.casting, player.queue.size, player.controller?.playerError?.errorCode)
        try {
            val result = withContext(Dispatchers.IO) {
                val events = LocalDiagnostics.store(context).events()
                technicalReport(context, snapshot, events) to events.size
            }
            technical = result.first; count = result.second
        } catch (e: Exception) { if (e is CancellationException) throw e; message = "No se pudo preparar el reporte. Intenta actualizarlo." }
        finally { loading = false }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = pendingExport; pendingExport = null
        if (uri != null && text != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri) ?: error("No output stream")
                    stream.bufferedWriter().use { it.write(text) }
                }
                message = "Reporte guardado"
            } catch (e: Exception) { if (e is CancellationException) throw e; message = "No se pudo guardar el reporte. Intenta otra ubicación." }
            finally { busy = false }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("¿Borrar los registros técnicos?") },
        text = { Text("Tu biblioteca, cola, progreso y descargas se conservan.") },
        confirmButton = { TextButton(onClick = {
            confirmClear = false
            scope.launch {
                busy = true
                try { withContext(Dispatchers.IO) { LocalDiagnostics.store(context).clear() }; revision++; message = "Registros técnicos borrados" }
                catch (e: Exception) { if (e is CancellationException) throw e; message = "No se pudieron borrar los registros" }
                finally { busy = false }
            }
        }) { Text("Borrar registros") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } })
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(Kanso.screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Ayuda y reportes", "Kanso ${BuildConfig.VERSION_NAME} · código ${BuildConfig.VERSION_CODE}", onBack) }
        item { Text("Si algo falla, describe los pasos y comparte un reporte con la persona que te ayuda a probar Kanso.") }
        item { Text("Los errores se guardan en este dispositivo. El reporte incluye versión, modelo, estado de red y reproducción; excluye tu biblioteca y los enlaces de los podcasts. Lo que escribas se añadirá al reporte.", style = MaterialTheme.typography.bodySmall) }
        item { OutlinedTextField(description, { description = it.take(4_000) }, Modifier.fillMaxWidth(), label = { Text("¿Qué ocurrió y cómo repetirlo?") }, minLines = 4, supportingText = { Text("${description.length}/4000 · Revisa el texto antes de compartirlo") }) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { revision++ }, enabled = !busy && !loading) { Text("Actualizar datos") }
                TextButton(onClick = { preview = !preview }, enabled = technical != null) { Text(if (preview) "Ocultar reporte" else "Ver reporte") }
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        technical?.let { report ->
            val body = reportWithDescription(report, description)
            if (preview) item { SelectionContainer { Text(body, style = MaterialTheme.typography.bodySmall) } }
            item {
                Button(onClick = {
                    try {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_SUBJECT, "Reporte Kanso ${BuildConfig.VERSION_NAME}")
                            .putExtra(android.content.Intent.EXTRA_TEXT, body)
                        context.startActivity(android.content.Intent.createChooser(intent, "Compartir reporte"))
                    } catch (_: android.content.ActivityNotFoundException) { message = "No hay una app disponible para compartir. Puedes guardar el reporte." }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Compartir reporte…") }
            }
            item { OutlinedButton(onClick = { pendingExport = body; exporter.launch("Kanso-reporte-${BuildConfig.VERSION_NAME}.txt") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Guardar reporte como archivo") } }
        }
        message?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        if (technical != null) item { Text("$count errores recientes registrados. Los bloqueos y las interrupciones del sistema no siempre dejan un registro.", style = MaterialTheme.typography.bodySmall) }
        item { TextButton(onClick = { confirmClear = true }, enabled = !busy && technical != null && count > 0) { Text("Borrar registros técnicos") } }
    }
}
