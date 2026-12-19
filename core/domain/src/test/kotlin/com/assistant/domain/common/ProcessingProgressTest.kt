package com.assistant.domain.common

import com.assistant.domain.common.ProcessingStage.CHECKING_FEEDBACK
import com.assistant.domain.common.ProcessingStage.FINDING_SPEECH
import com.assistant.domain.common.ProcessingStage.LOADING_MODEL
import com.assistant.domain.common.ProcessingStage.MEASURING
import com.assistant.domain.common.ProcessingStage.READING_AUDIO
import com.assistant.domain.common.ProcessingStage.SAVING_FEEDBACK
import com.assistant.domain.common.ProcessingStage.SAVING_REPORT
import com.assistant.domain.common.ProcessingStage.TIMING_WORDS
import com.assistant.domain.common.ProcessingStage.TRANSCRIBING
import com.assistant.domain.common.ProcessingStage.WRITING_FEEDBACK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessingProgressTest {

    private val speech = ProcessingProgress.of(ProcessingProgress.SPEECH_ANALYSIS)
    private val feedback = ProcessingProgress.of(ProcessingProgress.AI_FEEDBACK)

    private fun ProcessingProgress.statuses() = stages.map { it.status }

    @Test
    fun aNewRunHasEveryStageWaiting() {
        assertTrue(speech.stages.all { it.status == StageStatus.WAITING })
        assertNull(speech.current)
        assertFalse(speech.isFinished)
        assertEquals(1, speech.attempt)
    }

    @Test
    fun startingAStageFinishesTheOneBeforeIt() {
        val progress = speech.start(READING_AUDIO).start(FINDING_SPEECH)

        assertEquals(StageStatus.DONE, progress.statusOf(READING_AUDIO))
        assertEquals(StageStatus.RUNNING, progress.statusOf(FINDING_SPEECH))
        assertEquals(FINDING_SPEECH, progress.current)
        assertEquals(StageStatus.WAITING, progress.statusOf(TRANSCRIBING))
    }

    @Test
    fun aStageThatNeverStartedWasSkipped() {
        // No speech-timing model: the pipeline goes from transcribing straight to measuring.
        val progress = speech.start(READING_AUDIO).start(FINDING_SPEECH).start(TRANSCRIBING).start(MEASURING)

        assertEquals(StageStatus.DONE, progress.statusOf(TRANSCRIBING))
        assertEquals(StageStatus.SKIPPED, progress.statusOf(TIMING_WORDS))
        assertEquals(StageStatus.RUNNING, progress.statusOf(MEASURING))
    }

    @Test
    fun completingFinishesTheRunningStageAndSkipsTheRest() {
        val progress = speech.start(READING_AUDIO).start(SAVING_REPORT).complete()

        assertTrue(progress.isFinished)
        assertEquals(StageStatus.DONE, progress.statusOf(READING_AUDIO))
        assertEquals(StageStatus.SKIPPED, progress.statusOf(TRANSCRIBING))
        assertEquals(StageStatus.DONE, progress.statusOf(SAVING_REPORT))
        assertNull(progress.current)
    }

    @Test
    fun failingNamesTheStageThatWasRunning() {
        val progress = feedback.start(LOADING_MODEL).start(WRITING_FEEDBACK).start(CHECKING_FEEDBACK).fail()

        assertEquals(CHECKING_FEEDBACK, progress.failedStage)
        assertEquals(
            listOf(StageStatus.DONE, StageStatus.DONE, StageStatus.FAILED, StageStatus.WAITING),
            progress.statuses()
        )
        assertNull(progress.current)
        assertFalse(progress.isFinished)
    }

    @Test
    fun failingBeforeAnythingStartedNamesTheFirstStage() {
        assertEquals(LOADING_MODEL, feedback.fail().failedStage)
    }

    @Test
    fun writingFeedbackAgainAfterFailedChecksIsASecondAttempt() {
        val checking = feedback.start(LOADING_MODEL).start(WRITING_FEEDBACK).start(CHECKING_FEEDBACK)

        val retry = checking.start(WRITING_FEEDBACK)

        assertEquals(2, retry.attempt)
        assertEquals(
            listOf(StageStatus.DONE, StageStatus.RUNNING, StageStatus.WAITING, StageStatus.WAITING),
            retry.statuses()
        )
        val done = retry.start(CHECKING_FEEDBACK).start(SAVING_FEEDBACK).complete()
        assertTrue(done.isFinished)
        assertEquals(2, done.attempt)
    }

    @Test
    fun startingTheRunningStageAgainChangesNothing() {
        val writing = feedback.start(LOADING_MODEL).start(WRITING_FEEDBACK)
        assertSame(writing, writing.start(WRITING_FEEDBACK))
    }

    @Test
    fun aStageOutsideThePlanIsIgnored() {
        assertSame(feedback, feedback.start(TRANSCRIBING))
    }
}
