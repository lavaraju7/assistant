package com.assistant.domain.speech.metrics

import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.SpeechSegment
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One run of speech between pauses (SPEC AS4). */
@Serializable
data class BreathGroup(
    val startMs: Long,
    val endMs: Long,
    val wordCount: Int,
    val wordsPerMinute: Double,
    /** At least [BreathGroups.LONG_GROUP_MS]: noted as information, not as a problem. */
    val isLong: Boolean
)

@Serializable
data class BreathGroupMetrics(
    val groups: List<BreathGroup>,
    val meanWords: Double,
    val meanDurationMs: Double,
    val longestDurationMs: Long,
    val longCount: Int
)

/**
 * Breath groups (P2.2 Task 6, SPEC AS4): runs of speech separated by pauses of at least
 * [pauseThresholdMs], the same threshold as the pause metrics (ARCHITECTURE.md 8.1).
 *
 * Group edges come from VAD (about 25 ms accurate in M1), so lengths are measured. Word counts
 * depend on word times: each word belongs to the group holding its midpoint, or the nearest one.
 * With estimated times words can land in the wrong group, so confidence is low then (Hard Rule 5:
 * the confidence says how far to trust it). Fillers in the text are not counted as words.
 */
object BreathGroups {

    const val LONG_GROUP_MS = 10_000L

    fun compute(
        speechSegments: List<SpeechSegment>,
        words: List<AsrWord>,
        textFillers: List<DisfluencyItem>,
        wordTimesMeasured: Boolean,
        isShortSpeech: Boolean,
        pauseThresholdMs: Long = SpeechMetricsCalculator.DEFAULT_PAUSE_THRESHOLD_MS
    ): Measured<BreathGroupMetrics> {
        val spans = mergeSpans(speechSegments, pauseThresholdMs)

        val fillerStarts = textFillers.map { it.startMs }.toSet()
        val counts = IntArray(spans.size)
        if (spans.isNotEmpty()) {
            words.filter { it.word.isNotBlank() && it.startMs !in fillerStarts }.forEach { w ->
                val mid = (w.startMs + w.endMs) / 2
                val inside = spans.indexOfFirst { mid >= it.first && mid < it.second }
                val index = if (inside >= 0) inside else spans.indices.minBy { i ->
                    minOf(abs(mid - spans[i].first), abs(mid - spans[i].second))
                }
                counts[index]++
            }
        }

        val groups = spans.mapIndexed { i, (s, e) ->
            val ms = e - s
            BreathGroup(
                startMs = s,
                endMs = e,
                wordCount = counts[i],
                wordsPerMinute = if (ms > 0) counts[i] * 60_000.0 / ms else 0.0,
                isLong = ms >= LONG_GROUP_MS
            )
        }
        val metrics = BreathGroupMetrics(
            groups = groups,
            meanWords = if (groups.isEmpty()) 0.0 else groups.map { it.wordCount }.average(),
            meanDurationMs = if (groups.isEmpty()) 0.0 else groups.map { (it.endMs - it.startMs).toDouble() }.average(),
            longestDurationMs = groups.maxOfOrNull { it.endMs - it.startMs } ?: 0L,
            longCount = groups.count { it.isLong }
        )

        val limitations = mutableListOf<String>()
        var confidence = MetricConfidence.MEDIUM
        if (!wordTimesMeasured) {
            confidence = MetricConfidence.LOW
            limitations.add("Word times are estimated, so words per group are approximate; group lengths are measured.")
        }
        if (isShortSpeech) {
            confidence = MetricConfidence.LOW
            limitations.add("Speech duration is under 20 seconds; breath groups have reduced confidence.")
        }
        return Measured(metrics, confidence, limitations)
    }

    /** Speech segments joined across gaps shorter than [pauseThresholdMs], in order. */
    private fun mergeSpans(segments: List<SpeechSegment>, pauseThresholdMs: Long): List<Pair<Long, Long>> {
        val spans = mutableListOf<Pair<Long, Long>>()
        segments.filter { it.isSpeech && it.endMs > it.startMs }.sortedBy { it.startMs }.forEach { seg ->
            val last = spans.lastOrNull()
            if (last != null && seg.startMs - last.second < pauseThresholdMs) {
                spans[spans.lastIndex] = last.first to maxOf(last.second, seg.endMs)
            } else {
                spans.add(seg.startMs to seg.endMs)
            }
        }
        return spans
    }
}
