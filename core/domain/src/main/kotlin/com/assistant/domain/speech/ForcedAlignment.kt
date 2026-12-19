package com.assistant.domain.speech

import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel

/** One labelled span of a forced alignment, in milliseconds from the start of the recording. */
data class AlignedInterval(val text: String, val startMs: Long, val endMs: Long)

/** Word and phone tiers of one aligned chunk. Empty when alignment failed. */
data class ForcedAlignment(val words: List<AlignedInterval>, val phones: List<AlignedInterval>) {
    companion object {
        val EMPTY = ForcedAlignment(emptyList(), emptyList())
    }
}

/**
 * Forced alignment of a known transcript to audio (P2.2 Task 4, decision 47): the optional
 * speech-timing model (role `ASR_ALIGNER`). Never loaded while the recogniser is.
 */
interface ForcedAlignmentEngine {
    val isLoaded: Boolean
    suspend fun load(model: InstalledModel): LoadResult

    /** Aligns [transcript] to [pcm] (16 kHz mono); times are shifted by [offsetMs]. */
    suspend fun align(pcm: ShortArray, offsetMs: Long, transcript: String): ForcedAlignment
    suspend fun unload()
}

/** Whisper's words with the best times available, and how many came from the aligner. */
data class AlignedTranscript(val words: List<AsrWord>, val modelTimedCount: Int) {
    val modelTimedShare: Double get() = if (words.isEmpty()) 0.0 else modelTimedCount.toDouble() / words.size
}

/**
 * Puts the aligner's word times onto the recogniser's words (P2.2 Task 4, SPEC AS1).
 *
 * The two word lists differ in case, punctuation and in words the aligner could not place
 * (out of its dictionary). Words are matched in order by their normalised text (longest common
 * subsequence). A matched word takes the aligner's times; an unmatched run is spread evenly
 * between its matched neighbours, so times stay in order. The words' text is never changed:
 * the transcript shown is always the recogniser's.
 */
object TranscriptAligner {

    /**
     * Share of aligned words from which a recording's timing counts as measured rather than
     * estimated (report `wordTimingEstimated` false, pace and pause confidence not capped).
     */
    const val MEASURED_SHARE = 0.9

    fun normalize(text: String): String = text.lowercase().filter { it.isLetterOrDigit() || it == '\'' }

    fun apply(words: List<AsrWord>, alignment: List<AlignedInterval>): AlignedTranscript {
        val tier = alignment.filter { normalize(it.text).isNotEmpty() }
        if (words.isEmpty() || tier.isEmpty()) return AlignedTranscript(words, 0)

        val a = words.map { normalize(it.word) }
        val b = tier.map { normalize(it.text) }
        val matchFor = lcsMatches(a, b)

        val result = words.toMutableList()
        var matched = 0
        for (i in words.indices) {
            val j = matchFor[i] ?: continue
            result[i] = words[i].copy(startMs = tier[j].startMs, endMs = maxOf(tier[j].endMs, tier[j].startMs))
            matched++
        }
        if (matched == 0) return AlignedTranscript(words, 0)

        // Spread each unmatched run between the matched words around it.
        var i = 0
        while (i < words.size) {
            if (matchFor[i] != null) { i++; continue }
            val runStart = i
            while (i < words.size && matchFor[i] == null) i++
            val runEnd = i // exclusive
            val from = if (runStart > 0) result[runStart - 1].endMs else minOf(words[runStart].startMs, result[runEnd].startMs)
            val to = if (runEnd < words.size) result[runEnd].startMs else maxOf(words[runEnd - 1].endMs, from)
            val span = maxOf(to - from, 0L)
            val n = runEnd - runStart
            for (k in 0 until n) {
                val s = from + span * k / n
                val e = from + span * (k + 1) / n
                result[runStart + k] = words[runStart + k].copy(startMs = s, endMs = e)
            }
        }
        return AlignedTranscript(result, matched)
    }

    /**
     * For each index of [a], the index of [b] it is paired with, or null: the longest common
     * subsequence of two normalised word lists. Also used by the read-aloud checks (P3.3).
     */
    internal fun lcsMatches(a: List<String>, b: List<String>): Array<Int?> {
        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = arrayOfNulls<Int>(n)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] && dp[i][j] == dp[i + 1][j + 1] + 1 -> { out[i] = j; i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> i++
                else -> j++
            }
        }
        return out
    }
}
