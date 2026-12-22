package com.kanso.podcast.ui

internal fun playbackStatus(preparing: Boolean, buffering: Boolean, local: Boolean, casting: Boolean): String? = when {
    preparing -> "Preparando audio…"
    buffering && casting -> "Cargando en Chromecast…"
    buffering && local -> "Abriendo archivo descargado…"
    buffering -> "Cargando desde internet…"
    local && !casting -> "Archivo local · disponible sin conexión"
    else -> null
}
