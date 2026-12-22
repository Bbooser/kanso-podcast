package com.kanso.podcast.ui

import org.junit.Assert.*
import org.junit.Test

class DownloadSizeLabelTest {
    @Test fun showsTransferredAndTotal() { assertEquals("1.0 MB de 2.0 MB", downloadSizeLabel(1048576, 2097152)) }
    @Test fun unknownTotalsAreExplicit() { assertEquals("0.0 MB · tamaño total desconocido", downloadSizeLabel(-1, -1)) }
    @Test fun handlesLargeDownloads() { assertEquals("1.0 GB de 2.0 GB", downloadSizeLabel(1073741824, 2147483648)) }
}
