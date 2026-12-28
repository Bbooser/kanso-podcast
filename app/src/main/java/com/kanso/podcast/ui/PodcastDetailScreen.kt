@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import com.kanso.podcast.data.detailEpisodes
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import com.kanso.podcast.data.db.*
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

internal class PodcastViewModel(app: android.app.Application) : AndroidViewModel(app) {
    private val repo = KansoRepository.get(app)
    private val feedUrl = MutableStateFlow<String?>(null)
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val episodes = feedUrl.filterNotNull().flatMapLatest { repo.episodes(it) }.stateIn(this, emptyList())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val subscription = feedUrl.filterNotNull().flatMapLatest { repo.podcast(it) }.stateIn(this, null)
    val downloaded = repo.downloadedIds.stateIn(this, emptySet())
    private var podcast: PodcastSearchResult? = null
    fun load(p: PodcastSearchResult) { if (podcast?.feedUrl == p.feedUrl) return; podcast = p; feedUrl.value = p.feedUrl; refresh() }
    fun refresh() {
        val p = podcast ?: return
        if (refreshing) return
        refreshing = true; error = null
        viewModelScope.launch { repo.refresh(p).onFailure { error = if (episodes.value.isEmpty()) it.message ?: "No pudimos leer los episodios" else "Sin conexión: mostrando episodios guardados" }; refreshing = false }
    }
    fun subscribe() = viewModelScope.launch { podcast?.let { repo.subscribe(it) } }
    fun setAutoDownload(count: Int?) = viewModelScope.launch { podcast?.let { repo.setAutoDownloadCount(it.feedUrl, count) } }
    fun toggleFavorite() = viewModelScope.launch { subscription.value?.let { repo.setPodcastFavorite(it.feedUrl, !it.isFavorite) } }
    fun setAutoArchive(value: Boolean?) = viewModelScope.launch { podcast?.let { repo.setPodcastAutoArchive(it.feedUrl, value) } }
    fun setAutoQueue(value: String?) = viewModelScope.launch { podcast?.let { repo.setPodcastAutoQueue(it.feedUrl, value) } }
    fun bulk(ids: Set<String>, archive: Boolean?, markListened: Boolean) = viewModelScope.launch { repo.bulkEpisodes(ids, archive, markListened) }
    fun saveSettings(speed: Float?, intro: Int, outro: Int, sort: String, notify: Boolean) = viewModelScope.launch { podcast?.let { repo.savePodcastSettings(it.feedUrl, speed, intro, outro, sort, notify) } }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun PodcastDetailScreen(podcast: PodcastSearchResult, player: PlayerConnection, onBack: () -> Unit, modifier: Modifier, vm: PodcastViewModel = viewModel(key = podcast.feedUrl)) {
    LaunchedEffect(podcast.feedUrl) { vm.load(podcast) }
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val subscription by vm.subscription.collectAsStateWithLifecycle()
    val downloaded by vm.downloaded.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val viewPrefs = remember { context.getSharedPreferences("episode_views", 0) }
    var settings by remember { mutableStateOf(false) }
    var showArchived by rememberSaveable(podcast.feedUrl) { mutableStateOf(viewPrefs.getBoolean("archived:${podcast.feedUrl}", false)) }
    var onlyDownloads by rememberSaveable(podcast.feedUrl) { mutableStateOf(viewPrefs.getBoolean("downloads:${podcast.feedUrl}", false)) }
    var episodeQuery by rememberSaveable(podcast.feedUrl) { mutableStateOf(viewPrefs.getString("query:${podcast.feedUrl}", "").orEmpty()) }
    LaunchedEffect(showArchived, onlyDownloads, episodeQuery) {
        viewPrefs.edit().putBoolean("archived:${podcast.feedUrl}", showArchived).putBoolean("downloads:${podcast.feedUrl}", onlyDownloads).putString("query:${podcast.feedUrl}", episodeQuery).apply()
    }
    var batchMenu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    androidx.activity.compose.BackHandler(enabled = selection != null || showArchived) { if (selection != null) selection = null else showArchived = false }
    var selected by remember { mutableStateOf<String?>(null) }
    EpisodeSheetHost(selected, episodes.map { EpisodeRow(it, podcast.title, podcast.artworkUrl, podcast.author) }, player, downloaded, onDismiss = { selected = null }, onOpenPodcast = null)
    if (settings) subscription?.let { sub -> PodcastSettingsDialog(sub, context, onDismiss = { settings = false }) { count, speed, intro, outro, sort, notify, autoArchive, autoQueue ->
        vm.setAutoDownload(count); vm.setAutoArchive(autoArchive); vm.setAutoQueue(autoQueue); vm.saveSettings(speed, intro, outro, sort, notify); settings = false
    } }
    val sorted = if (subscription?.episodeSort == "OLDEST") episodes.reversed() else episodes
    val archivedCount = detailEpisodes(episodes, archivedView = true).size
    val visible = detailEpisodes(sorted, showArchived).filter { (!onlyDownloads || it.id in downloaded) && matchesDownload(episodeQuery, it.title, it.description) }
    LaunchedEffect(episodeQuery) { selection = null }
    LaunchedEffect(onlyDownloads) { selection = null }
    LaunchedEffect(showArchived) { selection = null }
    val sel = selection
    val listState = rememberEpisodePosition(podcast.feedUrl, episodes.isNotEmpty())
    val viewKey = listOf(episodeQuery, onlyDownloads.toString(), showArchived.toString())
    var previousView by remember(podcast.feedUrl) { mutableStateOf(viewKey) }
    fun downloadPicked(picked: List<EpisodeEntity>) {
        batchMenu = false; selection = null
        player.scope.launch {
            var ok = 0; var failed = 0
            picked.forEach { e ->
                try { EpisodeDownloads.enqueue(context, e.id, e.audioUrl, e.title, podcast.title); ok++ }
                catch (failure: Exception) { if (failure is kotlinx.coroutines.CancellationException) throw failure; failed++ }
            }
            player.notifyAction("$ok descargas solicitadas · $failed fallidas")
        }
    }
    LaunchedEffect(viewKey) { if (previousView != viewKey) { listState.scrollToItem(0); previousView = viewKey } }
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(Kanso.screenPadding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (sel != null) stickyHeader(key = "selection") {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selection = null }) { Icon(Icons.Default.Close, "Salir de la selección") }
                Text("${sel.size} seleccionados", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                TextButton(onClick = { selection = if (sel.size == visible.size) emptySet() else visible.map { it.id }.toSet() }) { Text(if (sel.size == visible.size && visible.isNotEmpty()) "Ninguno" else "Seleccionar todo") }
                Box {
                    IconButton(onClick = { batchMenu = true }, enabled = sel.isNotEmpty()) { Icon(Icons.Default.MoreVert, "Acciones de episodios seleccionados") }
                    DropdownMenu(batchMenu, { batchMenu = false }) {
                        val picked = visible.filter { it.id in sel }
                        val rows = picked.map { EpisodeRow(it, podcast.title, podcast.artworkUrl, podcast.author) }
                        DropdownMenuItem(text = { Text("Descargar seleccionados") }, onClick = { downloadPicked(picked) })
                        DropdownMenuItem(text = { Text("Reproducir siguientes") }, enabled = player.controller != null, onClick = { batchMenu = false; player.enqueueBatch(rows, true); selection = null })
                        DropdownMenuItem(text = { Text("Agregar al final de la cola") }, enabled = player.controller != null, onClick = { batchMenu = false; player.enqueueBatch(rows, false); selection = null })
                        if (!showArchived) DropdownMenuItem(text = { Text("Marcar como escuchados") }, onClick = { batchMenu = false; vm.bulk(sel, null, markListened = true); selection = null })
                        DropdownMenuItem(text = { Text(if (showArchived) "Desarchivar" else "Archivar") }, onClick = {
                            batchMenu = false; selection = null
                            val archive = !showArchived
                            val repo = KansoRepository.get(context)
                            player.scope.launch {
                                repo.bulkEpisodes(picked.map { it.id }, archive, false)
                                player.notifyAction(if (archive) "${picked.size} episodios archivados" else "${picked.size} episodios restaurados") {
                                    player.scope.launch { picked.forEach { repo.setArchived(it.id, it.archived) } }
                                }
                            }
                        })
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val picked = visible.filter { it.id in sel }
                val rows = picked.map { EpisodeRow(it, podcast.title, podcast.artworkUrl, podcast.author) }
                TextButton(enabled = picked.isNotEmpty(), onClick = { downloadPicked(picked) }) { Text("Descargar") }
                TextButton(enabled = picked.isNotEmpty() && player.controller != null, onClick = { player.enqueueBatch(rows, true); selection = null }) { Text("Siguientes") }
                TextButton(enabled = picked.isNotEmpty() && player.controller != null, onClick = { player.enqueueBatch(rows, false); selection = null }) { Text("A la cola") }
                if (!showArchived) TextButton(enabled = picked.isNotEmpty(), onClick = { vm.bulk(sel, null, markListened = true); selection = null }) { Text("Escuchados") }
            }
            }
        }
        if (showArchived) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showArchived = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a episodios") }
                Column(Modifier.weight(1f)) {
                    Text("Archivados", style = MaterialTheme.typography.headlineSmall)
                    Text(podcast.title, color = MaterialTheme.colorScheme.onSurface.copy(.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!showArchived) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                Artwork(podcast.artworkUrl, podcast.title, 76.dp, RoundedCornerShape(18.dp))
                Spacer(Modifier.width(Kanso.itemGap))
                Column(Modifier.weight(1f)) {
                    Text(podcast.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(podcast.author, color = MaterialTheme.colorScheme.onSurface.copy(.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!showArchived) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (subscription == null) Button(onClick = { vm.subscribe() }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Seguir") }
                else FilledTonalButton(onClick = { settings = true }) { Icon(Icons.Outlined.Tune, null); Spacer(Modifier.width(6.dp)); Text("Ajustes") }
                Spacer(Modifier.weight(1f))
                subscription?.let { sub -> IconButton(onClick = { vm.toggleFavorite() }) {
                    Icon(if (sub.isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder, if (sub.isFavorite) "Quitar de favoritos" else "Marcar como favorito", tint = MaterialTheme.colorScheme.secondary)
                } }
                IconButton(onClick = vm::refresh, enabled = !vm.refreshing) { Icon(Icons.Outlined.Sync, "Actualizar feed") }
            }
        }
        if (!showArchived) item { SectionLabel("Episodios", if (episodes.isEmpty()) null else "${visible.size}") }
        if (sel == null) stickyHeader(key = "select_episodes") {
            Surface(color = MaterialTheme.colorScheme.background) {
                OutlinedButton(onClick = { selected = null; selection = emptySet() }, enabled = visible.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Icon(Icons.Outlined.Checklist, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Seleccionar varios episodios")
                }
            }
        }
        item {
            OutlinedTextField(episodeQuery, { episodeQuery = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Buscar en este podcast") }, placeholder = { Text("Título o descripción") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { if (episodeQuery.isNotEmpty()) IconButton(onClick = { episodeQuery = "" }) { Icon(Icons.Default.Close, "Borrar búsqueda") } })
            FilterChip(selected = onlyDownloads, onClick = { onlyDownloads = !onlyDownloads }, label = { Text("Solo descargados") }, leadingIcon = { Icon(Icons.Outlined.OfflinePin, null) })
            val labels = activeEpisodeFilters(episodeQuery, onlyDownloads, showArchived)
            if (labels.isNotEmpty()) {
                Text("Filtros activos: ${labels.joinToString(" · ")}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                TextButton(onClick = { episodeQuery = ""; onlyDownloads = false; showArchived = false }) { Text("Limpiar filtros") }
            }
        }
        if (visible.isEmpty() && (episodeQuery.isNotBlank() || onlyDownloads)) item { Text("No hay episodios que coincidan con esta búsqueda y filtros. Usa Limpiar filtros para ver el resto.", style = MaterialTheme.typography.bodyMedium) }
        if (vm.refreshing && episodes.isEmpty()) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary) }
        vm.error?.let { item { Text(it, color = if (episodes.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(.55f), style = MaterialTheme.typography.bodySmall) } }
        if (!vm.refreshing && episodes.isEmpty() && vm.error == null) item { Text("Este feed no contiene episodios reproducibles.") }
        if (!showArchived && archivedCount > 0 && sel == null) item {
            TextButton(onClick = { showArchived = true }) { Icon(Icons.Outlined.Inventory2, null); Spacer(Modifier.width(6.dp)); Text("Archivados y escuchados · $archivedCount") }
        }
        if (showArchived && visible.isEmpty() && episodeQuery.isBlank() && !onlyDownloads) item { Text("No hay episodios archivados ni escuchados.", color = MaterialTheme.colorScheme.onSurface.copy(.55f)) }
        episodeRows(visible.map { EpisodeRow(it, podcast.title, podcast.artworkUrl, podcast.author) }, player, downloaded,
            onSelect = { id -> val cur = selection; if (cur != null) selection = if (id in cur) cur - id else cur + id else selected = id }, showArtwork = false,
            onLongSelect = { id -> selected = null; val current = selection; selection = if (current == null) setOf(id) else if (id in current) current - id else current + id }, selection = sel)
    }
}

private val PODCAST_SPEEDS = listOf(0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f)

/** Per-podcast settings: downloads, new-episode notifications, speed, skip intro/outro and episode order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun PodcastSettingsDialog(sub: PodcastEntity, context: Context, onDismiss: () -> Unit, onSave: (Int?, Float?, Int, Int, String, Boolean, Boolean?, String?) -> Unit) {
    val global = remember { context.getSharedPreferences("automation", 0).getInt("download_count", 0) }
    var count by remember { mutableIntStateOf(sub.autoDownloadCount ?: global) }
    var generalDownloads by remember { mutableStateOf(sub.autoDownloadCount == null) }
    var section by rememberSaveable { mutableStateOf("Resumen") }
    var speed by remember { mutableStateOf(sub.playbackSpeed) }
    var intro by remember { mutableIntStateOf(sub.skipIntroSec) }
    var outro by remember { mutableIntStateOf(sub.skipOutroSec) }
    var sort by remember { mutableStateOf(sub.episodeSort) }
    var notify by remember { mutableStateOf(sub.notifyNewEpisodes) }
    var autoArchive by remember { mutableStateOf(sub.autoArchive) }
    var autoQueue by remember { mutableStateOf(sub.autoQueue) }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> notify = granted }
    val muted = MaterialTheme.colorScheme.onSurface.copy(.55f)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ajustes del podcast") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sub.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Resumen", "Escucha", "Descargas", "Organización").forEach { label ->
                        FilterChip(section == label, onClick = { section = label }, label = { Text(label) })
                    }
                }
                if (section == "Resumen") {
                    val globals = context.getSharedPreferences("automation", 0)
                    val edited = sub.copy(autoDownloadCount = if (generalDownloads) null else count, playbackSpeed = speed, skipIntroSec = intro, skipOutroSec = outro, autoArchive = autoArchive, autoQueue = autoQueue, episodeSort = sort)
                    com.kanso.podcast.data.podcastRuleSummary(edited, global, globals.getBoolean("archive_finished", true), globals.getString("auto_queue", null)).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text("General hereda el ajuste común; propio se aplica a este podcast. Los cambios se aplican al guardar. Los favoritos no se archivan automáticamente; Conservar descarga protege el archivo, no impide archivar el episodio.", style = MaterialTheme.typography.bodySmall, color = muted)
                }
                if (section == "Descargas") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Avisar de episodios nuevos", fontWeight = FontWeight.Medium); Text("Notificación al actualizar el feed", style = MaterialTheme.typography.bodySmall, color = muted) }
                    Switch(notify, { on ->
                        if (on && android.os.Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else notify = on
                    })
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(generalDownloads, onClick = { generalDownloads = true }, label = { Text("General · $global") })
                    FilterChip(!generalDownloads, onClick = { generalDownloads = false }, label = { Text("Personalizado") })
                }
                val shownCount = if (generalDownloads) global else count
                Text(if (shownCount == 0) "Descargas automáticas desactivadas" else "Descargar $shownCount episodios nuevos", fontWeight = FontWeight.Medium)
                Slider(count.toFloat(), { count = it.toInt() }, enabled = !generalDownloads, valueRange = 0f..10f, steps = 9)
                Text("Los límites de espacio, el máximo acumulado y la regla de Wi-Fi se configuran en Perfil → Ajustes.", style = MaterialTheme.typography.bodySmall, color = muted)
                HorizontalDivider()
                }
                if (section == "Escucha") {
                Text("Velocidad", fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(speed == null, onClick = { speed = null }, label = { Text("General") })
                    PODCAST_SPEEDS.forEach { v -> FilterChip(speed == v, onClick = { speed = v }, label = { Text("${"%.1f".format(java.util.Locale.US, v).removeSuffix(".0")}×") }) }
                }
                HorizontalDivider()
                Text(if (intro == 0) "Saltar intro: no" else "Saltar los primeros $intro s", fontWeight = FontWeight.Medium)
                Slider(intro.toFloat(), { intro = (it / 5).toInt() * 5 }, valueRange = 0f..120f, steps = 23)
                Text(if (outro == 0) "Saltar cierre: no" else "Saltar los últimos $outro s", fontWeight = FontWeight.Medium)
                Slider(outro.toFloat(), { outro = (it / 5).toInt() * 5 }, valueRange = 0f..120f, steps = 23)
                HorizontalDivider()
                }
                if (section == "Organización") {
                Text("Archivar al terminar", fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(autoArchive == null, onClick = { autoArchive = null }, label = { Text("General") })
                    FilterChip(autoArchive == true, onClick = { autoArchive = true }, label = { Text("Sí") })
                    FilterChip(autoArchive == false, onClick = { autoArchive = false }, label = { Text("No") })
                }
                HorizontalDivider()
                Text("Nuevos episodios a la cola", fontWeight = FontWeight.Medium)
                Text("Elige si se añaden después del actual o al final. General usa la regla de Ajustes; no interrumpe el episodio que escuchas.", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(autoQueue == null, onClick = { autoQueue = null }, label = { Text("General") })
                    com.kanso.podcast.data.AutoQueueMode.entries.forEach { m -> FilterChip(autoQueue == m.key, onClick = { autoQueue = m.key }, label = { Text(m.label) }) }
                }
                HorizontalDivider()
                Text("Orden de episodios", fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(sort != "OLDEST", onClick = { sort = "NEWEST" }, label = { Text("Más nuevos primero") })
                    FilterChip(sort == "OLDEST", onClick = { sort = "OLDEST" }, label = { Text("Más viejos primero") })
                }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(if (generalDownloads) null else count, speed, intro, outro, sort, notify, autoArchive, autoQueue) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
