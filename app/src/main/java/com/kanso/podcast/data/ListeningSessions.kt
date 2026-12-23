package com.kanso.podcast.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal fun shouldReplaceQueue(mode: String?, current: String?, requested: String): Boolean = mode == "REPLACE" && current != requested

internal data class ListeningSession(val name: String, val ids: List<String>)

internal class ListeningSessions(context: Context) {
    private val prefs = context.getSharedPreferences("listening_sessions", 0)
    fun all(): List<ListeningSession> {
        val array = JSONArray(prefs.getString("sessions", "[]"))
        return (0 until array.length()).map { index ->
            val value = array.getJSONObject(index)
            val ids = value.getJSONArray("ids")
            ListeningSession(value.getString("name"), (0 until ids.length()).map(ids::getString))
        }
    }
    fun save(name: String, ids: List<String>) {
        val clean = name.trim()
        require(clean.isNotEmpty() && clean.length <= 60) { "Usa un nombre de 1 a 60 caracteres" }
        val sessions = all()
        require(sessions.size < 20) { "Puedes guardar hasta 20 sesiones" }
        require(sessions.none { it.name.equals(clean, true) }) { "Ya hay una sesión con ese nombre" }
        val unique = ids.filter { it.isNotBlank() }.distinct()
        require(unique.isNotEmpty() && unique.size <= 500) { "Guarda entre 1 y 500 episodios" }
        write(sessions + ListeningSession(clean, unique))
    }
    fun delete(name: String) = write(all().filterNot { it.name == name })
    private fun write(sessions: List<ListeningSession>) {
        val values = JSONArray()
        sessions.forEach { values.put(JSONObject().put("name", it.name).put("ids", JSONArray(it.ids))) }
        check(prefs.edit().putString("sessions", values.toString()).commit()) { "No se pudieron guardar las sesiones" }
    }
}
