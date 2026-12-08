package com.assistant.data.models.install

import com.assistant.domain.model.CatalogFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/** P2.2 Task 3, decision 48: extraction treats the archive as untrusted. */
class ArchiveExtractorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private sealed interface Item
    private data class Regular(val name: String, val bytes: ByteArray) : Item
    private data class Link(val name: String, val target: String) : Item

    private fun tarBz2(vararg items: Item): ByteArray {
        val out = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(out)).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            for (item in items) when (item) {
                is Regular -> {
                    val e = TarArchiveEntry(item.name).apply { size = item.bytes.size.toLong() }
                    tar.putArchiveEntry(e)
                    tar.write(item.bytes)
                    tar.closeArchiveEntry()
                }
                is Link -> {
                    val e = TarArchiveEntry(item.name, TarArchiveEntry.LF_SYMLINK).apply { linkName = item.target }
                    tar.putArchiveEntry(e)
                    tar.closeArchiveEntry()
                }
            }
        }
        return out.toByteArray()
    }

    private fun spec(name: String, bytes: ByteArray) = CatalogFile(
        fileName = name,
        downloadUrl = "",
        sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
        sizeBytes = bytes.size.toLong()
    )

    private val model = "model-weights".toByteArray()
    private val lexicon = "hello HH AH L OW".toByteArray()
    private val specs = listOf(spec("final.alimdl", model), spec("lexicon.txt", lexicon))

    private fun extract(archive: ByteArray, expected: List<CatalogFile> = specs): Pair<ArchiveExtractor.Result, File> {
        val dest = File(tmp.root, "out")
        return ArchiveExtractor.extractTarBz2(ByteArrayInputStream(archive), dest, expected) to dest
    }

    @Test
    fun listedFilesInsideOneTopFolderAreExtractedUnderTheirCatalogNames() {
        val (result, dest) = extract(
            tarBz2(
                Regular("english-mfa-v3.1.0/final.alimdl", model),
                Regular("english-mfa-v3.1.0/lexicon.txt", lexicon),
                Regular("english-mfa-v3.1.0/en.wav", "not wanted".toByteArray())
            )
        )

        assertEquals(ArchiveExtractor.Result.Success, result)
        assertEquals(setOf("final.alimdl", "lexicon.txt"), dest.list()!!.toSet())
        assertTrue(File(dest, "lexicon.txt").readBytes().contentEquals(lexicon))
    }

    @Test
    fun filesAtTheArchiveRootAreAccepted() {
        val (result, _) = extract(tarBz2(Regular("./final.alimdl", model), Regular("lexicon.txt", lexicon)))
        assertEquals(ArchiveExtractor.Result.Success, result)
    }

    @Test
    fun traversalDeepPathsAndLinksAreNeverWritten() {
        val (result, dest) = extract(
            tarBz2(
                Regular("../final.alimdl", "evil".toByteArray()),
                Regular("a/b/lexicon.txt", "too deep".toByteArray()),
                Link("pkg/lexicon.txt", "/etc/passwd"),
                Regular("pkg/final.alimdl", model),
                Regular("pkg/lexicon.txt", lexicon)
            )
        )

        assertEquals(ArchiveExtractor.Result.Success, result)
        assertTrue(File(dest, "final.alimdl").readBytes().contentEquals(model))
        assertFalse(File(tmp.root, "final.alimdl").exists())
    }

    @Test
    fun aWrongChecksumFailsAndLeavesNoFolder() {
        val (result, dest) = extract(tarBz2(Regular("pkg/final.alimdl", "tampered!!!!!".toByteArray()), Regular("pkg/lexicon.txt", lexicon)))

        assertTrue(result is ArchiveExtractor.Result.Failure)
        assertTrue((result as ArchiveExtractor.Result.Failure).message.contains("final.alimdl"))
        assertFalse(dest.exists())
    }

    @Test
    fun anOversizedEntryFailsBeforeItIsFullyWritten() {
        val (result, dest) = extract(tarBz2(Regular("pkg/final.alimdl", ByteArray(1_000_000)), Regular("pkg/lexicon.txt", lexicon)))

        assertTrue((result as ArchiveExtractor.Result.Failure).message.contains("larger"))
        assertFalse(dest.exists())
    }

    @Test
    fun aMissingOrDuplicatedFileFails() {
        val missing = extract(tarBz2(Regular("pkg/final.alimdl", model))).first
        assertTrue((missing as ArchiveExtractor.Result.Failure).message.contains("lexicon.txt"))

        val twice = extract(tarBz2(Regular("a/final.alimdl", model), Regular("b/final.alimdl", model), Regular("lexicon.txt", lexicon))).first
        assertTrue((twice as ArchiveExtractor.Result.Failure).message.contains("more than once"))
    }

    @Test
    fun aCorruptArchiveFailsCleanly() {
        val (result, dest) = extract("not a bzip2 stream".toByteArray())

        assertTrue(result is ArchiveExtractor.Result.Failure)
        assertFalse(dest.exists())
    }
}
