package com.assistant.security

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Hard architectural guard tests:
 * 1. Network confinement: ModelDownloader in data.models.download is the ONLY class permitted
 *    to reference DownloadManager, java.net, javax.net, or android.net.http.
 * 2. Dependency confinement: No networking library (OkHttp, Retrofit, Ktor, Volley) and no
 *    Firebase, Play Services, analytics, or crash reporting artifact.
 * 3. Permission confinement: Only the 6 permissions approved in ARCHITECTURE.md section 13.
 * 4. Domain purity: :core:domain has zero Android or AndroidX imports.
 */
class NetworkConfinementTest {

    private val projectRoot: File by lazy {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        if (dir == null || !File(dir, "settings.gradle.kts").exists()) {
            error("Could not find project root containing settings.gradle.kts from ${System.getProperty("user.dir")}")
        }
        dir
    }

    private val approvedPermissions = setOf(
        "android.permission.INTERNET",
        "android.permission.RECORD_AUDIO",
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_MICROPHONE",
        "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
        "android.permission.POST_NOTIFICATIONS"
    )

    private val forbiddenDependencyPatterns = listOf(
        "okhttp",
        "retrofit",
        "ktor",
        "volley",
        "com.google.firebase",
        "com.google.android.gms",
        "crashlytics",
        "sentry",
        "bugsnag"
    )

    private val forbiddenSourcePatterns = listOf(
        "android.app.DownloadManager",
        "DownloadManager",
        "java.net.",
        "javax.net.",
        "android.net.http."
    )

    @Test
    fun testNoForbiddenNetworkApisOutsideModelDownloader() {
        val violations = mutableListOf<String>()
        val mainSourceDirs = listOf(
            File(projectRoot, "app/src/main"),
            File(projectRoot, "core/domain/src/main"),
            File(projectRoot, "core/data/src/main"),
            File(projectRoot, "engine/llm/src/main"),
            File(projectRoot, "engine/speech/src/main")
        )

        for (dir in mainSourceDirs) {
            if (!dir.exists()) continue
            dir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .forEach { file ->
                    val relativePath = file.relativeTo(projectRoot).path
                    val normalizedPath = relativePath.replace('\\', '/')
                    // Allowed location: data/models/download/*
                    val isAllowedFile = normalizedPath.contains("data/models/download") ||
                            normalizedPath.contains("data/src/main/kotlin/com/assistant/data/models/download")
                    if (!isAllowedFile) {
                        file.useLines { lines ->
                            lines.forEachIndexed { index, line ->
                                val trimmed = line.trim()
                                if (!trimmed.startsWith("//") && !trimmed.startsWith("/*") && !trimmed.startsWith("*")) {
                                    for (pattern in forbiddenSourcePatterns) {
                                        if (line.contains(pattern)) {
                                            violations.add("$relativePath:${index + 1}: contains '$pattern' -> $trimmed")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        }

        if (violations.isNotEmpty()) {
            fail("Network confinement violation: network APIs referenced outside data.models.download:\n" +
                    violations.joinToString("\n"))
        }
    }

    @Test
    fun testNoForbiddenDependenciesInBuildFiles() {
        val violations = mutableListOf<String>()
        val filesToCheck = mutableListOf(
            File(projectRoot, "gradle/libs.versions.toml"),
            File(projectRoot, "build.gradle.kts"),
            File(projectRoot, "settings.gradle.kts")
        )

        listOf("app", "core/domain", "core/data", "engine/llm", "engine/speech").forEach { module ->
            val buildFile = File(projectRoot, "$module/build.gradle.kts")
            if (buildFile.exists()) {
                filesToCheck.add(buildFile)
            }
        }

        for (file in filesToCheck) {
            if (!file.exists()) continue
            val relativePath = file.relativeTo(projectRoot).path
            file.useLines { lines ->
                lines.forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("#") && !trimmed.startsWith("//")) {
                        val lower = trimmed.lowercase()
                        for (pattern in forbiddenDependencyPatterns) {
                            if (lower.contains(pattern.lowercase())) {
                                violations.add("$relativePath:${index + 1}: contains '$pattern' -> $trimmed")
                            }
                        }
                    }
                }
            }
        }

        if (violations.isNotEmpty()) {
            fail("Forbidden dependencies detected (networking/cloud/analytics SDKs are strictly disallowed):\n" +
                    violations.joinToString("\n"))
        }
    }

    @Test
    fun testOnlyApprovedPermissionsInManifests() {
        val manifestFiles = listOf(
            File(projectRoot, "app/src/main/AndroidManifest.xml"),
            File(projectRoot, "core/data/src/main/AndroidManifest.xml"),
            File(projectRoot, "engine/llm/src/main/AndroidManifest.xml"),
            File(projectRoot, "engine/speech/src/main/AndroidManifest.xml")
        )

        val declaredPermissions = mutableSetOf<String>()
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()

        for (file in manifestFiles) {
            if (!file.exists()) continue
            val doc = builder.parse(file)
            val permissionNodes = doc.getElementsByTagName("uses-permission")
            for (i in 0 until permissionNodes.length) {
                val node = permissionNodes.item(i)
                val nameAttr = node.attributes?.getNamedItem("android:name")?.nodeValue
                if (nameAttr != null) {
                    declaredPermissions.add(nameAttr)
                }
            }
        }

        val unapproved = declaredPermissions - approvedPermissions
        if (unapproved.isNotEmpty()) {
            fail("Unapproved permissions found in manifests: $unapproved\n" +
                    "Approved permissions are: $approvedPermissions")
        }

        // Also ensure approved permissions are present
        assertTrue("INTERNET permission must be declared for model download",
            declaredPermissions.contains("android.permission.INTERNET"))
    }

    @Test
    fun testDomainModuleHasNoAndroidImports() {
        val domainSourceDir = File(projectRoot, "core/domain/src/main")
        val violations = mutableListOf<String>()

        domainSourceDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .forEach { file ->
                val relativePath = file.relativeTo(projectRoot).path
                file.useLines { lines ->
                    lines.forEachIndexed { index, line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("import android.") || trimmed.startsWith("import androidx.")) {
                            violations.add("$relativePath:${index + 1}: $trimmed")
                        }
                    }
                }
            }

        if (violations.isNotEmpty()) {
            fail("Rule 9 violation: :core:domain contains Android imports:\n" +
                    violations.joinToString("\n"))
        }
    }
}
