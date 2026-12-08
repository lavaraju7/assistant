package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ln

/**
 * A stretch of audio that sounds like a filled pause ("um", "uh") but has no filler word in
 * the transcript. Always low confidence; never counted as a word (SPEC AS3).
 */
@Serializable
data class PossibleFiller(val startMs: Long, val endMs: Long)

/**
 * Acoustic filled-pause detector (P2.2 Task 5, decision 43, risk R1 fallback).
 *
 * Whisper drops "um" and "uh" from its text (M1: 0 % recall), so they are looked for in the
 * sound instead. A filled pause is a held, voiced sound: pitch and loudness stay nearly flat for
 * a quarter of a second or more, while ordinary speech moves its pitch every syllable.
 *
 * A candidate is a run of consecutive 10 ms frames inside VAD speech that are voiced, stay
 * within [maxPitchSemitones] of the run's mean pitch and [maxLoudnessDb] of its mean loudness,
 * and last from [minDurationMs] to [maxDurationMs]. It is dropped if it overlaps a filler the
 * text already shows, or, when word times are measured (aligned), if a recognised word covers
 * more than half of it. With estimated word times the word check is skipped, as estimates
 * cover every moment of speech.
 *
 * It describes sound, not the speaker (F6.9).
 */
class FilledPauseDetector(
    private val hopMs: Long = 10L,
    private val minDurationMs: Long = 250L,
    private val maxDurationMs: Long = 2_000L,
    private val maxPitchSemitones: Double = 1.0,
    private val maxLoudnessDb: Double = 4.0
) {

    fun detect(
        pitchFrames: List<PitchFrame>,
        dbfsFrames: List<Double>,
        speechSegments: List<SpeechSegment>,
        words: List<AsrWord>,
        wordTimesMeasured: Boolean,
        textFillers: List<DisfluencyItem>
    ): List<PossibleFiller> {
        val n = minOf(pitchFrames.size, dbfsFrames.size)
        val speech = speechSegments.filter { it.isSpeech }
        fun inSpeech(t: Long) = speech.any { t >= it.startMs && t < it.endMs }

        val runs = mutableListOf<PossibleFiller>()
        var start = -1
        var sumSemis = 0.0
        var sumDb = 0.0
        var count = 0

        fun close(endFrame: Int) {
            if (start >= 0) {
                val s = start * hopMs
                val e = endFrame * hopMs
                if (e - s in minDurationMs..maxDurationMs) runs += PossibleFiller(s, e)
            }
            start = -1; sumSemis = 0.0; sumDb = 0.0; count = 0
        }

        for (i in 0 until n) {
            val f0 = pitchFrames[i].f0Hz
            val db = dbfsFrames[i]
            val usable = pitchFrames[i].isVoiced && f0 != null && f0 > 0 && inSpeech(i * hopMs)
            if (!usable) { close(i); continue }
            val semis = 12.0 * ln(f0!!) / ln(2.0)
            if (count > 0 && (abs(semis - sumSemis / count) > maxPitchSemitones || abs(db - sumDb / count) > maxLoudnessDb)) {
                close(i)
            }
            if (start < 0) start = i
            sumSemis += semis; sumDb += db; count++
        }
        close(n)

        return runs.filter { run ->
            val len = run.endMs - run.startMs
            val overlapsTextFiller = textFillers.any { it.startMs < run.endMs && it.endMs > run.startMs }
            val coveredByWord = wordTimesMeasured && words.any { w ->
                val overlap = minOf(w.endMs, run.endMs) - maxOf(w.startMs, run.startMs)
                overlap * 2 > len
            }
            !overlapsTextFiller && !coveredByWord
        }
    }
}
