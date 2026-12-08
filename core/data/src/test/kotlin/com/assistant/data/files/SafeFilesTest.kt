package com.assistant.data.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream

class SafeFilesTest {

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
    fun readWithinTheLimitKeepsEveryByte() {
        val bytes = readBounded(ByteArrayInputStream(ByteArray(100_000) { 3 }), limitBytes = 100_000)
        assertEquals(100_000, bytes.size)
    }

    @Test
    fun readOverTheLimitStops() {
        assertThrows(SizeLimitExceededException::class.java) {
            readBounded(ByteArrayInputStream(ByteArray(200_000)), limitBytes = 100_000)
        }
    }
}
