package com.kanso.podcast

import android.app.Application
import com.kanso.podcast.diagnostics.LocalDiagnostics

class KansoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Diagnostics must not prevent startup if the OS cannot provide storage.
        runCatching { LocalDiagnostics.install(this) }
    }
}
