package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class AutomationEvent(val time: Long, val kind: String, val title: String, val detail: String, val downloadId: Long? = null)

/** A bounded local journal. Requests become completed/failed only after checking Android. */
internal object AutomationHistory {
    private val lock = Any()
    private fun read(context: Context): List<AutomationEvent> = runCatching {
        val array = JSONArray(context.getSharedPreferences("automation_history", 0).getString("events", "[]"))
        (0 until array.length()).map { array.getJSONObject(it).let { o ->
            AutomationEvent(o.getLong("time"), o.getString("kind"), o.getString("title"), o.getString("detail"), if (o.has("download")) o.getLong("download") else null)
        } }
    }.getOrDefault(emptyList())
    private fun write(context: Context, events: List<AutomationEvent>) {
        val array = JSONArray()
        events.sortedByDescending { it.time }.take(200).forEach { event ->
            array.put(JSONObject().put("time", event.time).put("kind", event.kind).put("title", event.title).put("detail", event.detail).apply { event.downloadId?.let { put("download", it) } })
        }
        context.getSharedPreferences("automation_history", 0).edit().putString("events", array.toString()).apply()
    }
    fun record(context: Context, kind: String, title: String, detail: String, downloadId: Long? = null) = synchronized(lock) {
        val events = read(context)
        if (downloadId != null && events.any { it.downloadId == downloadId }) return@synchronized
        write(context, listOf(AutomationEvent(System.currentTimeMillis(), kind, title, detail, downloadId)) + events)
    }
    suspend fun recent(context: Context): List<AutomationEvent> = withContext(Dispatchers.IO) { synchronized(lock) {
        val events = read(context)
        val pending = events.filter { it.kind == "download_requested" }.mapNotNull { it.downloadId }.distinct()
        if (pending.isEmpty()) return@synchronized events
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val states = runCatching {
            manager.query(DownloadManager.Query().setFilterById(*pending.toLongArray())).use { c ->
                buildMap<Long, Triple<Int, Int, Long>> {
                    while (c.moveToNext()) {
                        val reason = runCatching { c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)) }.getOrDefault(0)
                        val modified = runCatching { c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)) }.getOrDefault(0L)
                        put(c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)), Triple(c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)), reason, modified))
                    }
                }
            }
        }.getOrElse { return@synchronized events }
        val updated = events.map { event ->
            if (event.kind != "download_requested") event else when (val state = states[event.downloadId]) {
                null -> event.copy(kind = "download_untracked", detail = "La solicitud ya no figura en Android; su resultado no se puede confirmar.")
                else -> when (state.first) {
                    DownloadManager.STATUS_SUCCESSFUL -> event.copy(time = state.third.takeIf { it > 0 } ?: event.time, kind = "download_done", detail = "Android confirmó la descarga completada. ${event.detail}")
                    DownloadManager.STATUS_FAILED -> event.copy(time = state.third.takeIf { it > 0 } ?: event.time, kind = "download_failed", detail = downloadStatusText(state.first, state.second, false))
                    else -> event
                }
            }
        }
        if (updated != events) write(context, updated)
        updated.sortedByDescending { it.time }
    } }
    suspend fun clear(context: Context) = withContext(Dispatchers.IO) { synchronized(lock) { write(context, emptyList()) } }
}
