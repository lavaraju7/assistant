package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AlignedInterval
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Speech rhythm measured from the speech-timing model's phone times (P3.3, SPEC.md CC9).
 *
 * Consecutive vowel phones form one vocalic interval, consecutive other phones one consonantal
 * interval; silence, spoken noise and gaps end both. These are the standard interval measures:
 * - [vowelNpvi]: normalised pairwise variability of neighbouring vocalic intervals (nPVI-V).
 *   Higher means long and short vowels alternate more, as in stress-timed speech.
 * - [vowelPercent]: share of the timed speech that is vocalic (%V).
 * - [vowelVarco]: standard deviation of vocalic intervals over their mean, × 100 (VarcoV).
 * - [consonantSdMs]: standard deviation of consonantal intervals in ms (ΔC).
 *
 * The aligner forces the transcript's phones onto the audio, so these describe timing, never
 * which sounds were said. They are a measured value, never a model opinion (hard rule 5).
 */
@Serializable
data class RhythmMetrics(
    val vowelNpvi: Double,
    val vowelPercent: Double,
    val vowelVarco: Double,
    val consonantSdMs: Double,
    val vowelCount: Int
) {
    companion object {
        /** Fewer timed vocalic intervals than this give no rhythm at all. */
        const val MIN_VOWELS = 12

        /** At least this many intervals and [MEDIUM_ALIGNED_SHARE] aligned words give MEDIUM. */
        const val MEDIUM_VOWELS = 40
        const val MEDIUM_ALIGNED_SHARE = 0.9

        /** A gap between phones longer than this ends the current run, like a silence label. */
        const val MAX_GAP_MS = 50L

        private val VOWEL_LETTERS = setOf(
            'a', 'e', 'i', 'o', 'u', 'æ', 'ɐ', 'ɑ', 'ɒ', 'ɔ', 'ə', 'ɚ', 'ɛ', 'ɜ', 'ɝ', 'ɪ',
            'ʉ', 'ʊ', 'ʌ', 'ɵ', 'y', 'ø', 'œ', 'ɨ', 'ɯ', 'ɤ'
        )
        private val PAUSE_LABELS = setOf("sil", "sp", "spn", "<eps>")

        internal fun isVowel(phone: String): Boolean = phone.firstOrNull()?.let { it in VOWEL_LETTERS } == true

        private fun isPause(phone: String): Boolean = phone.isBlank() || phone.trim().lowercase() in PAUSE_LABELS

        /**
         * Rhythm of [phones] (time order), or null when fewer than [MIN_VOWELS] vocalic intervals
         * were timed. [alignedShare] is the report's share of model-timed words.
         */
        fun from(phones: List<AlignedInterval>, alignedShare: Double?): Measured<RhythmMetrics>? {
            val runs = intervalRuns(phones)
            val vowels = runs.flatMap { run -> run.filter { it.vocalic }.map { it.durationMs } }
            if (vowels.size < MIN_VOWELS) return null
            val consonants = runs.flatMap { run -> run.filterNot { it.vocalic }.map { it.durationMs } }

            // Pairs only within a run: a pause between two vowels is not rhythm.
            val pairTerms = runs.flatMap { run ->
                run.filter { it.vocalic }.zipWithNext().mapNotNull { (a, b) ->
                    val mean = (a.durationMs + b.durationMs) / 2.0
                    if (mean > 0) abs(a.durationMs - b.durationMs) / mean else null
                }
            }
            val npvi = if (pairTerms.isEmpty()) 0.0 else 100.0 * pairTerms.average()
            val vocalicTotal = vowels.sum()
            val total = vocalicTotal + consonants.sum()
            val vowelMean = vowels.average()

            val metrics = RhythmMetrics(
                vowelNpvi = npvi,
                vowelPercent = if (total > 0) 100.0 * vocalicTotal / total else 0.0,
                vowelVarco = if (vowelMean > 0) 100.0 * sd(vowels) / vowelMean else 0.0,
                consonantSdMs = if (consonants.size >= 2) sd(consonants) else 0.0,
                vowelCount = vowels.size
            )
            val medium = vowels.size >= MEDIUM_VOWELS && (alignedShare ?: 0.0) >= MEDIUM_ALIGNED_SHARE
            val limitations = buildList {
                add("Timed from the transcript's expected sounds, so it shows rhythm, not which sounds were said.")
                if (!medium) add("Based on a short or partly timed recording.")
            }
            return Measured(metrics, if (medium) MetricConfidence.MEDIUM else MetricConfidence.LOW, limitations)
        }

        private data class Interval(val vocalic: Boolean, val durationMs: Double)

        /** Runs of alternating vocalic and consonantal intervals, split at pauses and gaps. */
        private fun intervalRuns(phones: List<AlignedInterval>): List<List<Interval>> {
            val runs = mutableListOf<List<Interval>>()
            var run = mutableListOf<Interval>()
            var lastEnd: Long? = null
            fun closeRun() {
                if (run.isNotEmpty()) runs += run
                run = mutableListOf()
            }
            for (phone in phones.sortedBy { it.startMs }) {
                val gap = lastEnd?.let { phone.startMs - it } ?: 0L
                if (isPause(phone.text) || gap > MAX_GAP_MS) closeRun()
                if (isPause(phone.text)) {
                    lastEnd = null
                    continue
                }
                val duration = (phone.endMs - phone.startMs).coerceAtLeast(0).toDouble()
                val vocalic = isVowel(phone.text.trim())
                val last = run.lastOrNull()
                if (last != null && last.vocalic == vocalic) {
                    run[run.lastIndex] = last.copy(durationMs = last.durationMs + duration)
                } else {
                    run += Interval(vocalic, duration)
                }
                lastEnd = phone.endMs
            }
            closeRun()
            return runs
        }

        private fun sd(values: List<Double>): Double {
            if (values.size < 2) return 0.0
            val mean = values.average()
            return sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
        }
    }
}
