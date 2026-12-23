package com.kanso.podcast.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable internal fun AutomaticDownloadLimits() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("automation", 0) }
    var maximum by remember { mutableIntStateOf(prefs.getInt("auto_max_per_podcast", 0).coerceIn(0, 30)) }
    var reserve by remember { mutableIntStateOf(prefs.getInt("reserve_free_mb", 512).coerceIn(0, 2048)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (maximum == 0) "Máximo por podcast: sin límite" else "Máximo por podcast: $maximum episodios", style = MaterialTheme.typography.titleSmall)
        Slider(maximum.toFloat(), { maximum = it.toInt() }, onValueChangeFinished = { prefs.edit().putInt("auto_max_per_podcast", maximum).apply() }, valueRange = 0f..30f, steps = 29)
        Text("Cuenta archivos guardados y descargas en proceso, incluidas las manuales. Al alcanzar el máximo deja de pedir nuevas descargas automáticas; conserva tus episodios.", style = MaterialTheme.typography.bodySmall)
        Text("Espacio libre reservado: $reserve MB", style = MaterialTheme.typography.titleSmall)
        Slider(reserve.toFloat(), { reserve = (it / 256).toInt() * 256 }, onValueChangeFinished = { prefs.edit().putInt("reserve_free_mb", reserve).apply() }, valueRange = 0f..2048f, steps = 7)
        Text("Para planificar se reservan 128 MB por episodio de tamaño desconocido, además de lo que falta por descargar. El tamaño real puede variar. Los límites se comprueban en la próxima revisión automática.", style = MaterialTheme.typography.bodySmall)
        AutomaticDownloadStatus()
    }
}

@Composable internal fun AutomaticDownloadStatus() {
    val context = LocalContext.current
    val status by produceState("") {
        while (true) {
            value = withContext(Dispatchers.IO) {
                val prefs = context.getSharedPreferences("automation", 0)
                val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val connected = network.getNetworkCapabilities(network.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                when {
                    !connected -> "Las descargas automáticas esperan conexión a internet."
                    prefs.getBoolean("wifi_only", true) && network.isActiveNetworkMetered -> "Las descargas automáticas esperan Wi-Fi o una red sin consumo medido."
                    else -> prefs.getString("download_status", "Las descargas automáticas se revisan cada 6 horas.").orEmpty()
                }
            }
            delay(5_000)
        }
    }
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
}
