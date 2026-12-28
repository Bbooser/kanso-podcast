package com.kanso.podcast.data

import com.kanso.podcast.data.db.PodcastEntity
import java.util.Locale

internal fun podcastRuleSummary(p: PodcastEntity, generalCount: Int, generalArchive: Boolean, generalQueue: String?): List<String> = listOf(
    "Velocidad: " + (p.playbackSpeed?.let { "propia · ${String.format(Locale.US, "%.1f", it)}×" } ?: "general · velocidad del reproductor"),
    "Descargas: ${if (p.autoDownloadCount == null) "general" else "propias"} · ${(p.autoDownloadCount ?: generalCount).let { if (it == 0) "desactivadas" else "$it episodios nuevos" }}",
    "Archivar al terminar: ${if (p.autoArchive == null) "general" else "propio"} · ${if (p.autoArchive ?: generalArchive) "sí" else "no"}",
    "Cola: ${if (p.autoQueue == null) "general" else "propia"} · ${AutoQueueMode.resolve(p.autoQueue, generalQueue).label}",
    "Intro y cierre: propios · ${p.skipIntroSec} s / ${p.skipOutroSec} s",
    "Orden: propio · ${if (p.episodeSort == "OLDEST") "más antiguos primero" else "más nuevos primero"}"
)
