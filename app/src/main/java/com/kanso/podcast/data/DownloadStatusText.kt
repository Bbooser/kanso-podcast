package com.kanso.podcast.data

import android.app.DownloadManager

internal fun failedDownload(status: Int, available: Boolean): Boolean =
    status == DownloadManager.STATUS_FAILED || (status == DownloadManager.STATUS_SUCCESSFUL && !available)

internal fun downloadStatusText(status: Int, reason: Int, available: Boolean, bytes: Long = 0, total: Long = 0): String = when (status) {
    DownloadManager.STATUS_SUCCESSFUL -> if (available) "Disponible sin conexión" else "El archivo ya no está en el dispositivo · reintenta"
    DownloadManager.STATUS_PENDING -> "En espera de iniciar"
    DownloadManager.STATUS_PAUSED -> when (reason) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Esperando Wi-Fi o una red sin consumo medido"
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Esperando conexión a internet"
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "Conexión interrumpida · Android reintentará"
        else -> "En pausa · esperando conexión o reintento"
    }
    DownloadManager.STATUS_FAILED -> when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Sin espacio · libera almacenamiento antes de reintentar"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Almacenamiento no disponible · comprueba el dispositivo"
        DownloadManager.ERROR_FILE_ERROR -> "No se pudo guardar el archivo · comprueba el almacenamiento"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "Ya existe un archivo en el destino · reintenta"
        DownloadManager.ERROR_CANNOT_RESUME -> "El servidor no permite continuar esta descarga · reintenta desde el inicio"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "Se interrumpió la transferencia del audio · reintenta"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "El enlace redirige demasiadas veces · actualiza el podcast"
        401, 403 -> "El servidor no permite descargar este audio"
        404, 410 -> "El audio ya no está disponible · actualiza el podcast"
        408, 429 -> "El servidor está ocupado o limita las solicitudes · reintenta más tarde"
        in 500..599 -> "El servidor del podcast está fallando · reintenta más tarde"
        else -> "No se pudo descargar (código $reason) · reintenta"
    }
    DownloadManager.STATUS_RUNNING -> if (total > 0) "Descargando · ${(bytes.coerceAtLeast(0) * 100 / total).coerceIn(0, 100)}%" else "Descargando…"
    else -> "Descarga no disponible · puedes reintentar"
}
