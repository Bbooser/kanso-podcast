package com.kanso.podcast.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListeningSessionsTest {
    @Test fun saveReadAndDeletePreserveOrderAndDeduplicate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ListeningSessions(context)
        store.save(" Viaje ", listOf("a", "b", "a", "c"))
        assertEquals(listOf(ListeningSession("Viaje", listOf("a", "b", "c"))), ListeningSessions(context).all())
        store.delete("Viaje")
        assertTrue(store.all().isEmpty())
    }
    @Test fun duplicateNameCannotSilentlyOverwriteSession() {
        val store = ListeningSessions(ApplicationProvider.getApplicationContext())
        store.save("Noticias", listOf("a"))
        try { store.save("noticias", listOf("b")); fail("Overwrote session") } catch (_: IllegalArgumentException) { }
        assertEquals(listOf("a"), store.all().single().ids)
    }
    @Test fun playPolicyPreservesCurrentEpisodeAndDefaultsToKeepingQueue() {
        assertFalse(shouldReplaceQueue(null, "a", "b"))
        assertFalse(shouldReplaceQueue("KEEP", "a", "b"))
        assertFalse(shouldReplaceQueue("REPLACE", "a", "a"))
        assertTrue(shouldReplaceQueue("REPLACE", "a", "b"))
    }
}
