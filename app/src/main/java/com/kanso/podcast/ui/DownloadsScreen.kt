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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.kanso.podcast.data.downloadStatusText
import com.kanso.podcast.data.failedDownload
import com.kanso.podcast.data.KansoRepository
import com.kanso.podcast.data.db.EpisodeEntity
import com.kanso.podcast.data.db.EpisodeRow
import com.kanso.podcast.data.db.PodcastEntity
import com.kanso.podcast.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import android.app.DownloadManager
import kotlinx.coroutines.delay

private data class LocalDownload(val id: Long, val title: String, val status: Int, val uri: String?, val source: String?, val downloaded: Long, val total: Long, val reason: Int, val available: Boolean)

private enum class DownloadFilter(val label: String) { All("Todas"), Ready("Listas"), Active("En proceso"), Failed("Fallidas") }

@Composable internal fun DownloadsScreen(player: PlayerConnection, modifier: Modifier, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { KansoRepository.get(context.applicationContext) }
    var message by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<EpisodeRow?>(null) }
    selected?.let { row -> EpisodeSheet(row, player, downloaded = true, onDismiss = { selected = null }, onOpenPodcast = null) }
    fun useDownload(download: LocalDownload, queue: Boolean) {
        scope.launch {
            runCatching {
                val known = repo.downloadById(download.id)
                val row = known?.let { repo.episodeRow(it.episodeId) }
                if (row == null) { message = "No encontramos este episodio en la biblioteca. Abre su podcast para actualizarlo."; return@launch }
                if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { EpisodeDownloads.localFile(context, row.episode.id) } == null) { message = "El archivo ya no está disponible. Elimina esta descarga y descárgalo de nuevo desde el podcast."; return@launch }
                if (queue) { player.enqueue(row.episode, row.podcastTitle.orEmpty(), row.podcastArtwork); message = "Episodio disponible en la cola" }
                else selected = row
            }.onFailure { message = "No pudimos abrir la descarga. Intenta descargar el episodio de nuevo." }
        }
    }
    var downloads by remember { mutableStateOf(emptyList<LocalDownload>()) }
    var loading by remember { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var podcastTitles by remember { mutableStateOf(emptyMap<Long, String>()) }
    val visible = downloads.filter { d -> when (filter) {
        DownloadFilter.All -> true
        DownloadFilter.Ready -> d.available
        DownloadFilter.Failed -> failedDownload(d.status, d.available)
        DownloadFilter.Active -> d.status in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)
    } && matchesDownload(query, d.title, podcastTitles[d.id].orEmpty()) }
    var retrying by remember { mutableStateOf(false) }
    var retryIds by remember { mutableStateOf<List<Long>?>(null) }
    retryIds?.let { ids -> AlertDialog(onDismissRequest = { retryIds = null }, title = { Text("¿Reintentar ${ids.size} descargas?") },
        text = { Text("Incluye solo las fallidas visibles con estos filtros. Se descargarán desde el inicio y respetarán tu ajuste de Wi-Fi.") },
        confirmButton = { TextButton(onClick = {
            retryIds = null; retrying = true
            player.scope.launch {
                try {
                    val result = EpisodeDownloads.retryFailed(context, ids)
                    message = "${result.requested} solicitadas · ${result.skipped} ya no necesitaban reintento · ${result.failed} no se pudieron solicitar"
                    downloads = queryDownloads(context)
                } finally { retrying = false }
            }
        }) { Text("Reintentar") } }, dismissButton = { TextButton(onClick = { retryIds = null }) { Text("Cancelar") } }) }
    var pendingRemoval by remember { mutableStateOf<LocalDownload?>(null) }
    pendingRemoval?.let { download ->
        AlertDialog(onDismissRequest = { pendingRemoval = null },
            title = { Text("¿Eliminar descarga?") },
            text = { Text("${download.title}\n\nSe eliminará el archivo del dispositivo. Podrás descargarlo de nuevo desde el podcast.") },
            confirmButton = { TextButton(onClick = {
                pendingRemoval = null
                scope.launch {
                    runCatching { EpisodeDownloads.remove(context, download.id); downloads = queryDownloads(context) }
                        .onFailure { message = "No se pudo eliminar la descarga. Intenta de nuevo." }
                }
            }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("Conservar") } })
    }
    // Light polling while something is in flight, so progress moves without a manual refresh.
    LaunchedEffect(Unit) { while (true) {
        podcastTitles = repo.downloadRows().associate { it.download.downloadId to it.podcastTitle.orEmpty() }
        downloads = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { queryDownloads(context) }; loading = false
        delay(if (downloads.any { it.status == DownloadManager.STATUS_RUNNING || it.status == DownloadManager.STATUS_PENDING }) 1_500 else 3_000)
    } }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(Kanso.screenPadding), verticalArrangement = Arrangement.spacedBy(Kanso.itemGap)) {
        item { ScreenHeader("Descargas", "Tus episodios, listos sin conexión.", onBack = onBack) { IconButton(onClick = { scope.launch { downloads = queryDownloads(context) } }) { Icon(Icons.Outlined.Refresh, "Actualizar") } } }
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar título o podcast") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { if (query.isNotBlank()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Borrar búsqueda") } }) }
        item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DownloadFilter.entries) { choice -> FilterChip(selected = filter == choice, onClick = { filter = choice }, label = { Text(choice.label) }) }
        } }
        item { Text("${visible.size} episodios · ${downloads.count { it.available }} listos sin conexión", style = MaterialTheme.typography.bodySmall) }
        item { AutomaticDownloadStatus() }
        val failedVisible = visible.filter { failedDownload(it.status, it.available) && !it.source.isNullOrBlank() }
        if (failedVisible.isNotEmpty() || retrying) item {
            OutlinedButton(enabled = !retrying, onClick = { retryIds = failedVisible.map { it.id } }, modifier = Modifier.fillMaxWidth()) {
                Text(if (retrying) "Solicitando reintentos…" else "Reintentar fallidas visibles (${failedVisible.size})")
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        message?.let { text -> item { Text(text, color = MaterialTheme.colorScheme.secondary) } }
        if (!loading && downloads.isEmpty()) item { EmptyState(Icons.Outlined.DownloadForOffline, "Sin descargas", "Descarga episodios desde un podcast o activa las descargas automáticas en Perfil.") }
        if (downloads.isNotEmpty() && visible.isEmpty()) item { EmptyState(Icons.Outlined.FilterList, "Sin episodios en este filtro", "Elige Todas para ver el resto de tus descargas.") }
        items(visible, key = { it.id }) { d ->
            Row(Modifier.fillMaxWidth().clip(Kanso.card).background(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = d.available, onClickLabel = "Opciones de ${d.title}") { useDownload(d, false) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (d.status == DownloadManager.STATUS_SUCCESSFUL) Icons.Default.OfflinePin else if (d.status == DownloadManager.STATUS_FAILED) Icons.Outlined.ErrorOutline else Icons.Outlined.Downloading, null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(Kanso.itemGap))
                Column(Modifier.weight(1f)) {
                    Text(d.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    podcastTitles[d.id]?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Text(downloadStatusText(d.status, d.reason, d.available, d.downloaded, d.total), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(.55f))
                    Text(downloadSizeLabel(d.downloaded, d.total), style = MaterialTheme.typography.bodySmall)
                    if (d.status == DownloadManager.STATUS_RUNNING && d.total > 0) LinearProgressIndicator(progress = { d.downloaded.toFloat() / d.total }, Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(2.dp)), color = MaterialTheme.colorScheme.secondary)
                }
                if (d.available) IconButton(onClick = { useDownload(d, true) }) { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, "Añadir ${d.title} a la cola") }
                if (failedDownload(d.status, d.available) && d.source != null) IconButton(enabled = !retrying, onClick = { scope.launch {
                    runCatching { EpisodeDownloads.retry(context, d.id, d.source, d.title) }
                        .onSuccess { requested -> message = if (requested) "Descarga solicitada de nuevo" else "La descarga ya está disponible o en proceso" }
                        .onFailure { message = "No se pudo reintentar. Comprueba la conexión y el espacio disponible." }
                    downloads = queryDownloads(context)
                } }) { Icon(Icons.Outlined.Refresh, "Reintentar") }
                val active = d.status in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)
                IconButton(onClick = { pendingRemoval = d }) { Icon(if (active) Icons.Default.Close else Icons.Outlined.Delete, if (active) "Cancelar descarga de ${d.title}" else "Eliminar ${d.title}") }
            }
        }
    }
}

internal suspend fun downloadCount(context: Context) = queryDownloads(context).size

private suspend fun queryDownloads(context: Context): List<LocalDownload> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching {
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    manager.query(DownloadManager.Query()).use { cursor -> buildList {
        val id = cursor.getColumnIndex(DownloadManager.COLUMN_ID); val title = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE); val status = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
        val uri = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI); val source = cursor.getColumnIndex(DownloadManager.COLUMN_URI)
        val bytes = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR); val total = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        val reason = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
        while (cursor.moveToNext()) {
            val localUri = cursor.getString(uri)
            val ready = cursor.getInt(status) == DownloadManager.STATUS_SUCCESSFUL && localUri?.let { value ->
                android.net.Uri.parse(value).takeIf { it.scheme == "file" }?.path?.let { java.io.File(it).let { file -> file.isFile && file.length() > 0 } }
            } == true
            add(LocalDownload(cursor.getLong(id), cursor.getString(title) ?: "Episodio", cursor.getInt(status), localUri, cursor.getString(source), cursor.getLong(bytes), cursor.getLong(total), cursor.getInt(reason), ready))
        }
    } }
}.getOrDefault(emptyList()) }
