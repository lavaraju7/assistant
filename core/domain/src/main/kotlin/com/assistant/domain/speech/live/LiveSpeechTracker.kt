package com.assistant.domain.speech.live

import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.metrics.FilledPauseDetector

/**
 * What the live coach knows at one moment. Episode start times identify each silence, speaking
 * run, filled pause and fast stretch, so one episode is nudged at most once.
 */
data class LiveSpeechState(
    val nowMs: Long,
    val speechStarted: Boolean,
    val silenceStartMs: Long?,
    val runStartMs: Long?,
    val latestPossibleFillerEndMs: Long?,
    val syllableRate: Double?
) {
    val silenceMs: Long get() = silenceStartMs?.let { nowMs - it } ?: 0L
    val runMs: Long get() = runStartMs?.let { nowMs - it } ?: 0L
}

/**
 * Folds live 10 ms frames into a [LiveSpeechState] (P2.3 Task 2).
 *
 * Silence is counted only after speech has started (the user may read the question first). A
 * speaking run ends at any frame the VAD marks as not speech; the VAD only drops its flag after
 * a 250 ms gap, which is the pause threshold (ARCHITECTURE 8.1). Possible filled pauses use the
 * P2.2 detector on the last [fillerWindowMs] of frames.
 */
class LiveSpeechTracker(
    private val fillerWindowMs: Long = 2_000L,
    private val detector: FilledPauseDetector = FilledPauseDetector()
) {
    private val syllables = SyllableRateEstimator()
    private val recent = ArrayDeque<AcousticFrame>()

    private var nowMs = 0L
    private var speechStarted = false
    private var silenceStartMs: Long? = null
    private var runStartMs: Long? = null
    private var latestFillerEndMs: Long? = null

    fun accept(frames: List<AcousticFrame>): LiveSpeechState {
        for (frame in frames) acceptOne(frame)
        if (frames.isNotEmpty()) detectFiller()
        return state()
    }

    fun state() = LiveSpeechState(
        nowMs = nowMs,
        speechStarted = speechStarted,
        silenceStartMs = silenceStartMs,
        runStartMs = runStartMs,
        latestPossibleFillerEndMs = latestFillerEndMs,
        syllableRate = syllables.rate()
    )

    private fun acceptOne(frame: AcousticFrame) {
        nowMs = frame.timeMs + HOP_MS
        syllables.accept(frame)
        recent.addLast(frame)
        while (recent.isNotEmpty() && recent.first().timeMs < nowMs - fillerWindowMs) recent.removeFirst()

        if (frame.inSpeech) {
            speechStarted = true
            silenceStartMs = null
            if (runStartMs == null) runStartMs = frame.timeMs
        } else {
            runStartMs = null
            if (speechStarted && silenceStartMs == null) silenceStartMs = frame.timeMs
        }
    }

    private fun detectFiller() {
        if (recent.isEmpty()) return
        val origin = recent.first().timeMs
        val speech = recent.filter { it.inSpeech }.map {
            SpeechSegment(it.timeMs - origin, it.timeMs - origin + HOP_MS, isSpeech = true)
        }
        val found = detector.detect(
            pitchFrames = recent.map { it.pitch },
            dbfsFrames = recent.map { it.dbfs },
            speechSegments = speech,
            words = emptyList(),
            wordTimesMeasured = false,
            textFillers = emptyList()
        )
        // A run touching the window's end may still be growing, and one touching its start may
        // have begun earlier (so be longer than a filler); only fully seen runs count.
        val windowEnd = nowMs - origin
        found.filter { it.startMs > 0 && it.endMs < windowEnd }
            .maxOfOrNull { it.endMs + origin }
            ?.let { end -> if (end > (latestFillerEndMs ?: Long.MIN_VALUE)) latestFillerEndMs = end }
    }

    private companion object {
        const val HOP_MS = 10L
    }
}
