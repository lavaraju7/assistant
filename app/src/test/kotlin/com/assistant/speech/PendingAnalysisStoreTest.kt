package com.assistant.speech

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.RecordingItem
import com.assistant.testing.FakeRecordingRepository
import com.assistant.testing.speechReport
import com.assistant.testing.testAppDispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** PLAN.md U2d: an analysis cut short by the app being killed is offered again on the next start. */
class PendingAnalysisStoreTest {

    @get:Rule val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val recordings = FakeRecordingRepository()

    /** A new instance stands for a new app process. */
    private fun process() = PendingAnalysisStore(folder.root, recordings, testAppDispatchers(dispatcher))

    private fun audio(name: String = "rec_1.encwav") = File(folder.root, name).apply { writeBytes(ByteArray(16)) }

    @Test
    fun anAnalysisRunningInThisProcessIsNotOffered() = runTest(dispatcher) {
        val store = process()
        store.markStarted(audio().path, "ex-pace", null, 30_000L)

        assertTrue(store.interrupted().isEmpty())
    }

    @Test
    fun anAnalysisLeftByAKilledProcessIsOfferedWithItsExercise() = runTest(dispatcher) {
        process().markStarted(audio().path, "story-telling", "story-1", 30_000L)

        val offered = process().interrupted().single()

        assertEquals("rec_1.encwav", offered.audioFileName)
        assertEquals("story-telling", offered.exerciseId)
        assertEquals("story-1", offered.storyId)
        assertEquals(30_000L, offered.durationMs)
    }

    @Test
    fun aFinishedAnalysisLeavesNothingToOffer() = runTest(dispatcher) {
        val first = process()
        val path = audio().path
        first.markStarted(path, "ex", null, 1_000L)
        first.markFinished(path)

        assertTrue(process().interrupted().isEmpty())
    }

    @Test
    fun oneSavedBeforeItsMarkerWentIsNotOfferedAndItsMarkerIsRemoved() = runTest(dispatcher) {
        val path = audio().path
        process().markStarted(path, "ex", null, 1_000L)
        recordings.saveRecording(RecordingItem("r1", path, 1_000L), listOf(AsrWord("hi", 0, 100)), speechReport(1.0), "asr", null)

        assertTrue(process().interrupted().isEmpty())
        assertTrue(folder.root.listFiles()!!.none { it.name.endsWith(PendingAnalysisStore.MARKER_SUFFIX) })
    }

    @Test
    fun discardingDeletesTheRecordingAndItsMarker() = runTest(dispatcher) {
        val file = audio()
        process().markStarted(file.path, "ex", null, 1_000L)
        val later = process()
        val take = later.interrupted().single()

        later.discard(take)

        assertFalse(file.exists())
        assertTrue(later.interrupted().isEmpty())
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test
    fun anUnreadableMarkerIsRemovedAndNothingIsOffered() = runTest(dispatcher) {
        audio()
        File(folder.root, "rec_1.encwav" + PendingAnalysisStore.MARKER_SUFFIX).writeText("not json")

        assertTrue(process().interrupted().isEmpty())
        assertEquals(listOf("rec_1.encwav"), folder.root.listFiles()!!.map { it.name })
    }

    @Test
    fun deletingUnsavedTakesLeavesSavedRecordingsAndTakesBeingAnalysed() = runTest(dispatcher) {
        val saved = audio("saved.encwav")
        val orphan = audio("orphan.encwav")
        val stopped = audio("stopped.encwav")
        val running = audio("running.encwav")
        recordings.saveRecording(RecordingItem("r1", saved.path, 1_000L), listOf(AsrWord("hi", 0, 100)), speechReport(1.0), "asr", null)
        val store = process()
        store.markStopped(stopped.path, "ex", null, 1_000L)
        store.markStarted(running.path, "ex", null, 1_000L)

        val removed = store.deleteUnsavedTakes()

        assertEquals(2, removed) // orphan and stopped; their markers go with them
        assertTrue(saved.exists())
        assertTrue(running.exists())
        assertFalse(orphan.exists())
        assertFalse(stopped.exists())
        assertEquals(setOf("saved.encwav", "running.encwav", "running.encwav" + PendingAnalysisStore.MARKER_SUFFIX), folder.root.listFiles()!!.map { it.name }.toSet())
    }
}
