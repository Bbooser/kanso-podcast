package com.kanso.podcast.ui

import org.junit.Assert.*
import org.junit.Test

class PlaybackStatusTest {
    @Test fun preparationTakesPriority() {
        assertEquals("Preparando audio…", playbackStatus(true, true, false, false))
    }
    @Test fun distinguishesLocalNetworkAndCastLoading() {
        assertEquals("Abriendo archivo descargado…", playbackStatus(false, true, true, false))
        assertEquals("Cargando desde internet…", playbackStatus(false, true, false, false))
        assertEquals("Cargando en Chromecast…", playbackStatus(false, true, false, true))
    }
    @Test fun doesNotCallCastAvailableOffline() {
        assertNull(playbackStatus(false, false, true, true))
        assertEquals("Archivo local · disponible sin conexión", playbackStatus(false, false, true, false))
        assertNull(playbackStatus(false, false, false, false))
    }
}
