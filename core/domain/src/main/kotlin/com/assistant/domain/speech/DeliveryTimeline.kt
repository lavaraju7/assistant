package com.assistant.domain.speech

import com.assistant.domain.speech.metrics.DisfluencyItem
import com.assistant.domain.speech.metrics.DisfluencyType
import com.assistant.domain.speech.metrics.PauseClassification
import com.assistant.domain.speech.metrics.PauseEvent

/** One transcript word on the replay axis; [isFiller] marks it for highlighting (DR3). */
data class TimelineWord(val index: Int, val text: String, val startMs: Long, val endMs: Long, val isFiller: Boolean)

/** A pause band on the waveform (DR3). */
data class TimelinePause(val startMs: Long, val endMs: Long, val classification: PauseClassification)

/**
 * Words, pauses and fillers of one recording on a single millisecond axis, for delivery replay
 * (P2.1 Task 5, SPEC section 11, ARCHITECTURE.md section 8.2).
 *
 * Input times come from the stored transcript and speech report; they may be estimates
 * ([wordTimingEstimated], DR4), so nothing here claims more precision than the input has.
 */
class DeliveryTimeline private constructor(
    val durationMs: Long,
    val words: List<TimelineWord>,
    val pauses: List<TimelinePause>,
    val wordTimingEstimated: Boolean,
    /** Likely filled pauses heard in the sound (P2.2, SPEC AS3), as start–end in ms. */
    val soundFillers: List<LongRange> = emptyList(),
    /** Share of words timed by the speech-timing model (AS1); null when it was not used. */
    val alignedWordShare: Double? = null,
    /** Times (ms) at which a live coach nudge was shown while recording (P2.3, LC7). */
    val liveNudgeTimes: List<Long> = emptyList()
) {

    /**
     * The word being spoken at [positionMs]: the last word that has started by then, kept
     * through the gap after it, or null before the first word and inside a pause band.
     */
    fun activeWordIndex(positionMs: Long): Int? {
        if (pauses.any { positionMs >= it.startMs && positionMs < it.endMs }) return null
        var lo = 0
        var hi = words.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (words[mid].startMs <= positionMs) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return if (found >= 0) found else null
    }

    /** Fraction of the recording at [positionMs], 0–1, for drawing the playhead and markers. */
    fun fraction(positionMs: Long): Float =
        if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    companion object {
        fun build(
            durationMs: Long,
            words: List<AsrWord>,
            pauses: List<PauseEvent>,
            disfluencies: List<DisfluencyItem>,
            wordTimingEstimated: Boolean,
            possibleFillers: List<com.assistant.domain.speech.metrics.PossibleFiller> = emptyList(),
            alignedWordShare: Double? = null,
            liveNudges: List<com.assistant.domain.speech.live.LiveNudge> = emptyList()
        ): DeliveryTimeline {
            val fillerSpans = disfluencies
                .filter { it.type == DisfluencyType.FILLER_UNAMBIGUOUS || it.type == DisfluencyType.FILLER_CONTEXT_DEPENDENT }
                .map { it.startMs until maxOf(it.endMs, it.startMs + 1) }

            val sorted = words
                .filter { it.word.isNotBlank() }
                .sortedBy { it.startMs }
            val timelineWords = sorted.mapIndexed { i, w ->
                val start = w.startMs.coerceIn(0, durationMs)
                TimelineWord(
                    index = i,
                    text = w.word.trim(),
                    startMs = start,
                    endMs = w.endMs.coerceIn(start, durationMs),
                    isFiller = fillerSpans.any { span -> w.startMs in span }
                )
            }

            val timelinePauses = pauses
                .map { TimelinePause(it.startMs.coerceIn(0, durationMs), it.endMs.coerceIn(0, durationMs), it.classification) }
                .filter { it.endMs > it.startMs }
                .sortedBy { it.startMs }

            val soundFillers = possibleFillers
                .map { it.startMs.coerceIn(0, durationMs)..it.endMs.coerceIn(0, durationMs) }
                .filter { it.last > it.first }
                .sortedBy { it.first }
            return DeliveryTimeline(
                maxOf(durationMs, 0), timelineWords, timelinePauses, wordTimingEstimated, soundFillers, alignedWordShare,
                liveNudges.map { it.atMs.coerceIn(0, maxOf(durationMs, 0)) }.sorted()
            )
        }
    }
}
