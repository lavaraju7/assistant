package com.assistant.speech

import com.assistant.R
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.ModelResolver
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.RecordingInfo
import com.assistant.domain.speech.RecordingTarget
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.testing.FakeAsrEngine
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.TestAudioKeySource
import com.assistant.testing.WholeClipVad
import com.assistant.testing.testAppDispatchers
import com.assistant.testing.writeEncryptedTone
import com.assistant.ui.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DictationControllerTest {

    private val dispatcher = StandardTestDispatcher()
    private val cipher = AudioStorageCipher(TestAudioKeySource())
    private lateinit var dir: File

    /** Writes a tone where the controller asks, emits one frame and listens until stopped. */
    private inner class ListeningRecorder(private val busy: Boolean = false) : AudioRecorder {
        var starts = 0
        var stops = 0
        private var target: RecordingTarget? = null
        override fun start(target: RecordingTarget): Flow<AudioFrame> = flow {
            if (busy) throw IllegalStateException("Audio recording is already in progress")
            starts++
            this@ListeningRecorder.target = target
            writeEncryptedTone(cipher, File(target.outputUri), seconds = 1.0)
            emit(AudioFrame(ShortArray(1600), 16_000, 1_000L))
            awaitCancellation()
        }
        override suspend fun pause() = Unit
        override suspend fun resume() = Unit
        override suspend fun stop(): RecordingInfo { stops++; return RecordingInfo("r", 1_000L, 16_000L, target!!.outputUri) }
    }

    private val whisper = InstalledModel(
        id = "whisper", role = ModelRole.ASR, runtime = "sherpa-onnx", displayName = "Whisper", fileName = "w",
        path = "/models/w", sizeBytes = 1L, sha256 = "", status = ModelStatus.INSTALLED, license = "MIT"
    )

    @Before
    fun setup() {
        dir = File(System.getProperty("java.io.tmpdir"), "dictation_test_${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun TestScope.controller(
        recorder: AudioRecorder,
        asr: FakeAsrEngine = FakeAsrEngine(),
        models: List<InstalledModel> = listOf(whisper)
    ): DictationController {
        val residency = ModelResidencyManager(
            deviceProfile = DeviceProfile(totalRamMb = 8192),
            modelResolver = object : ModelResolver {
                override suspend fun getActiveModel(role: ModelRole) = models.firstOrNull { it.role == role }
            },
            engines = mapOf(ModelRole.ASR to asr)
        )
        return DictationController(
            audioRecorder = recorder,
            audioCipher = cipher,
            vadEngine = WholeClipVad(),
            asrEngine = asr,
            modelRepository = FakeModelRepository(models),
            residencyManager = residency,
            dispatchers = testAppDispatchers(dispatcher),
            dictationDir = dir,
            scope = CoroutineScope(dispatcher)
        )
    }

    private fun failedWith(c: DictationController): Int? =
        ((c.state.value as? DictationState.Failed)?.message as? UiText.Resource)?.id

    @Test
    fun whatIsSaidComesBackAndNoAudioIsKept() = runTest(dispatcher) {
        val c = controller(ListeningRecorder())
        c.start("field")
        advanceUntilIdle()
        assertTrue(c.state.value is DictationState.Listening)

        val text = c.finish("field")

        assertEquals("Hello world", text)
        assertEquals(DictationState.Idle, c.state.value)
        assertTrue("the temporary audio is deleted", dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun withoutASpeechModelItSaysSoAndDoesNotRecord() = runTest(dispatcher) {
        val recorder = ListeningRecorder()
        val c = controller(recorder, models = emptyList())

        c.start("field")
        advanceUntilIdle()

        assertEquals(R.string.dictation_error_no_model, failedWith(c))
        assertEquals(0, recorder.starts)
    }

    @Test
    fun aRecordingOfOnlySoundTagsIsNothingHeard() = runTest(dispatcher) {
        val c = controller(ListeningRecorder(), FakeAsrEngine(words = listOf(AsrWord("[BLANK_AUDIO]", 0, 500))))
        c.start("field")
        advanceUntilIdle()

        assertNull(c.finish("field"))
        assertEquals(R.string.dictation_error_nothing_heard, failedWith(c))
    }

    @Test
    fun anErrorIsShownOnceThenCleared() = runTest(dispatcher) {
        val c = controller(ListeningRecorder(), models = emptyList())
        c.start("field")
        c.dismiss("other field")
        assertTrue("another field cannot clear it", c.state.value is DictationState.Failed)
        c.dismiss("field")
        assertEquals(DictationState.Idle, c.state.value)
    }

    @Test
    fun onlyOneFieldListensAtATime() = runTest(dispatcher) {
        val recorder = ListeningRecorder()
        val c = controller(recorder)
        c.start("first")
        advanceUntilIdle()

        c.start("second")
        advanceUntilIdle()

        assertEquals("first", (c.state.value as DictationState.Listening).owner)
        assertEquals(1, recorder.starts)
        assertNull("the other field cannot finish it", c.finish("second"))
        assertTrue(c.state.value is DictationState.Listening)
    }

    @Test
    fun cancellingThrowsTheRecordingAwayWithoutTranscribing() = runTest(dispatcher) {
        val asr = FakeAsrEngine()
        val c = controller(ListeningRecorder(), asr)
        c.start("field")
        advanceUntilIdle()

        c.cancel("field")

        assertEquals(DictationState.Idle, c.state.value)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        assertTrue("the speech model was never loaded", !asr.isLoaded)
    }

    @Test
    fun aBusyRecorderGivesAClearMessage() = runTest(dispatcher) {
        val c = controller(ListeningRecorder(busy = true))
        c.start("field")
        advanceUntilIdle()

        assertEquals(R.string.dictation_error_recorder, failedWith(c))
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun leavingTheFieldBeforeABusyRecorderAnswersNeverStopsTheOtherRecording() = runTest(dispatcher) {
        // A Practice recording owns the recorder; its stop() would end that recording.
        val practice = ListeningRecorder(busy = true)
        val c = controller(practice)
        c.start("field")
        // The field leaves the screen before the recorder has refused.
        c.cancel("field")
        advanceUntilIdle()

        assertEquals(0, practice.stops)
        assertEquals(DictationState.Idle, c.state.value)
    }

    @Test
    fun stoppingBeforeABusyRecorderAnswersNeverStopsTheOtherRecording() = runTest(dispatcher) {
        val practice = ListeningRecorder(busy = true)
        val c = controller(practice)
        c.start("field")

        assertNull(c.finish("field"))
        advanceUntilIdle()

        assertEquals(0, practice.stops)
    }
}
