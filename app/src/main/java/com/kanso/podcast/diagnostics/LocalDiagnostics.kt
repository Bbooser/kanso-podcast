package com.kanso.podcast.diagnostics

import android.content.Context
import android.util.AtomicFile
import com.kanso.podcast.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.util.Collections
import java.util.IdentityHashMap

internal enum class DiagnosticKind(val label: String) {
    CRASH("Cierre inesperado"), AUDIO("Error de audio"), COMMAND("Orden de reproducción"), RESTORE("Restauración de sesión"), DOWNLOAD("Error de descarga")
}

internal data class DiagnosticEvent(val time: Long, val kind: DiagnosticKind, val version: String, val code: Int?, val trace: String)

/** Exception types and code locations only: messages can contain feed URLs/tokens or titles. */
internal fun technicalTrace(error: Throwable): String = buildString {
    val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    var cause: Throwable? = error
    repeat(3) {
        val current = cause ?: return@repeat
        if (!visited.add(current)) return@repeat
        appendLine(current.javaClass.name)
        current.stackTrace.take(20).forEach { frame ->
            fun token(value: String) = value.replace(Regex("[^A-Za-z0-9_.$<>-]"), "?").take(160)
            appendLine("  ${token(frame.className)}.${token(frame.methodName)}:${frame.lineNumber}")
        }
        cause = current.cause
    }
}.take(4_000)

/** Bounded private storage; AtomicFile preserves the last complete write after a process crash. */
internal class DiagnosticStore(file: File) {
    private val atomic = AtomicFile(file)
    @Synchronized fun events(): List<DiagnosticEvent> = runCatching {
        val text = atomic.openRead().use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4_096)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                check(out.size() + n <= 65_536)
                out.write(buffer, 0, n)
            }
            out.toString(Charsets.UTF_8.name())
        }
        val root = JSONObject(text)
        check(root.optInt("schema") == 1)
        val rows = root.getJSONArray("events")
        (maxOf(0, rows.length() - 10) until rows.length()).mapNotNull { i ->
            val row = rows.getJSONObject(i)
            val kind = DiagnosticKind.entries.firstOrNull { it.name == row.optString("kind") } ?: return@mapNotNull null
            DiagnosticEvent(row.getLong("time"), kind, row.getString("version").take(64),
                if (row.isNull("code")) null else row.getInt("code"), row.getString("trace").take(4_000))
        }
    }.getOrDefault(emptyList())

    @Synchronized fun record(kind: DiagnosticKind, error: Throwable, code: Int? = null, now: Long = System.currentTimeMillis()) {
        val rows = (events() + DiagnosticEvent(now, kind, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", code, technicalTrace(error))).takeLast(10)
        val json = JSONObject().put("schema", 1).put("events", JSONArray().apply {
            rows.forEach { e -> put(JSONObject().put("time", e.time).put("kind", e.kind.name).put("version", e.version)
                .put("code", e.code ?: JSONObject.NULL).put("trace", e.trace)) }
        }).toString().toByteArray(Charsets.UTF_8)
        val stream = atomic.startWrite()
        try { stream.write(json); atomic.finishWrite(stream) }
        catch (failure: Throwable) { atomic.failWrite(stream); throw failure }
    }

    @Synchronized fun clear() = atomic.delete()
}

/** Recording must never swallow the original crash or prevent Android's normal handler. */
internal class DiagnosticCrashHandler(private val record: (Throwable) -> Unit, private val previous: Thread.UncaughtExceptionHandler) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, error: Throwable) {
        try { record(error) } catch (_: Throwable) { /* Preserve the original failure. */ }
        finally { previous.uncaughtException(thread, error) }
    }
}

internal object LocalDiagnostics {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var instance: DiagnosticStore? = null
    @Synchronized fun store(context: Context): DiagnosticStore = instance ?: DiagnosticStore(File(context.applicationContext.noBackupFilesDir, "technical-events.json")).also { instance = it }
    fun record(context: Context, kind: DiagnosticKind, error: Throwable, code: Int? = null) {
        scope.launch { runCatching { store(context).record(kind, error, code) } }
    }
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is DiagnosticCrashHandler) return
        val local = store(context)
        val fallback = previous ?: Thread.UncaughtExceptionHandler { _, _ ->
            android.os.Process.killProcess(android.os.Process.myPid())
            kotlin.system.exitProcess(10)
        }
        Thread.setDefaultUncaughtExceptionHandler(DiagnosticCrashHandler({ local.record(DiagnosticKind.CRASH, it) }, fallback))
    }
}

internal fun diagnosticEventsText(events: List<DiagnosticEvent>): String = buildString {
    if (events.isEmpty()) appendLine("Sin errores registrados. Esto no descarta fallos ni bloqueos.")
    events.asReversed().forEach { e ->
        appendLine("${Instant.ofEpochMilli(e.time)} · ${e.kind.label} · ${e.version}${e.code?.let { " · código $it" }.orEmpty()}")
        appendLine(e.trace)
    }
}
