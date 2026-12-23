package com.kanso.podcast.ui

internal fun activeEpisodeFilters(query: String, downloaded: Boolean, archived: Boolean): List<String> = buildList {
    if (query.isNotBlank()) add("Búsqueda")
    if (downloaded) add("Descargados")
    if (archived) add("Archivados y escuchados")
}
