package com.kanso.podcast.data

import android.app.DownloadManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kanso.podcast.data.db.EpisodeEntity
import com.kanso.podcast.data.db.KansoDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDownloadManager.ShadowRequest
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadRetentionTest {
    @Test fun protectionAddedAfterStorageSnapshotStillPreventsAutomaticDeletion() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        repo.awaitReady()
        val id = "keep-after-snapshot"
        val url = "https://example.com/kept.mp3"
        KansoDatabase.get(context).dao().insertEpisodes(listOf(EpisodeEntity(id, "feed", "Kept", "", url, "", 0, "10:00", null, 0, listened = true)))
        val download = EpisodeDownloads.enqueue(context, id, url, "Kept", null)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = Shadow.extract<ShadowRequest>(Shadows.shadowOf(manager).getRequest(download))
        val file = File(request.destination.path!!)
        file.parentFile!!.mkdirs(); file.writeBytes(ByteArray(100))
        request.setStatus(DownloadManager.STATUS_SUCCESSFUL)
        try {
            val snapshot = KansoStorage.report(context).items
            DownloadRetention.set(context, id, true)
            assertEquals(0L, KansoStorage.delete(context, snapshot, protect = true, automaticReason = "test"))
            assertTrue(file.exists())
            assertTrue(KansoStorage.pickForLimit(KansoStorage.report(context).items, 1).isEmpty())
            DownloadRetention.set(context, id, false)
            context.getSharedPreferences("playback_session", 0).edit().putString("episode_id", id).commit()
            assertEquals(0L, KansoStorage.delete(context, snapshot, protect = true))
            context.getSharedPreferences("playback_session", 0).edit().remove("episode_id").commit()
            assertEquals(100L, KansoStorage.delete(context, snapshot, protect = true, automaticReason = "Storage limit"))
            assertFalse(file.exists())
            assertEquals(1, AutomationHistory.recent(context).count { it.kind == "download_deleted" })
        } finally { DownloadRetention.set(context, id, false); EpisodeDownloads.remove(context, download); file.delete() }
    }

    @Test fun protectionPersistsAndBackupMergeDoesNotRemoveExistingProtections() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = KansoRepository.get(context)
        repo.awaitReady()
        DownloadRetention.set(context, "a", true)
        val backups = BackupManager(context, KansoDatabase.get(context).dao())
        val backup = backups.create("test")
        assertTrue((backup.settings.getValue("download_retention")["ids"] as String).contains("a"))
        DownloadRetention.set(context, "a", false)
        DownloadRetention.set(context, "b", true)
        backups.restore(backup, replace = false)
        assertEquals(setOf("a", "b"), DownloadRetention.ids(context))
    }

    @Test fun limitSelectionExcludesKeptEpisodesEvenWhenOldest() {
        val kept = StorageItem("kept", 1, "f", "P", 100, true, false, 0, retained = true)
        val other = kept.copy(episodeId = "other", downloadId = 2, retained = false, publishedAt = 1)
        assertEquals(listOf("other"), KansoStorage.pickForLimit(listOf(kept, other), 50).map { it.episodeId })
    }
}
