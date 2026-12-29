package com.kanso.podcast.ui

import android.os.Bundle
import android.os.Parcel
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.SaverScope
import com.kanso.podcast.model.PodcastSearchResult
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationStateTest {
    @Test fun screenStackSurvivesAndroidParcelRoundTripInOrder() {
        val stack = mutableStateListOf<Overlay>(Overlay.Folder("Café / favoritos"), Overlay.Search,
            Overlay.Podcast(PodcastSearchResult("id", "Noticias", "Autor", "https://example.com/feed?a=1", null, "Ciencia")),
            Overlay.Playlist(42), Overlay.Page(ProfilePage.Downloads))
        val scope = object : SaverScope { override fun canBeSaved(value: Any) = value is Bundle }
        val saved = with(OverlayStackSaver) { scope.save(stack) }!!
        val parcel = Parcel.obtain()
        try {
            parcel.writeValue(saved)
            parcel.setDataPosition(0)
            val copy = parcel.readValue(javaClass.classLoader)!!
            assertEquals(stack.toList(), OverlayStackSaver.restore(copy)?.toList())
        } finally { parcel.recycle() }
    }

    @Test fun removedDestinationsDoNotCrashRestore() {
        assertNull(restoredOverlay(Bundle().apply { putString("type", "page"); putString("name", "RemovedPage") }))
        assertNull(restoredOverlay(Bundle().apply { putString("type", "podcast") }))
        assertNull(restoredOverlay(Bundle().apply { putString("type", "future") }))
    }
}
