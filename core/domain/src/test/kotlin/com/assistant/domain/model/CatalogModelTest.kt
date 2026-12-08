package com.assistant.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P2.2 Task 3, decision 48: an archive model downloads one file but installs several. */
class CatalogModelTest {

    private fun model(files: List<CatalogFile> = emptyList(), archive: CatalogArchive? = null, url: String? = null) = CatalogModel(
        id = "m", role = ModelRole.ASR_ALIGNER, runtime = "sherpa-onnx-fa", displayName = "M",
        license = "CC-BY-4.0", licenseUrl = "", fileName = "m", sizeBytes = 3, sha256 = "abc",
        downloadUrl = url, files = files, archive = archive
    )

    private val extracted = listOf(CatalogFile("a", "", "1", 1), CatalogFile("b", "", "2", 2))

    @Test
    fun anArchiveModelDownloadsOnlyItsArchive() {
        val m = model(files = extracted, archive = CatalogArchive("m.tar.bz2", "https://github.com/x/m.tar.bz2", "ff", 9))

        assertTrue(m.isMultiFile)
        assertEquals(listOf(CatalogFile("m.tar.bz2", "https://github.com/x/m.tar.bz2", "ff", 9)), m.downloadFiles)
        assertEquals(extracted, m.files)
    }

    @Test
    fun otherModelsAreUnchanged() {
        assertEquals(extracted, model(files = extracted).downloadFiles)
        assertEquals(listOf(CatalogFile("m", "https://h/m", "abc", 3)), model(url = "https://h/m").downloadFiles)
        assertTrue(model().downloadFiles.isEmpty())
    }
}
