package com.kanso.podcast.data

import androidx.sqlite.db.SimpleSQLiteQuery
import com.kanso.podcast.data.db.EpisodeRow
import java.text.Normalizer

internal enum class SearchDuration(val label: String) {
    ANY("Cualquier duración"), SHORT("Hasta 20 min"), MEDIUM("Más de 20 y hasta 60 min"), LONG("Más de 60 min");
    fun accepts(value: String): Boolean {
        if (this == ANY) return true
        val ms = LibrarySearch.durationMs(value)
        return ms > 0 && when (this) { SHORT -> ms <= 1_200_000; MEDIUM -> ms > 1_200_000 && ms <= 3_600_000; LONG -> ms > 3_600_000; ANY -> true }
    }
}
internal data class LibrarySearchFilters(val downloadedOnly: Boolean = false, val pendingOnly: Boolean = false, val duration: SearchDuration = SearchDuration.ANY) {
    val active get() = downloadedOnly || pendingOnly || duration != SearchDuration.ANY
}
internal data class LibrarySearchResult(val rows: List<EpisodeRow>, val hasMore: Boolean)

object LibrarySearch {
    private fun tokens(text: String): List<String> = Normalizer.normalize(text.lowercase(java.util.Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.take(8)
    /** Turns free text into an FTS4 prefix query ("cafe tec" -> "cafe* tec*"); null when there is nothing to search. */
    fun ftsQuery(text: String): String? {
        val tokens = text.lowercase(java.util.Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.take(8)
        return tokens.takeIf { it.isNotEmpty() }?.joinToString(" ") { "$it*" }
    }

    /** Per-word matching may span episode title, notes and podcast name. Values remain bound. */
    internal fun query(text: String, pendingOnly: Boolean, offset: Int, pageSize: Int = 100): SimpleSQLiteQuery {
        var podcastTitle = "lower(p.title)"
        "áéíóúüñÁÉÍÓÚÜÑ".zip("aeiouunaeiouun").forEach { (accent, plain) -> podcastTitle = "replace($podcastTitle, '$accent', '$plain')" }
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any>()
        tokens(text).forEach { word ->
            conditions += "(e.rowid IN (SELECT rowid FROM episodes_fts WHERE episodes_fts MATCH ?) OR $podcastTitle LIKE ?)"
            args += "$word*"; args += "%$word%"
        }
        if (pendingOnly) conditions += "e.listened = 0 AND e.archived = 0"
        val where = conditions.joinToString(" AND ").ifBlank { "1" }
        args += pageSize; args += offset
        return SimpleSQLiteQuery("SELECT e.*, p.title AS podcastTitle, p.artworkUrl AS podcastArtwork, p.author AS podcastAuthor FROM episodes e JOIN podcasts p ON p.feedUrl = e.podcastFeedUrl WHERE $where ORDER BY e.publishedAt DESC, e.sortIndex ASC, e.id ASC LIMIT ? OFFSET ?", args.toTypedArray())
    }

    internal fun durationMs(value: String): Long = runCatching {
        val parts = value.trim().split(':').map { it.toLongOrNull() ?: return@runCatching 0L }
        if (parts.size !in 1..3 || parts.any { it < 0 } || (parts.size > 1 && parts.last() >= 60) || (parts.size == 3 && parts[1] >= 60)) return@runCatching 0L
        Math.multiplyExact(parts.fold(0L) { acc, part -> Math.addExact(Math.multiplyExact(acc, 60L), part) }, 1_000L)
    }.getOrDefault(0L)
}

/** A timestamp found in show notes: [start] until [end] (exclusive) in the text, pointing at [ms]. */
data class NoteTimestamp(val start: Int, val end: Int, val ms: Long)

object ShowNoteTimestamps {
    private val pattern = Regex("(?<![\\d:.])(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?![\\d:])(?!\\s*(?:[aApP]\\.?\\s?[mM]|hrs?\\b|h\\b))")

    /** Finds 12:30 and 1:02:03 style times; ignores clock times like "10:30 pm" and anything past [maxMs] when known. */
    fun find(text: String, maxMs: Long? = null): List<NoteTimestamp> = pattern.findAll(text).mapNotNull { m ->
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLong(); val sec = m.groupValues[3].toLong()
        if (sec >= 60 || (m.groupValues[1].isNotEmpty() && min >= 60)) return@mapNotNull null
        val ms = ((h * 60 + min) * 60 + sec) * 1000
        if (maxMs != null && maxMs > 0 && ms > maxMs) null else NoteTimestamp(m.range.first, m.range.last + 1, ms)
    }.toList()
}
