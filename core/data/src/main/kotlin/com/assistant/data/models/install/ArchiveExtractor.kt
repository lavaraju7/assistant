package com.assistant.data.models.install

import com.assistant.domain.model.CatalogFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

/**
 * Extracts the files a catalog model lists from its downloaded `tar.bz2` archive (P2.2 Task 3,
 * decision 48).
 *
 * The archive is untrusted input even after its own SHA-256 matched, so:
 * - only regular entries whose base name is one of [CatalogFile.fileName] are written, and they
 *   are written under that trusted name, so an entry path can never escape [destDir];
 * - an entry may sit at the archive root or inside one top-level folder, nothing deeper, and a
 *   path containing `..` is refused;
 * - links, devices and every unlisted entry are skipped;
 * - each file may not exceed its listed size, a file listed twice in the archive fails, and
 *   every listed file must be present with its listed SHA-256.
 *
 * On any failure [destDir] is deleted, so a bad archive never leaves a partial folder.
 */
object ArchiveExtractor {

    sealed interface Result {
        data object Success : Result
        data class Failure(val message: String) : Result
    }

    fun extractTarBz2(archive: File, destDir: File, expected: List<CatalogFile>): Result =
        FileInputStream(archive).use { extractTarBz2(it, destDir, expected) }

    fun extractTarBz2(input: InputStream, destDir: File, expected: List<CatalogFile>): Result {
        val wanted = expected.associateBy { it.fileName }
        require(wanted.keys.none { it.isBlank() || it.contains('/') || it.contains('\\') || it == "." || it == ".." }) {
            "Catalog file names must be plain names"
        }
        if (destDir.exists()) destDir.deleteRecursively()
        destDir.mkdirs()

        val written = mutableSetOf<String>()
        val failure = try {
            TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(input))).use { tar ->
                var problem: String? = null
                while (problem == null) {
                    val entry = tar.nextEntry ?: break
                    // Plain files only. `isFile` alone is not enough: it is also true for symbolic
                    // links (found by ArchiveExtractorTest), so the type flag is checked directly.
                    val regular = entry.linkFlag == TarConstants.LF_NORMAL || entry.linkFlag == TarConstants.LF_OLDNORM
                    if (!regular || entry.isSymbolicLink || entry.isLink) continue
                    val path = entry.name.removePrefix("./")
                    val parts = path.split('/').filter { it.isNotEmpty() }
                    if (parts.isEmpty() || parts.size > 2 || parts.any { it == ".." }) continue
                    val spec = wanted[parts.last()] ?: continue
                    problem = when {
                        !written.add(spec.fileName) -> "The archive contains ${spec.fileName} more than once"
                        else -> copyChecked(tar, File(destDir, spec.fileName), spec)
                    }
                }
                problem
            } ?: (wanted.keys - written).takeIf { it.isNotEmpty() }?.let { "The archive is missing ${it.sorted().joinToString()}" }
        } catch (e: Exception) {
            "The archive could not be read: ${e.message ?: e.javaClass.simpleName}"
        }

        return if (failure == null) {
            Result.Success
        } else {
            destDir.deleteRecursively()
            Result.Failure(failure)
        }
    }

    /** Copies at most the listed size plus one byte, then checks size and SHA-256. */
    private fun copyChecked(source: InputStream, dest: File, spec: CatalogFile): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        FileOutputStream(dest).use { out ->
            while (true) {
                val read = source.read(buffer)
                if (read == -1) break
                total += read
                if (total > spec.sizeBytes) return "${spec.fileName} is larger than the catalog says"
                digest.update(buffer, 0, read)
                out.write(buffer, 0, read)
            }
        }
        if (total != spec.sizeBytes) return "${spec.fileName} has the wrong size"
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        return if (sha.equals(spec.sha256.trim(), ignoreCase = true)) null else "SHA-256 checksum mismatch for ${spec.fileName}"
    }
}
