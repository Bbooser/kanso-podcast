@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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

private data class LocalDownload(val id: Long, val title: String, val status: Int, val uri: String?, val source: String?, val downloaded: Long, val total: Long, val reason: Int, val available: Boolean, val diskBytes: Long) {
    val active get() = status in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)
}

private enum class DownloadFilter(val label: String) { All("Todas"), Ready("Listas"), Retained("Conservadas"), Active("En proceso"), Failed("Fallidas") }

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
    var retained by remember { mutableStateOf(emptySet<String>()) }
    var episodeIds by remember { mutableStateOf(emptyMap<Long, String>()) }
    var selection by remember { mutableStateOf<Set<Long>?>(null) }
    androidx.activity.compose.BackHandler(enabled = selection != null) { selection = null }
    LaunchedEffect(query, filter) { selection = null }
    LaunchedEffect(downloads.map { it.id }) { selection = selection?.intersect(downloads.map { it.id }.toSet()) }
    fun toggleSelected(id: Long) { selection = selection.orEmpty().let { if (id in it) it - id else it + id } }
    val visible = downloads.filter { d -> when (filter) {
        DownloadFilter.All -> true
        DownloadFilter.Ready -> d.available
        DownloadFilter.Retained -> episodeIds[d.id] in retained
        DownloadFilter.Failed -> failedDownload(d.status, d.available)
        DownloadFilter.Active -> d.status in listOf(DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED)
    } && matchesDownload(query, d.title, podcastTitles[d.id].orEmpty()) }
    var retrying by remember { mutableStateOf(false) }
    var cancelIds by remember { mutableStateOf<List<Long>?>(null) }
    cancelIds?.let { ids -> AlertDialog(onDismissRequest = { cancelIds = null }, title = { Text("¿Cancelar ${ids.size} descargas en proceso?") },
        text = { Text("Se cancelarán las solicitudes que sigan en proceso y se eliminarán sus archivos parciales. Las que ya hayan terminado se omitirán.") },
        confirmButton = { TextButton(onClick = {
            cancelIds = null; retrying = true; selection = null
            player.scope.launch {
                try {
                    val result = EpisodeDownloads.cancelActive(context, ids)
                    message = "${result.cancelled} canceladas · ${result.skipped} ya no estaban en proceso · ${result.failed} no se pudieron cancelar"
                    downloads = queryDownloads(context)
                } finally { retrying = false }
            }
        }) { Text("Cancelar descargas") } }, dismissButton = { TextButton(onClick = { cancelIds = null }) { Text("Conservar") } }) }
    var retryIds by remember { mutableStateOf<List<Long>?>(null) }
    retryIds?.let { ids -> AlertDialog(onDismissRequest = { retryIds = null }, title = { Text("¿Reintentar ${ids.size} descargas?") },
        text = { Text("Solo se reintentarán las fallidas incluidas en esta solicitud. Se descargarán desde el inicio y respetarán tu ajuste de Wi-Fi.") },
        confirmButton = { TextButton(onClick = {
            retryIds = null; retrying = true; selection = null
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
            text = { Text("${download.title}\n\nSe eliminará el archivo del dispositivo. Podrás descargarlo de nuevo desde el podcast." + if (episodeIds[download.id] in retained) "\n\nEsta descarga está conservada. La eliminación manual también la borra." else "") },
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
        val rows = repo.downloadRows()
        podcastTitles = rows.associate { it.download.downloadId to it.podcastTitle.orEmpty() }
        episodeIds = rows.associate { it.download.downloadId to it.download.episodeId }
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.kanso.podcast.data.DownloadRetention.ids(context) } }.onSuccess { retained = it }
        downloads = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { queryDownloads(context) }; loading = false
        delay(if (downloads.any { it.status == DownloadManager.STATUS_RUNNING || it.status == DownloadManager.STATUS_PENDING }) 1_500 else 3_000)
    } }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(Kanso.screenPadding), verticalArrangement = Arrangement.spacedBy(Kanso.itemGap)) {
        val picked = visible.filter { it.id in selection.orEmpty() }
        if (selection != null) stickyHeader(key = "download_selection") {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selection = null }) { Icon(Icons.Default.Close, "Salir de selección de descargas") }
                    Text("${picked.size} seleccionadas", Modifier.weight(1f))
                    TextButton(onClick = { selection = if (picked.size == visible.size) emptySet() else visible.map { it.id }.toSet() }) { Text(if (picked.size == visible.size) "Ninguna" else "Todas") }
                }
                Text("${com.kanso.podcast.data.KansoStorage.format(picked.sumOf { it.diskBytes })} en archivos locales · incluye parciales", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val failedIds = picked.filter { failedDownload(it.status, it.available) && !it.source.isNullOrBlank() }.map { it.id }
                    val activeIds = picked.filter { it.active }.map { it.id }
                    TextButton(enabled = !retrying && failedIds.isNotEmpty(), onClick = { retryIds = failedIds }) { Text("Reintentar (${failedIds.size})") }
                    TextButton(enabled = !retrying && activeIds.isNotEmpty(), onClick = { cancelIds = activeIds }) { Text("Cancelar en proceso (${activeIds.size})") }
                }
            }
        }
        item { ScreenHeader("Descargas", "Tus episodios, listos sin conexión.", onBack = onBack) { IconButton(onClick = { scope.launch { downloads = queryDownloads(context) } }) { Icon(Icons.Outlined.Refresh, "Actualizar") } } }
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar título o podcast") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { if (query.isNotBlank()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Borrar búsqueda") } }) }
        item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DownloadFilter.entries) { choice -> FilterChip(selected = filter == choice, onClick = { filter = choice }, label = { Text(choice.label) }) }
        } }
        item { Text("${visible.size} episodios · ${downloads.count { it.available }} listos sin conexión", style = MaterialTheme.typography.bodySmall) }
        item { AutomaticDownloadStatus() }
        if (selection == null && visible.isNotEmpty()) item { OutlinedButton(enabled = !retrying, onClick = { selection = emptySet() }, modifier = Modifier.fillMaxWidth()) { Text("Seleccionar descargas") } }
        val failedVisible = visible.filter { failedDownload(it.status, it.available) && !it.source.isNullOrBlank() }
        if (selection == null && (failedVisible.isNotEmpty() || retrying)) item {
            OutlinedButton(enabled = !retrying, onClick = { retryIds = failedVisible.map { it.id } }, modifier = Modifier.fillMaxWidth()) {
                Text(if (retrying) "Procesando descargas…" else "Reintentar fallidas visibles (${failedVisible.size})")
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        message?.let { text -> item { Text(text, color = MaterialTheme.colorScheme.secondary) } }
        if (!loading && downloads.isEmpty()) item { EmptyState(Icons.Outlined.DownloadForOffline, "Sin descargas", "Descarga episodios desde un podcast o activa las descargas automáticas en Perfil.") }
        if (downloads.isNotEmpty() && visible.isEmpty()) item { EmptyState(Icons.Outlined.FilterList, "Sin episodios en este filtro", "Elige Todas para ver el resto de tus descargas.") }
        items(visible, key = { it.id }) { d ->
            Row(Modifier.fillMaxWidth().clip(Kanso.card).background(MaterialTheme.colorScheme.surfaceVariant).clickable(enabled = selection != null || d.available, onClickLabel = if (selection != null) "Seleccionar ${d.title}" else "Opciones de ${d.title}") { if (selection != null) toggleSelected(d.id) else useDownload(d, false) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selection != null) Checkbox(d.id in selection.orEmpty(), onCheckedChange = { toggleSelected(d.id) })
                Icon(if (d.status == DownloadManager.STATUS_SUCCESSFUL) Icons.Default.OfflinePin else if (d.status == DownloadManager.STATUS_FAILED) Icons.Outlined.ErrorOutline else Icons.Outlined.Downloading, null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(Kanso.itemGap))
                Column(Modifier.weight(1f)) {
                    Text(d.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    podcastTitles[d.id]?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (episodeIds[d.id] in retained) Text("Conservada · sin borrado automático", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    Text(downloadStatusText(d.status, d.reason, d.available, d.downloaded, d.total), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(.55f))
                    Text(downloadSizeLabel(d.downloaded, d.total), style = MaterialTheme.typography.bodySmall)
                    if (d.status == DownloadManager.STATUS_RUNNING && d.total > 0) LinearProgressIndicator(progress = { d.downloaded.toFloat() / d.total }, Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(2.dp)), color = MaterialTheme.colorScheme.secondary)
                }
                if (selection == null) {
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
            val diskBytes = localUri?.let { value -> android.net.Uri.parse(value).takeIf { it.scheme == "file" }?.path?.let { java.io.File(it).takeIf { file -> file.isFile }?.length() } } ?: 0L
            val ready = cursor.getInt(status) == DownloadManager.STATUS_SUCCESSFUL && diskBytes > 0
            add(LocalDownload(cursor.getLong(id), cursor.getString(title) ?: "Episodio", cursor.getInt(status), localUri, cursor.getString(source), cursor.getLong(bytes), cursor.getLong(total), cursor.getInt(reason), ready, diskBytes))
        }
    } }
}.getOrDefault(emptyList()) }
