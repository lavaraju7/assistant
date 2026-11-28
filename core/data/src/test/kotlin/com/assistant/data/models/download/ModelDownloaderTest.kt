package com.assistant.data.models.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class ModelDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testValidateUrlPermitsAllowedHttpsHosts() {
        val validUrls = listOf(
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            "https://cdn-lfs.huggingface.co/repos/12/34/model.gguf",
            "https://cdn-lfs-us-1.huggingface.co/repos/model.gguf",
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.10.37/model.tar.bz2",
            "https://objects.githubusercontent.com/github-production-release-asset-2e65be/12345/model.onnx"
        )

        for (url in validUrls) {
            val validated = ModelDownloader.validateUrl(url)
            assertEquals("https", validated.protocol)
        }
    }

    @Test
    fun testValidateUrlRejectsNonHttpsProtocols() {
        val nonHttpsUrls = listOf(
            "http://huggingface.co/model.gguf",
            "ftp://huggingface.co/model.gguf",
            "file:///models/model.gguf"
        )

        for (url in nonHttpsUrls) {
            try {
                ModelDownloader.validateUrl(url)
                fail("Expected IllegalArgumentException for non-HTTPS URL: $url")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message?.contains("Only HTTPS", ignoreCase = true) == true)
            }
        }
    }

    @Test
    fun testValidateUrlRejectsUntrustedHosts() {
        val untrustedUrls = listOf(
            "https://evil.com/model.gguf",
            "https://malicious.org/qwen.gguf",
            "https://google.com/weights.bin",
            "https://aws.s3.amazonaws.com/model.gguf"
        )

        for (url in untrustedUrls) {
            try {
                ModelDownloader.validateUrl(url)
                fail("Expected IllegalArgumentException for untrusted host: $url")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message?.contains("not on the allowed download host list", ignoreCase = true) == true)
            }
        }
    }

    @Test
    fun testVerifySha256MatchesAndRetainsFile() {
        val testFile = tempFolder.newFile("valid_model.bin")
        testFile.writeBytes("Deterministic Model Weights Content 12345".toByteArray())

        val digest = MessageDigest.getInstance("SHA-256")
        val expectedSha = digest.digest(testFile.readBytes()).joinToString("") { "%02x".format(it) }

        val isValid = ModelDownloader.verifySha256(testFile, expectedSha)
        assertTrue("Checksum must validate successfully", isValid)
        assertTrue("Valid file must be retained on disk", testFile.exists())
    }

    @Test
    fun testVerifySha256MismatchesAndDeletesFile() {
        val testFile = tempFolder.newFile("corrupt_model.bin")
        testFile.writeBytes("Corrupted model data".toByteArray())

        val wrongSha = "0000000000000000000000000000000000000000000000000000000000000000"

        val isValid = ModelDownloader.verifySha256(testFile, wrongSha)
        assertFalse("Checksum must fail on mismatch", isValid)
        assertFalse("Mismatched file must be deleted immediately", testFile.exists())
    }
}
