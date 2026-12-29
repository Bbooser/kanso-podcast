package com.kanso.podcast.ui

import android.os.Bundle
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.saveable.listSaver
import com.kanso.podcast.model.PodcastSearchResult

/** Only small navigation arguments are saved; episode lists stay in Room. */
internal sealed interface Overlay {
    data class Podcast(val podcast: PodcastSearchResult) : Overlay
    data class Folder(val name: String) : Overlay
    data class Playlist(val id: Long) : Overlay
    data class Page(val page: ProfilePage) : Overlay
    data object Search : Overlay
}

internal fun Overlay.toSavedState(): Bundle = Bundle().apply {
    when (val screen = this@toSavedState) {
        is Overlay.Podcast -> {
            putString("type", "podcast")
            with(screen.podcast) {
                putString("id", id); putString("title", title); putString("author", author)
                putString("feed", feedUrl); putString("artwork", artworkUrl); putString("genre", genre)
            }
        }
        is Overlay.Folder -> { putString("type", "folder"); putString("name", screen.name) }
        is Overlay.Playlist -> { putString("type", "playlist"); putLong("id", screen.id) }
        is Overlay.Page -> { putString("type", "page"); putString("name", screen.page.name) }
        Overlay.Search -> putString("type", "search")
    }
}

internal fun restoredOverlay(saved: Bundle): Overlay? = when (saved.getString("type")) {
    "podcast" -> saved.getString("feed")?.let { feed ->
        Overlay.Podcast(PodcastSearchResult(saved.getString("id").orEmpty(), saved.getString("title").orEmpty(),
            saved.getString("author").orEmpty(), feed, saved.getString("artwork"), saved.getString("genre") ?: "Podcast"))
    }
    "folder" -> saved.getString("name")?.let(Overlay::Folder)
    "playlist" -> if (saved.containsKey("id")) Overlay.Playlist(saved.getLong("id")) else null
    "page" -> ProfilePage.entries.firstOrNull { it.name == saved.getString("name") }?.let(Overlay::Page)
    "search" -> Overlay.Search
    else -> null
}

internal val OverlayStackSaver = listSaver<SnapshotStateList<Overlay>, Bundle>(
    save = { screens -> screens.map { it.toSavedState() } },
    restore = { saved -> saved.mapNotNull(::restoredOverlay).toMutableStateList() }
)
