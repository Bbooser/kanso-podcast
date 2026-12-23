package com.kanso.podcast.ui

internal fun playbackStatus(preparing: Boolean, buffering: Boolean, local: Boolean, casting: Boolean, retryAttempt: Int = 0): String? = when {
    retryAttempt > 0 -> "Reconectando · intento $retryAttempt de 3"
    preparing -> "Preparando audio…"
    buffering && casting -> "Cargando en Chromecast…"
    buffering && local -> "Abriendo archivo descargado…"
    buffering -> "Cargando desde internet…"
    local && !casting -> "Archivo local · disponible sin conexión"
    else -> null
}
