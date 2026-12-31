package com.kanso.podcast

import android.app.Application
import com.kanso.podcast.diagnostics.LocalDiagnostics

class KansoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        com.kanso.podcast.diagnostics.StartupTimings.start()
        // Diagnostics must not prevent startup if the OS cannot provide storage.
        runCatching { LocalDiagnostics.install(this) }
    }
}
