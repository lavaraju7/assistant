package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import kotlinx.serialization.Serializable
import kotlin.math.ln

/** Pitch of one sentence (SPEC AS5). [rangeSemitones] is null when too little of it is voiced. */
@Serializable
data class SentencePitch(
    val startMs: Long,
    val endMs: Long,
    /** Spread of voiced pitch, 10th to 90th percentile, in semitones. */
    val rangeSemitones: Double?,
    /** The existing final-500 ms intonation label, when one was computed for this sentence. */
    val finalContour: IntonationSlope?
)

/** A stretch of at least [PitchDetail.FLAT_STRETCH_MS] whose pitch moved less than [PitchDetail.FLAT_RANGE_SEMITONES]. */
@Serializable
data class FlatPitchStretch(val startMs: Long, val endMs: Long, val rangeSemitones: Double)

@Serializable
data class PitchDetailMetrics(
    val sentences: List<SentencePitch>,
    val flatStretches: List<FlatPitchStretch>
)

/**
 * Per-sentence pitch range and flat-pitch stretches (P2.2 Task 7, SPEC AS5).
 *
 * Both are measurements of the sound in semitones; they say nothing about the speaker's state
 * (F6.9, Hard Rule 7). Sentences end at terminal punctuation, as in the intonation metric, so
 * their edges depend on word times; flat stretches use only pitch frames inside VAD speech.
 */
object PitchDetail {

    const val FLAT_STRETCH_MS = 5_000L
    const val FLAT_RANGE_SEMITONES = 2.0
    private const val BLOCK_MS = 1_000L
    private const val MIN_VOICED_FRAMES_PER_BLOCK = 10
    private const val MIN_VOICED_FRAMES_PER_SENTENCE = 20

    fun compute(
        words: List<AsrWord>,
        pitchFrames: List<PitchFrame>,
        speechSegments: List<SpeechSegment>,
        intonations: List<SentenceIntonation>,
        wordTimesMeasured: Boolean,
        isShortSpeech: Boolean,
        hopMs: Long = 10L
    ): Measured<PitchDetailMetrics> {
        val speech = speechSegments.filter { it.isSpeech }
        fun semitonesIn(fromMs: Long, toMs: Long): List<Double> {
            val first = (fromMs / hopMs).toInt().coerceAtLeast(0)
            val last = ((toMs + hopMs - 1) / hopMs).toInt().coerceAtMost(pitchFrames.size)
            return (first until last).mapNotNull { i ->
                val t = i * hopMs
                val f0 = pitchFrames[i].f0Hz
                if (pitchFrames[i].isVoiced && f0 != null && f0 > 0 && speech.any { t >= it.startMs && t < it.endMs }) {
                    12.0 * ln(f0) / ln(2.0)
                } else {
                    null
                }
            }
        }

        // Sentences: words up to terminal punctuation.
        val sentences = mutableListOf<SentencePitch>()
        var start: AsrWord? = null
        for (w in words) {
            if (start == null) start = w
            if (w.word.endsWith('.') || w.word.endsWith('?') || w.word.endsWith('!')) {
                val semis = semitonesIn(start.startMs, w.endMs)
                sentences += SentencePitch(
                    startMs = start.startMs,
                    endMs = w.endMs,
                    rangeSemitones = if (semis.size >= MIN_VOICED_FRAMES_PER_SENTENCE) spread(semis) else null,
                    finalContour = intonations.firstOrNull { it.endMs == w.endMs }?.label
                )
                start = null
            }
        }

        val metrics = PitchDetailMetrics(sentences, flatStretches(pitchFrames.size * hopMs) { s, e -> semitonesIn(s, e) })

        val limitations = mutableListOf("Pitch is tracked with YIN; noise and very soft speech can hide it.")
        var confidence = MetricConfidence.MEDIUM
        if (!wordTimesMeasured) {
            confidence = MetricConfidence.LOW
            limitations.add("Word times are estimated, so sentence edges are approximate; flat-pitch stretches do not depend on them.")
        }
        if (isShortSpeech) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech duration is under 20 seconds; pitch detail has reduced confidence.")
        }
        return Measured(metrics, confidence, limitations)
    }

    /**
     * Joins 1 s blocks with enough voiced speech while their combined spread stays under
     * [FLAT_RANGE_SEMITONES]; one block without enough voicing (a short pause) does not break a
     * stretch. Stretches of at least [FLAT_STRETCH_MS] are reported.
     */
    private fun flatStretches(totalMs: Long, semitonesIn: (Long, Long) -> List<Double>): List<FlatPitchStretch> {
        val out = mutableListOf<FlatPitchStretch>()
        var runStart = -1L
        var runEnd = -1L
        var runSemis = mutableListOf<Double>()
        var quietBlocks = 0

        fun close() {
            if (runStart >= 0 && runEnd - runStart >= FLAT_STRETCH_MS) {
                out += FlatPitchStretch(runStart, runEnd, spread(runSemis))
            }
            runStart = -1L; runEnd = -1L; runSemis = mutableListOf(); quietBlocks = 0
        }

        var blockStart = 0L
        while (blockStart < totalMs) {
            val blockEnd = minOf(blockStart + BLOCK_MS, totalMs)
            val semis = semitonesIn(blockStart, blockEnd)
            if (semis.size < MIN_VOICED_FRAMES_PER_BLOCK) {
                quietBlocks++
                if (quietBlocks > 1) close()
            } else {
                quietBlocks = 0
                if (runStart >= 0 && spread(runSemis + semis) >= FLAT_RANGE_SEMITONES) close()
                if (runStart < 0) runStart = blockStart
                runSemis.addAll(semis)
                runEnd = blockEnd
            }
            blockStart = blockEnd
        }
        close()
        return out
    }

    /** 10th to 90th percentile spread. */
    private fun spread(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        fun pct(p: Double) = sorted[((sorted.size - 1) * p).toInt()]
        return pct(0.9) - pct(0.1)
    }
}
