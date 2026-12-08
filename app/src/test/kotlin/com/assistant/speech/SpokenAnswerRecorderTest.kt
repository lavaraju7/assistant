package com.assistant.speech

import com.assistant.domain.model.ModelRole
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.ModelResolver
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.testing.FakeAsrEngine
import com.assistant.testing.FakeAudioRecorder
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.FakeProfileRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.FakeSpeechSettingsRepository
import com.assistant.testing.TestAudioKeySource
import com.assistant.testing.WholeClipVad
import com.assistant.testing.installedModel
import com.assistant.testing.testAppDispatchers
import com.assistant.testing.writeEncryptedTone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** PRAGMA_FINDINGS G3: interview spoken answers — consent, recording, live coach gating, transcription. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpokenAnswerRecorderTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val cipher = AudioStorageCipher(TestAudioKeySource())
    private val events = mutableListOf<String>()
    private val asr = FakeAsrEngine(events = events)
    private val vad = WholeClipVad()
    private val audioRecorder = FakeAudioRecorder(frameCount = 3)
    private val models = FakeModelRepository()
    private val profiles = FakeProfileRepository()
    private val recordings = FakeRecordingRepository()
    private val settings = FakeSpeechSettingsRepository()
    private val recordingsDir by lazy { File(tempFolder.root, "recordings") }

    private val residency = ModelResidencyManager(
        deviceProfile = DeviceProfile(totalRamMb = 8192),
        modelResolver = object : ModelResolver {
            override suspend fun getActiveModel(role: ModelRole) = models.getInstalledModelsByRole(role).firstOrNull()
        },
        engines = mapOf(ModelRole.ASR to asr)
    )

    private fun recorder() = SpokenAnswerRecorder(
        audioRecorder, recordingsDir, profiles, vad, models, recordings, settings, residency,
        SpeechAnalysisPipeline(cipher, vad, asr, models, recordings, settings),
        testAppDispatchers(dispatcher)
    )

    @Test
    fun transcriptionNeedsAnInstalledSpeechModel() = runTest(dispatcher) {
        assertFalse(recorder().canTranscribe())
        models.models.value = listOf(installedModel(ModelRole.ASR))
        assertTrue(recorder().canTranscribe())
    }

    @Test
    fun consentIsReadFromAndSavedToTheProfileKeepingOtherPreferences() = runTest(dispatcher) {
        assertFalse("no profile, no consent", recorder().hasConsent())

        val settingsJson = ProfilePreferences.withGenerationSettings("{}", ProfilePreferences.GenerationSettings(0.4f, 2048))
        profiles.profile.value = UserProfile(name = "A", goals = "", preferencesJson = settingsJson)
        val recorder = recorder()
        assertFalse(recorder.hasConsent())

        recorder.grantConsent()

        assertTrue(recorder.hasConsent())
        val saved = profiles.profile.value!!.preferencesJson
        assertEquals(0.4f, ProfilePreferences.generationSettings(saved).temperature, 1e-6f)
    }

    @Test
    fun recordingWritesIntoTheRecordingsFolderAndReportsElapsedTime() = runTest(dispatcher) {
        val recorder = recorder()
        val elapsed = mutableListOf<Long>()

        recorder.record(liveCoach = false, onNudge = {}, onElapsedMs = { elapsed += it })
        val result = recorder.stop()

        assertEquals(listOf(0L, 100L, 200L), elapsed)
        val target = File(audioRecorder.target!!.outputUri)
        assertEquals(recordingsDir.canonicalFile, target.parentFile.canonicalFile)
        assertTrue(target.name.endsWith(".encwav"))
        assertEquals(target.path, result.uri)
        assertEquals(300L, result.durationMs)
        assertTrue(result.nudges.isEmpty())
        assertEquals("no voice-activity work without the live coach", 0, vad.activityFrames)
    }

    @Test
    fun theLiveCoachRunsOnlyWithAVoiceActivityModel() = runTest(dispatcher) {
        val elapsed = mutableListOf<Long>()
        recorder().record(liveCoach = true, onNudge = {}, onElapsedMs = { elapsed += it })
        assertEquals("asked for, but no VAD model installed", 0, vad.activityFrames)

        models.models.value = listOf(installedModel(ModelRole.VAD))
        elapsed.clear()
        recorder().record(liveCoach = true, onNudge = {}, onElapsedMs = { elapsed += it })
        assertEquals(3, vad.activityFrames)
        assertEquals(listOf(0L, 100L, 200L), elapsed)
    }

    @Test
    fun transcribingLoadsTheSpeechModelThroughResidencyAndSavesWithTheInterview() = runTest(dispatcher) {
        models.models.value = listOf(installedModel(ModelRole.ASR, id = "asr-1"))
        val file = writeEncryptedTone(cipher, tempFolder.newFile("answer.encwav"))

        val result = recorder().transcribe(SpokenAnswerRecording(file.path, 1000, emptyList()), sessionId = "interview-7") {}

        assertEquals("Hello world", result.transcript)
        assertEquals(listOf("asr.load"), events)
        val saved = recordings.saved.single()
        assertEquals("interview-7", saved.sessionId)
        assertEquals("asr-1", saved.asrModelId)
    }

    @Test
    fun withoutASpeechModelTheAnswerIsStillMeasuredAndSaved() = runTest(dispatcher) {
        val file = writeEncryptedTone(cipher, tempFolder.newFile("answer.encwav"))

        val result = recorder().transcribe(SpokenAnswerRecording(file.path, 1000, emptyList()), sessionId = "interview-8") {}

        assertEquals("", result.transcript)
        assertTrue(events.isEmpty())
        assertEquals("interview-8", recordings.saved.single().sessionId)
    }
}
