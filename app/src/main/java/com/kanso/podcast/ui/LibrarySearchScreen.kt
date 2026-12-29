@file:androidx.media3.common.util.UnstableApi
package com.kanso.podcast.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kanso.podcast.data.*
import com.kanso.podcast.model.PodcastSearchResult
import com.kanso.podcast.data.db.EpisodeRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Search is local; selection and filters stay composed underneath Now Playing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun LibrarySearchScreen(player: PlayerConnection, onBack: () -> Unit, onOpenPodcast: (PodcastSearchResult) -> Unit, onDiscover: () -> Unit, modifier: Modifier, vm: ProfileViewModel = viewModel()) {
    val context = LocalContext.current
    val repo = remember { KansoRepository.get(context.applicationContext) }
    var query by rememberSaveable { mutableStateOf("") }
    var downloadedOnly by rememberSaveable { mutableStateOf(false) }
    var pendingOnly by rememberSaveable { mutableStateOf(false) }
    var duration by rememberSaveable { mutableStateOf(SearchDuration.ANY) }
    var durationMenu by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<EpisodeRow>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    val filters = LibrarySearchFilters(downloadedOnly, pendingOnly, duration)
    val downloaded by vm.downloaded.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun beginSelection(id: String? = null) {
        selected = null; selection = id?.let { value -> selection.orEmpty().let { if (value in it) it - value else it + value } } ?: emptySet()
        keyboard?.hide(); focusManager.clearFocus()
    }
    androidx.activity.compose.BackHandler(enabled = selection != null) { selection = null }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(query, filters, if (downloadedOnly) downloaded else emptySet(), revision) {
        selection = null; selected = null; rows = emptyList(); searched = false; hasMore = false; error = null
        if (query.isBlank() && !filters.active) { searching = false; return@LaunchedEffect }
        searching = true
        try {
            delay(300)
            val result = repo.searchLibraryFiltered(query, filters, downloaded)
            rows = result.rows; hasMore = result.hasMore; searched = true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = "No se pudo buscar en la biblioteca. Intenta de nuevo." }
        finally { searching = false }
    }
    EpisodeSheetHost(selected, rows, player, downloaded, onDismiss = { selected = null }, onOpenPodcast = onOpenPodcast)
    Column(modifier.fillMaxSize().padding(horizontal = Kanso.screenPadding)) {
        ScreenHeader("Buscar en tu biblioteca", onBack = onBack)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
            placeholder = { Text("Título, descripción o nombre del podcast") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Borrar búsqueda") } })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(downloadedOnly, onClick = { downloadedOnly = !downloadedOnly }, label = { Text("Descargados") })
            FilterChip(pendingOnly, onClick = { pendingOnly = !pendingOnly }, label = { Text("Pendientes") })
            Box {
                FilterChip(duration != SearchDuration.ANY, onClick = { durationMenu = true }, label = { Text(duration.label) })
                DropdownMenu(durationMenu, { durationMenu = false }) {
                    SearchDuration.entries.forEach { value -> DropdownMenuItem(text = { Text(value.label) }, onClick = { duration = value; durationMenu = false }) }
                }
            }
            if (filters.active) TextButton(onClick = { downloadedOnly = false; pendingOnly = false; duration = SearchDuration.ANY }) { Text("Limpiar filtros") }
        }
        Text("Pendientes excluye escuchados y archivados. Un filtro de duración excluye episodios sin duración conocida.", style = MaterialTheme.typography.bodySmall)
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton(onClick = { revision++ }) { Text("Reintentar") } }
        if (searched) Text(if (hasMore) "200+ episodios · afina la búsqueda o los filtros" else "${rows.size} episodios", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelMedium)
        val chosen = selection
        if (chosen == null && rows.isNotEmpty()) OutlinedButton(onClick = { beginSelection() }, Modifier.fillMaxWidth()) { Text("Seleccionar resultados") }
        if (chosen != null) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                IconButton(onClick = { selection = null }) { Icon(Icons.Outlined.Close, "Salir de selección de resultados") }
                Text("${chosen.size} seleccionados", Modifier.weight(1f))
                TextButton(onClick = { selection = if (chosen.size == rows.size) emptySet() else rows.map { it.episode.id }.toSet() }) { Text(if (chosen.size == rows.size) "Ninguno" else "Todos") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = chosen.isNotEmpty() && player.controller != null, onClick = { player.enqueueBatch(rows.filter { it.episode.id in chosen }, next = true); selection = null }) { Text("Reproducir siguientes") }
                TextButton(enabled = chosen.isNotEmpty() && player.controller != null, onClick = { player.enqueueBatch(rows.filter { it.episode.id in chosen }, next = false); selection = null }) { Text("Al final de la cola") }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (searched && rows.isEmpty()) item { EmptyState(Icons.Outlined.Search, "Sin coincidencias", "Prueba otras palabras o limpia los filtros.", "Ir a Descubrir", onDiscover) }
            if (!searched && !searching && error == null) item { TextButton(onClick = onDiscover) { Icon(Icons.Outlined.Explore, null); Spacer(Modifier.width(6.dp)); Text("Buscar podcasts nuevos en Descubrir") } }
            episodeRows(rows, player, downloaded, onSelect = { id -> selection?.let { selection = if (id in it) it - id else it + id } ?: run { selected = id } },
                onLongSelect = { id -> beginSelection(id) }, selection = chosen)
        }
    }
}
