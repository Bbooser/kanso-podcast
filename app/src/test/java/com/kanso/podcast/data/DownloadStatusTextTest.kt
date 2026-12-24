package com.kanso.podcast.data

import android.app.DownloadManager
import org.junit.Assert.*
import org.junit.Test

class DownloadStatusTextTest {
    @Test fun explainsNetworkAndWifiWaitsInsteadOfCallingThemFailures() {
        assertTrue(downloadStatusText(DownloadManager.STATUS_PAUSED, DownloadManager.PAUSED_QUEUED_FOR_WIFI, false).contains("Wi-Fi"))
        assertTrue(downloadStatusText(DownloadManager.STATUS_PAUSED, DownloadManager.PAUSED_WAITING_FOR_NETWORK, false).contains("internet"))
        assertFalse(failedDownload(DownloadManager.STATUS_PAUSED, false))
        assertFalse(failedDownload(DownloadManager.STATUS_RUNNING, false))
    }

    @Test fun distinguishesPermanentServerErrorsFromStorageAndTemporaryFailures() {
        assertTrue(downloadStatusText(DownloadManager.STATUS_FAILED, 404, false).contains("actualiza"))
        assertTrue(downloadStatusText(DownloadManager.STATUS_FAILED, 403, false).contains("no permite"))
        assertTrue(downloadStatusText(DownloadManager.STATUS_FAILED, 503, false).contains("más tarde"))
        assertTrue(downloadStatusText(DownloadManager.STATUS_FAILED, DownloadManager.ERROR_INSUFFICIENT_SPACE, false).contains("Sin espacio"))
    }

    @Test fun aCompletedRequestWithMissingFileIsRetryableButAvailableAudioIsNot() {
        assertTrue(failedDownload(DownloadManager.STATUS_SUCCESSFUL, false))
        assertFalse(failedDownload(DownloadManager.STATUS_SUCCESSFUL, true))
        assertTrue(downloadStatusText(DownloadManager.STATUS_SUCCESSFUL, 0, false).contains("ya no está"))
    }
}
