package com.kanso.podcast.ui

import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import com.kanso.podcast.data.ScheduledBackupWorker

@Composable internal fun ScheduledBackupSettings() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("scheduled_backups", 0) }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val tree = remember(revision) { prefs.getString("tree", null) }
    val days = remember(revision) { prefs.getInt("days", 0) }
    val keep = remember(revision) { prefs.getInt("keep", 3) }
    val last = remember(revision) { prefs.getLong("last_success", 0) }
    val error = remember(revision) { prefs.getString("error", null) }
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.edit().putString("tree", uri.toString()).remove("error").apply()
            ScheduledBackupWorker.schedule(context, prefs.getInt("days", 0))
            message = "Carpeta seleccionada"
        }.onFailure { message = "No se pudo guardar el permiso de la carpeta." }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Respaldos automáticos", style = MaterialTheme.typography.titleMedium)
        Text("Guarda biblioteca, carpetas, progreso y ajustes. No incluye audios. Android decide la hora exacta de ejecución.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { picker.launch(tree?.let(android.net.Uri::parse)) }) { Text(if (tree == null) "Elegir carpeta" else "Cambiar carpeta") }
        if (tree != null) Text("Destino: ${android.net.Uri.decode(tree.substringAfterLast('/'))}/Kanso Automatic Backups", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(0 to "No", 1 to "Diario", 7 to "Semanal").forEach { (value, label) ->
                FilterChip(selected = days == value, enabled = tree != null || value == 0, onClick = {
                    prefs.edit().putInt("days", value).apply(); ScheduledBackupWorker.schedule(context, value)
                }, label = { Text(label) })
            }
        }
        Text("Copias a conservar", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (3..5).forEach { value -> FilterChip(selected = keep == value, onClick = { prefs.edit().putInt("keep", value).apply() }, label = { Text("$value") }) }
        }
        Button(enabled = tree != null, onClick = { ScheduledBackupWorker.now(context); message = "Respaldo solicitado. La fecha se actualizará al terminar." }) { Text("Respaldar ahora") }
        Text(if (last == 0L) "Aún no hay un respaldo automático completado" else "Último respaldo: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(last))}", style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text("Para restaurar, usa Restaurar respaldo y elige un archivo .kansobackup de esa carpeta. Solo se rotan los archivos automáticos de Kanso.", style = MaterialTheme.typography.bodySmall)
    }
}
