package com.assistant.speech

import com.assistant.domain.common.ProcessingStage
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.speech.AlignedInterval
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.ForcedAlignment
import com.assistant.domain.speech.ForcedAlignmentEngine
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.testing.FakeModelRepository
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.FakeSpeechSettingsRepository
import com.assistant.testing.TestAudioKeySource
import com.assistant.testing.installedModel
import com.assistant.testing.FakeAsrEngine
import com.assistant.testing.WholeClipVad
import com.assistant.testing.writeEncryptedTone
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** PRAGMA_FINDINGS G3: recording → VAD → ASR → word timing → report → saved, with fake engines. */
class SpeechAnalysisPipelineTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private val cipher = AudioStorageCipher(TestAudioKeySource())
    private val models = FakeModelRepository()
    private val recordings = FakeRecordingRepository()
    private val settings = FakeSpeechSettingsRepository()
    private val events = mutableListOf<String>()
    private val words = listOf(AsrWord("Hello", 100, 400), AsrWord("world", 500, 900))

    private inner class FakeAligner(
        private val loads: Boolean = true,
        private val phones: List<AlignedInterval> = emptyList()
    ) : ForcedAlignmentEngine {
        override var isLoaded = false
        override suspend fun load(model: InstalledModel): LoadResult {
            events += "aligner.load"
            isLoaded = loads
            return if (loads) LoadResult.Success(model.id) else LoadResult.Failed("no memory")
        }
        override suspend fun align(pcm: ShortArray, offsetMs: Long, transcript: String) =
            ForcedAlignment(words.map { AlignedInterval(it.word.lowercase(), it.startMs + 50, it.endMs + 50) }, phones)
        override suspend fun unload() { events += "aligner.unload"; isLoaded = false }
    }

    private fun recording(): String = writeEncryptedTone(cipher, tempFolder.newFile()).absolutePath

    private fun pipeline(aligner: ForcedAlignmentEngine? = null) =
        SpeechAnalysisPipeline(cipher, WholeClipVad(), FakeAsrEngine(words, events), models, recordings, settings, aligner)

    private suspend fun SpeechAnalysisPipeline.run(uri: String, progress: MutableList<ProcessingStage> = mutableListOf(), sessionId: String? = null) =
        analyse(uri, durationMs = 0, liveNudges = emptyList(), onStage = { progress += it }) { _, _, _ -> sessionId }

    @Test
    fun aMissingRecordingIsATypedError() = runTest {
        assertThrows(SpeechAnalysisPipeline.RecordingMissing::class.java) {
            kotlinx.coroutines.runBlocking { pipeline().run(tempFolder.root.resolve("gone.encwav").path) }
        }
        assertTrue(recordings.saved.isEmpty())
    }

    @Test
    fun withASpeechModelTheTranscriptAndReportAreSavedWithTheSession() = runTest {
        models.models.value = listOf(installedModel(ModelRole.ASR, id = "asr-small"))
        val progress = mutableListOf<ProcessingStage>()

        val result = pipeline().run(recording(), progress, sessionId = "session-1")

        assertEquals("Hello world", result.transcript)
        val saved = recordings.saved.single()
        assertEquals(result.recordingId, saved.recording.id)
        assertEquals(words, saved.words)
        assertEquals("asr-small", saved.asrModelId)
        assertEquals("session-1", saved.sessionId)
        assertEquals(1000L, saved.recording.durationMs)
        // No speech-timing model: that step is never started, so the screen shows it skipped.
        assertEquals(
            listOf(ProcessingStage.READING_AUDIO, ProcessingStage.FINDING_SPEECH, ProcessingStage.TRANSCRIBING, ProcessingStage.MEASURING, ProcessingStage.SAVING_REPORT),
            progress.distinct()
        )
    }

    @Test
    fun withoutASpeechModelOnlyAcousticMetricsAreSavedUnderNoModelId() = runTest {
        val progress = mutableListOf<ProcessingStage>()
        val result = pipeline().run(recording(), progress)

        // Nothing transcribed, so the transcribing step is shown skipped, not done (PLAN.md U2b).
        assertTrue(ProcessingStage.TRANSCRIBING !in progress)

        assertEquals("", result.transcript)
        val saved = recordings.saved.single()
        assertTrue(saved.words.isEmpty())
        assertEquals("no model transcribed it, so none is named", "", saved.asrModelId)
        assertEquals(1000L, saved.recording.durationMs)
    }

    @Test
    fun wordTimingRecordsTheSpeechModelThatTranscribedNotAFixedName() = runTest {
        models.models.value = listOf(installedModel(ModelRole.ASR, id = "asr-large"), installedModel(ModelRole.ASR_ALIGNER))

        val progress = mutableListOf<ProcessingStage>()
        val result = pipeline(FakeAligner()).run(recording(), progress)

        assertEquals(listOf("asr.load", "asr.unload", "aligner.load", "aligner.unload"), events)
        assertTrue(ProcessingStage.TIMING_WORDS in progress)
        val saved = recordings.saved.single()
        assertEquals("asr-large", saved.asrModelId)
        assertEquals(listOf(150L, 550L), saved.words.map { it.startMs })
        assertEquals(1.0, result.report.alignedWordShare!!, 1e-9)
    }

    @Test
    fun thePhoneTierBecomesTheReportsRhythm() = runTest {
        models.models.value = listOf(installedModel(ModelRole.ASR), installedModel(ModelRole.ASR_ALIGNER))
        val phones = (0 until 20).flatMap { i ->
            listOf(AlignedInterval("t", i * 200L, i * 200L + 100), AlignedInterval("ə", i * 200L + 100, i * 200L + 200))
        }

        val withPhones = pipeline(FakeAligner(phones = phones)).run(recording())
        val withoutPhones = pipeline(FakeAligner()).run(recording())

        assertEquals(20, withPhones.report.rhythm!!.value.vowelCount)
        assertEquals(50.0, withPhones.report.rhythm!!.value.vowelPercent, 1e-9)
        assertNull(withoutPhones.report.rhythm)
    }

    @Test
    fun anAlignerThatFailsToLoadKeepsTheRecogniserTimes() = runTest {
        models.models.value = listOf(installedModel(ModelRole.ASR), installedModel(ModelRole.ASR_ALIGNER))

        val result = pipeline(FakeAligner(loads = false)).run(recording())

        assertEquals(words, recordings.saved.single().words)
        assertNull(result.report.alignedWordShare)
        assertFalse(events.contains("aligner.unload"))
    }

    @Test
    fun deleteAfterAnalysisRemovesTheAudioButKeepsTheReport() = runTest {
        settings.audioRetentionPolicy.value = AudioRetentionPolicy.DELETE_AFTER_ANALYSIS
        val uri = recording()

        pipeline().run(uri)

        val saved = recordings.saved.single().recording
        assertFalse(java.io.File(uri).exists())
        assertEquals("", saved.filePath)
        assertEquals(0L, saved.fileSizeBytes)
        assertNull(saved.retentionDeadline)
    }

    @Test
    fun thirtyDayRetentionSetsADeadlineAndKeepsTheFile() = runTest {
        settings.audioRetentionPolicy.value = AudioRetentionPolicy.THIRTY_DAYS
        val uri = recording()

        pipeline().run(uri)

        val saved = recordings.saved.single().recording
        assertTrue(java.io.File(uri).exists())
        assertEquals(uri, saved.filePath)
        assertTrue(saved.fileSizeBytes > 0)
        val thirtyDaysMs = 30L * 24 * 3600 * 1000
        assertEquals((saved.createdAt + thirtyDaysMs).toDouble(), saved.retentionDeadline!!.toDouble(), 5_000.0)
    }
}
