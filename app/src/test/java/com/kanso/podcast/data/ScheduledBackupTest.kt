package com.kanso.podcast.data

import org.junit.Assert.*
import org.junit.Test

class ScheduledBackupTest {
    @Test fun rotatesOnlyRecognizedAutomaticFilesAndKeepsNewest() {
        val names = (1..6).map { "kanso-auto-170000000000$it.kansobackup" }
        assertEquals(names.take(3).reversed(), backupNamesToRemove(names + listOf("manual.kansobackup", "photo.jpg", "kanso-auto-broken.kansobackup"), 3))
    }
    @Test fun neverDeletesWhenFewerThanRetention() {
        assertTrue(backupNamesToRemove(listOf("kanso-auto-1700000000001.kansobackup"), 5).isEmpty())
    }
    @Test fun corruptRetentionCannotRemoveAllBackups() {
        val names = (1..5).map { "kanso-auto-170000000000$it.kansobackup" }
        assertEquals(2, backupNamesToRemove(names, 0).size)
    }
}
