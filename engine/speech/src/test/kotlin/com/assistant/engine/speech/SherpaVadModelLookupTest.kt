package com.assistant.engine.speech

import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.residency.ModelResolver
import com.assistant.engine.speech.vad.SherpaVadEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SherpaVadModelLookupTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val requestedRoles = mutableListOf<ModelRole>()

    private fun resolverReturning(path: String?) = object : ModelResolver {
        override suspend fun getActiveModel(role: ModelRole): InstalledModel? {
            requestedRoles += role
            return path?.let {
                InstalledModel(
                    id = "silero-vad-v4", role = ModelRole.VAD, runtime = "sherpa-onnx",
                    displayName = "Silero VAD", fileName = "any-name.onnx", path = it,
                    sizeBytes = 1, sha256 = "", status = ModelStatus.INSTALLED, license = "MIT"
                )
            }
        }
    }

    @Test
    fun usesTheInstalledVadModelWhateverItsFileIsCalled() = runTest {
        val modelFile = tempFolder.newFile("renamed-vad.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val found = SherpaVadEngine(resolverReturning(modelFile.absolutePath)).findSileroVadModel()

        assertEquals(modelFile, found)
        assertEquals(listOf(ModelRole.VAD), requestedRoles)
    }

    @Test
    fun noInstalledVadModelMeansTheEnergyFallback() = runTest {
        assertNull(SherpaVadEngine(resolverReturning(null)).findSileroVadModel())
    }

    @Test
    fun anInstalledVadModelWhoseFileIsGoneMeansTheEnergyFallback() = runTest {
        val missing = tempFolder.root.resolve("deleted.onnx").absolutePath

        assertNull(SherpaVadEngine(resolverReturning(missing)).findSileroVadModel())
    }
}
