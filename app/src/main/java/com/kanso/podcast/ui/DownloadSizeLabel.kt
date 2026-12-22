package com.kanso.podcast.ui

internal fun downloadSizeLabel(downloaded: Long, total: Long): String {
    fun size(bytes: Long) = if (bytes >= 1024L * 1024 * 1024) "%.1f GB".format(java.util.Locale.US, bytes / (1024.0 * 1024 * 1024))
        else "%.1f MB".format(java.util.Locale.US, bytes.coerceAtLeast(0) / (1024.0 * 1024))
    return if (total > 0) "${size(downloaded)} de ${size(total)}" else "${size(downloaded)} · tamaño total desconocido"
}
