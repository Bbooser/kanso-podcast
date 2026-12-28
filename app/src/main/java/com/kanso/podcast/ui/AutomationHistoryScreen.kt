package com.kanso.podcast.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kanso.podcast.data.AutomationEvent
import com.kanso.podcast.data.AutomationHistory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable internal fun AutomationHistoryScreen(onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<AutomationEvent>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    LaunchedEffect(Unit) { while (true) {
        runCatching { AutomationHistory.recent(context) }.onSuccess { events = it; error = null }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            error = "No se pudo leer la actividad. Vuelve a intentarlo."
        }
        delay(3_000)
    } }
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("¿Vaciar la actividad reciente?") },
        text = { Text("Solo borra este registro. Conserva tus episodios, reglas y protecciones de descarga.") },
        confirmButton = { TextButton(onClick = { clear = false; scope.launch { AutomationHistory.clear(context); events = emptyList() } }) { Text("Vaciar registro") } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Cancelar") } })
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(Kanso.screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Actividad automática", "Lo que Kanso hizo y por qué.", onBack = onBack) { TextButton(enabled = !events.isNullOrEmpty(), onClick = { clear = true }) { Text("Vaciar") } } }
        item { Text("Hasta 200 acciones registradas desde la versión 0.4.27. Una solicitud no se muestra como completada hasta comprobar su estado en Android. La disponibilidad actual se consulta en Descargas.", style = MaterialTheme.typography.bodySmall) }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (events == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (events?.isEmpty() == true) item { Text("Todavía no hay actividad registrada. Aquí aparecerán las descargas automáticas, los archivados al terminar, los borrados automáticos y los cambios de protección.") }
        items(events.orEmpty()) { event ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(when (event.kind) {
                        "download_requested" -> "Descarga solicitada"
                        "download_done" -> "Descarga completada"
                        "download_failed" -> "Descarga fallida"
                        "download_deleted" -> "Descarga eliminada automáticamente"
                        "archived" -> "Archivado al terminar"
                        "protection" -> "Protección de descarga"
                        "download_untracked" -> "Solicitud ya no registrada"
                        "error" -> "Revisión incompleta"
                        else -> "Regla de automatización"
                    }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(event.title, style = MaterialTheme.typography.titleSmall)
                    Text(event.detail, style = MaterialTheme.typography.bodySmall)
                    Text(date.format(Date(event.time)), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
