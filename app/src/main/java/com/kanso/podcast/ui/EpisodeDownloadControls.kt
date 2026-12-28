package com.kanso.podcast.ui

import android.app.DownloadManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kanso.podcast.data.EpisodeDownloads
import com.kanso.podcast.data.downloadStatusText
import com.kanso.podcast.data.KansoRepository
import com.kanso.podcast.data.DownloadRetention
import com.kanso.podcast.data.AutomationHistory
import com.kanso.podcast.data.db.EpisodeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class EpisodeDownload(val id: Long?, val status: Int, val bytes: Long, val total: Long, val ready: Boolean, val reason: Int = 0) {
    val active get() = status in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)
}

private suspend fun episodeDownload(context: Context, episodeId: String): EpisodeDownload = withContext(Dispatchers.IO) {
    val known = KansoRepository.get(context).downloadFor(episodeId)
    val ready = EpisodeDownloads.localFile(context, episodeId) != null
    if (known == null) return@withContext EpisodeDownload(null, 0, 0, 0, ready)
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    manager.query(DownloadManager.Query().setFilterById(known.downloadId)).use { c ->
        if (!c.moveToFirst()) EpisodeDownload(known.downloadId, 0, 0, 0, ready)
        else EpisodeDownload(known.downloadId, c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)), ready,
            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)))
    }
}

@Composable internal fun EpisodeDownloadControls(episode: EpisodeEntity, podcast: String, player: PlayerConnection) {
    val context = LocalContext.current
    var state by remember(episode.id) { mutableStateOf<EpisodeDownload?>(null) }
    var message by remember(episode.id) { mutableStateOf<String?>(null) }
    var busy by remember(episode.id) { mutableStateOf(false) }
    var revision by remember(episode.id) { mutableIntStateOf(0) }
    var kept by remember(episode.id) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(episode.id, revision) {
        while (true) {
            runCatching {
                val download = episodeDownload(context, episode.id)
                download to withContext(Dispatchers.IO) { episode.id in DownloadRetention.ids(context) }
            }.onSuccess { state = it.first; kept = it.second }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                message = "No se pudo consultar la descarga o su protección. Intenta de nuevo."
            }
            delay(1_500)
        }
    }
    val current = state
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(when {
            current == null -> "Consultando descarga…"
            current.ready -> "Descargado · disponible sin conexión"
            current.id != null -> downloadStatusText(current.status, current.reason, current.ready, current.bytes, current.total)
            else -> "Guarda este episodio para escucharlo sin internet"
        }, style = MaterialTheme.typography.bodySmall)
        if (current?.active == true) {
            Text(downloadSizeLabel(current.bytes, current.total), style = MaterialTheme.typography.bodySmall)
            if (current.total > 0) LinearProgressIndicator(progress = { (current.bytes.toFloat() / current.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
        if (current?.ready != true) OutlinedButton(enabled = !busy && current != null, modifier = Modifier.fillMaxWidth(), onClick = {
            busy = true; message = null
            player.scope.launch {
                runCatching {
                    if (current?.active == true && current.id != null) EpisodeDownloads.remove(context, current.id)
                    else EpisodeDownloads.enqueue(context, episode.id, episode.audioUrl, episode.title, podcast)
                }.onSuccess { revision++ }.onFailure { message = "No se pudo completar la acción. Comprueba la conexión y vuelve a intentar." }
                busy = false
            }
        }) { Text(if (busy) "Un momento…" else if (current?.active == true) "Cancelar descarga" else if (current?.id != null) "Reintentar descarga" else "Descargar episodio") }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Conservar descarga", style = MaterialTheme.typography.titleSmall)
                Text("Evita el borrado automático y la limpieza de escuchados. Aún puedes eliminarla manualmente.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = kept == true, enabled = kept != null && !busy, onCheckedChange = { value ->
                busy = true; message = null
                player.scope.launch {
                    runCatching { withContext(Dispatchers.IO) {
                        DownloadRetention.set(context, episode.id, value)
                        AutomationHistory.record(context, "protection", episode.title, if (value) "Conservar descarga activado; se excluye de las limpiezas automáticas." else "Conservar descarga desactivado; vuelve a seguir las reglas de limpieza.")
                    } }.onSuccess { kept = value }.onFailure { message = "No se pudo guardar la protección. Intenta de nuevo." }
                    busy = false
                }
            })
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}
