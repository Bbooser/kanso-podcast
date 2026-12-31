package com.kanso.podcast.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.core.app.NotificationManagerCompat
import com.kanso.podcast.BuildConfig
import java.time.Instant

/** Deliberately excludes episode identity, URLs, titles, account IDs and library contents. */
internal data class PlaybackDiagnosticSnapshot(val state: String, val local: Boolean, val casting: Boolean, val queueCount: Int, val errorCode: Int?)

internal fun technicalReport(context: Context, playback: PlaybackDiagnosticSnapshot, events: List<DiagnosticEvent>): String = buildString {
    fun status(block: () -> Any?): String = runCatching { block()?.toString() ?: "Desconocido" }.getOrDefault("Desconocido")
    appendLine("Kanso Podcast · reporte técnico")
    appendLine("Capturado: ${Instant.now()}")
    appendLine("Versión: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${if (BuildConfig.DEBUG) "debug" else "release"}")
    appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("Android: ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
    appendLine("Notificaciones habilitadas: ${status { NotificationManagerCompat.from(context).areNotificationsEnabled() }}")
    appendLine("Exento de optimización de batería: ${status { (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName) }}")
    appendLine("Espacio libre interno (MB): ${status { StatFs(context.filesDir.path).availableBytes / (1024 * 1024) }}")
    appendLine("Red: ${status {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        if (caps == null) "Sin red activa" else listOfNotNull(
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) "Wi-Fi" else null,
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) "Datos móviles" else null,
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) "Ethernet" else null,
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "VPN" else null,
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "Internet validado por Android" else "Internet sin validar"
        ).joinToString(" · ")
    }}")
    appendLine("Reproductor: ${playback.state}")
    appendLine("Fuente local: ${playback.local} · Chromecast: ${playback.casting}")
    appendLine("Elementos en cola: ${playback.queueCount} · Código de audio: ${playback.errorCode ?: "Ninguno"}")
    appendLine("Hitos del proceso desde Application.onCreate (no representan la latencia de cada reapertura):")
    appendLine(StartupTimings.report().ifBlank { "Sin hitos registrados todavía" })
    appendLine()
    appendLine("Últimos errores locales (máximo 10; sin mensajes de excepción):")
    append(diagnosticEventsText(events))
    appendLine()
    appendLine("Este reporte no incluye biblioteca, títulos, direcciones de feeds/audio ni identificadores personales.")
    appendLine("No detecta todos los bloqueos ni cierres del sistema. No se envía automáticamente.")
}

internal fun reportWithDescription(technical: String, description: String): String =
    technical + "\nDescripción escrita por el usuario:\n" + description.take(4_000).ifBlank { "Sin descripción" } + "\n"
