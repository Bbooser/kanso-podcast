package com.kanso.podcast.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState

@Composable internal fun rememberLibraryPosition(key: String, ready: Boolean): androidx.compose.foundation.lazy.grid.LazyGridState {
    val prefs = LocalContext.current.getSharedPreferences("list_positions", 0)
    val state = rememberLazyGridState()
    var restored by remember(key) { mutableStateOf(false) }
    LaunchedEffect(ready, key) {
        if (ready && !restored) { state.scrollToItem(prefs.getInt("grid:$key", 0).coerceAtLeast(0), prefs.getInt("grid_offset:$key", 0).coerceAtLeast(0)); restored = true }
    }
    DisposableEffect(key) { onDispose {
        if (restored) prefs.edit().putInt("grid:$key", state.firstVisibleItemIndex).putInt("grid_offset:$key", state.firstVisibleItemScrollOffset).apply()
    } }
    return state
}

@Composable internal fun rememberEpisodePosition(key: String, ready: Boolean): androidx.compose.foundation.lazy.LazyListState {
    val prefs = LocalContext.current.getSharedPreferences("list_positions", 0)
    val state = rememberLazyListState()
    var restored by remember(key) { mutableStateOf(false) }
    LaunchedEffect(ready, key) {
        if (ready && !restored) { state.scrollToItem(prefs.getInt("episodes:$key", 0).coerceAtLeast(0), prefs.getInt("episodes_offset:$key", 0).coerceAtLeast(0)); restored = true }
    }
    DisposableEffect(key) { onDispose {
        if (restored) prefs.edit().putInt("episodes:$key", state.firstVisibleItemIndex).putInt("episodes_offset:$key", state.firstVisibleItemScrollOffset).apply()
    } }
    return state
}
