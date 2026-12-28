package com.kanso.podcast.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Shared by the keep switch and automatic deletion, so protection cannot race cleanup. */
internal object DownloadRetention {
    val lock = Mutex()
    fun ids(context: Context): Set<String> {
        val array = JSONArray(context.getSharedPreferences("download_retention", 0).getString("ids", "[]"))
        return (0 until array.length()).map { array.getString(it) }.toSet()
    }
    suspend fun set(context: Context, id: String, keep: Boolean) = withContext(Dispatchers.IO) { lock.withLock {
        val updated = ids(context).toMutableSet().apply { if (keep) add(id) else remove(id) }
        check(context.getSharedPreferences("download_retention", 0).edit().putString("ids", JSONArray(updated.toList()).toString()).commit()) { "No se pudo guardar la protección" }
    } }
}
