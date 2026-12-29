package com.kanso.podcast.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalDiagnosticsTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun sensitiveFailure(): Throwable = IllegalStateException("Episode PRIVATE_TITLE https://private.example/audio?token=SECRET").apply {
        stackTrace = arrayOf(StackTraceElement("com.kanso.podcast.Player", "play", "/private/USER_FILE.kt", 42))
        initCause(java.io.IOException("SECRET_PASSWORD"))
    }

    @Test fun persistedAndExportedDiagnosticsExcludeMessagesUrlsAndFilePaths() {
        val file = temporary.newFile()
        val store = DiagnosticStore(file)
        store.record(DiagnosticKind.AUDIO, sensitiveFailure(), 2001, 1234)
        val restored = DiagnosticStore(file).events()
        assertEquals(1, restored.size)
        assertEquals(2001, restored.single().code)
        assertTrue(restored.single().trace.contains("com.kanso.podcast.Player.play:42"))
        val report = technicalReport(ApplicationProvider.getApplicationContext<Context>(),
            PlaybackDiagnosticSnapshot("En pausa", true, false, 3, 2001), restored)
        val all = file.readText() + report
        listOf("PRIVATE_TITLE", "private.example", "SECRET", "USER_FILE", "/private/").forEach { assertFalse(it, all.contains(it)) }
        assertTrue(report.contains("java.io.IOException"))
        assertTrue(report.contains("Elementos en cola: 3"))
    }

    @Test fun rollingHistoryIsBoundedAndSurvivesReopening() {
        val file = temporary.newFile()
        val store = DiagnosticStore(file)
        repeat(13) { store.record(DiagnosticKind.CRASH, sensitiveFailure(), now = it.toLong()) }
        val restored = DiagnosticStore(file).events()
        assertEquals((3L..12L).toList(), restored.map { it.time })
        assertTrue(file.length() < 65_536)
        store.clear()
        assertTrue(DiagnosticStore(file).events().isEmpty())
    }

    @Test fun corruptOrOversizedHistoryDoesNotPreventFutureReports() {
        val file = temporary.newFile().apply { writeText("not json") }
        val store = DiagnosticStore(file)
        assertTrue(store.events().isEmpty())
        file.writeText("x".repeat(70_000))
        assertTrue(store.events().isEmpty())
        store.record(DiagnosticKind.RESTORE, IllegalArgumentException("sensitive"))
        assertEquals(DiagnosticKind.RESTORE, DiagnosticStore(file).events().single().kind)
    }

    @Test fun simultaneousRecordingsKeepAReadableBoundedFile() {
        val store = DiagnosticStore(temporary.newFile())
        val executor = Executors.newFixedThreadPool(3)
        try {
            val writes = (0 until 20).map { i -> executor.submit { store.record(DiagnosticKind.COMMAND, IllegalStateException(), now = i.toLong()) } }
            writes.forEach { it.get() }
            assertEquals(10, store.events().size)
            assertEquals(10, store.events().map { it.time }.distinct().size)
        } finally { executor.shutdownNow() }
    }

    @Test fun crashHandlerAlwaysDelegatesOriginalFailureEvenIfDiskWriteFails() {
        val original = sensitiveFailure()
        val thread = Thread.currentThread()
        var calls = 0
        val previous = Thread.UncaughtExceptionHandler { actualThread, actualError ->
            assertSame(thread, actualThread); assertSame(original, actualError); calls++
        }
        DiagnosticCrashHandler({ throw java.io.IOException("disk full") }, previous).uncaughtException(thread, original)
        assertEquals(1, calls)
        var recorded: Throwable? = null
        DiagnosticCrashHandler({ recorded = it }, previous).uncaughtException(thread, original)
        assertSame(original, recorded)
        assertEquals(2, calls)
    }

    @Test fun userDescriptionIsExplicitAndBounded() {
        assertEquals("technical\nDescripción escrita por el usuario:\nSin descripción\n", reportWithDescription("technical", ""))
        val report = reportWithDescription("technical", "x".repeat(5_000))
        assertEquals(4_000, report.substringAfter("usuario:\n").trim().length)
    }
}
