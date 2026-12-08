package com.assistant.data.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class SafeFilesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pathSeparatorsAndParentReferencesAreStripped() {
        assertEquals("app.db", safeFileName("../../databases/app.db"))
        assertEquals("model.gguf", safeFileName("""C:\Users\x\model.gguf"""))
        assertEquals("notes.pdf", safeFileName("notes.pdf"))
    }

    @Test
    fun namesWithNothingUsableAreRefused() {
        assertNull(safeFileName(""))
        assertNull(safeFileName(".."))
        assertNull(safeFileName("folder/"))
        assertNull(safeFileName("bad" + Char(0) + "name"))
    }

    @Test
    fun copyWithinTheLimitKeepsEveryByte() {
        val dest = File(tempFolder.root, "ok.bin")
        val copied = copyBounded(ByteArrayInputStream(ByteArray(1000) { 7 }), dest, limitBytes = 1000)
        assertEquals(1000L, copied)
        assertEquals(1000L, dest.length())
    }

    @Test
    fun copyOverTheLimitStopsAndRemovesThePartialFile() {
        val dest = File(tempFolder.root, "big.bin")
        assertThrows(SizeLimitExceededException::class.java) {
            copyBounded(ByteArrayInputStream(ByteArray(200_000)), dest, limitBytes = 100_000)
        }
        assertFalse(dest.exists())
    }
}
