package com.kanso.podcast

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import androidx.compose.runtime.*
import com.kanso.podcast.ui.KansoApp
import com.kanso.podcast.ui.KansoPalette
import com.kanso.podcast.ui.KansoTheme
import com.kanso.podcast.data.AutomationWorker
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.kanso.podcast.data.NewEpisodeNotifier.ensureChannel(this)
        if (savedInstanceState == null) com.kanso.podcast.ui.IncomingImports.accept(intent)
        setContent {
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
            val prefs = remember { getSharedPreferences("appearance", MODE_PRIVATE) }
            var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
            var systemTheme by remember { mutableStateOf(prefs.getBoolean("system_theme", false)) }
            DisposableEffect(prefs) {
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == "system_theme") systemTheme = prefs.getBoolean("system_theme", false)
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val effectiveDark = if (systemTheme) androidx.compose.foundation.isSystemInDarkTheme() else dark
            var palette by remember {
                mutableStateOf(runCatching { KansoPalette.valueOf(prefs.getString("palette", "Tierra")!!) }.getOrDefault(KansoPalette.Tierra))
            }
            KansoTheme(effectiveDark, palette) {
                KansoApp(effectiveDark, palette,
                    onDarkChange = { dark = it; prefs.edit().putBoolean("dark", it).apply() },
                    onPaletteChange = { palette = it; prefs.edit().putString("palette", it.name).apply() }
                )
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            // Warm the existing singleton/cache journal off the UI thread.
            runCatching { coil3.SingletonImageLoader.get(applicationContext).diskCache?.size }
            AutomationWorker.ensureScheduled(this@MainActivity, getSharedPreferences("automation", MODE_PRIVATE).getBoolean("wifi_only", true))
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.kanso.podcast.ui.IncomingImports.accept(intent)
    }
}
