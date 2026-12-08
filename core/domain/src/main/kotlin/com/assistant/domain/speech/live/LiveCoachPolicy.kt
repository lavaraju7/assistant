package com.assistant.domain.speech.live

import kotlinx.serialization.Serializable

/** The four live nudges (SPEC LC2). Each describes a measurement, never the speaker (LC8). */
@Serializable
enum class LiveNudgeType { LONG_SILENCE, LONG_RUN, POSSIBLE_FILLER, FASTER_THAN_USUAL }

/** A nudge shown at [atMs] into the recording; kept with the report and marked in replay (LC7). */
@Serializable
data class LiveNudge(val atMs: Long, val type: LiveNudgeType)

/** How much the live coach may interrupt (SPEC LC5, decision 52). */
enum class LiveCoachLevel(val minGapMs: Long, val maxPerRecording: Int) {
    OFF(Long.MAX_VALUE, 0),
    GENTLE(30_000L, 4),
    ACTIVE(15_000L, 8)
}

/** Rule thresholds (decision 50). First guesses, to be tuned at the device check. */
data class LiveCoachThresholds(
    val silenceMs: Long = 4_000L,
    val runMs: Long = 20_000L,
    val fastForMs: Long = 10_000L,
    val quietStartMs: Long = 10_000L,
    val sameTypeGapMs: Long = 60_000L
)

/**
 * Decides when to nudge (P2.3 Task 4, SPEC LC1–LC4). Fed one [LiveSpeechState] after every
 * recorder chunk; returns at most one nudge. Each silence, run, filled pause or fast stretch is
 * nudged at most once, and the limits of [level] always hold, however long the recording.
 *
 * "Faster than usual" needs [personalRateThreshold] from the user's own recordings; without it
 * that rule is off (LC4).
 */
class LiveCoachPolicy(
    private val level: LiveCoachLevel,
    private val personalRateThreshold: Double?,
    private val thresholds: LiveCoachThresholds = LiveCoachThresholds()
) {
    private val shown = mutableListOf<LiveNudge>()
    private val lastByType = mutableMapOf<LiveNudgeType, Long>()
    private var nudgedSilenceStart: Long? = null
    private var nudgedRunStart: Long? = null
    private var nudgedFillerEnd: Long? = null
    private var fastSinceMs: Long? = null
    private var nudgedFastSince: Long? = null

    /** Every nudge returned so far, in order. */
    val nudges: List<LiveNudge> get() = shown.toList()

    fun evaluate(state: LiveSpeechState): LiveNudge? {
        trackFast(state)
        if (level == LiveCoachLevel.OFF || shown.size >= level.maxPerRecording) return null
        if (state.nowMs < thresholds.quietStartMs) return null
        val last = shown.lastOrNull()
        if (last != null && state.nowMs - last.atMs < level.minGapMs) return null

        val type = candidate(state) ?: return null
        val lastSame = lastByType[type]
        if (lastSame != null && state.nowMs - lastSame < thresholds.sameTypeGapMs) return null

        when (type) {
            LiveNudgeType.LONG_SILENCE -> nudgedSilenceStart = state.silenceStartMs
            LiveNudgeType.LONG_RUN -> nudgedRunStart = state.runStartMs
            LiveNudgeType.POSSIBLE_FILLER -> nudgedFillerEnd = state.latestPossibleFillerEndMs
            LiveNudgeType.FASTER_THAN_USUAL -> nudgedFastSince = fastSinceMs
        }
        return LiveNudge(state.nowMs, type).also {
            shown += it
            lastByType[type] = it.atMs
        }
    }

    private fun candidate(state: LiveSpeechState): LiveNudgeType? = when {
        state.speechStarted && state.silenceMs >= thresholds.silenceMs &&
            state.silenceStartMs != nudgedSilenceStart -> LiveNudgeType.LONG_SILENCE
        state.runMs >= thresholds.runMs && state.runStartMs != nudgedRunStart -> LiveNudgeType.LONG_RUN
        state.latestPossibleFillerEndMs != null && state.latestPossibleFillerEndMs != nudgedFillerEnd &&
            state.nowMs - state.latestPossibleFillerEndMs <= FRESH_FILLER_MS -> LiveNudgeType.POSSIBLE_FILLER
        fastSinceMs != null && fastSinceMs != nudgedFastSince &&
            state.nowMs - fastSinceMs!! >= thresholds.fastForMs -> LiveNudgeType.FASTER_THAN_USUAL
        else -> null
    }

    private fun trackFast(state: LiveSpeechState) {
        val threshold = personalRateThreshold
        val rate = state.syllableRate
        fastSinceMs = if (threshold != null && rate != null && rate > threshold) fastSinceMs ?: state.nowMs else null
    }

    private companion object {
        /** A filled pause older than this is no longer worth mentioning. */
        const val FRESH_FILLER_MS = 1_500L
    }
}
