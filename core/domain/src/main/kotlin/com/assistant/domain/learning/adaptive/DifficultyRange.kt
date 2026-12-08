package com.assistant.domain.learning.adaptive

import com.assistant.domain.interview.InterviewDifficulty

/** One evaluated interview answer at the difficulty it was asked (recorded from P2.4 on). */
data class DifficultyAnswer(val sessionId: String, val difficulty: InterviewDifficulty, val contentMean: Double)

/** Per-difficulty counts and the highest level that holds up (SPEC AL4). An AI judgment. */
data class DifficultyRangeResult(
    val highestHolding: InterviewDifficulty?,
    val byDifficulty: Map<InterviewDifficulty, Stats>
) {
    data class Stats(val answers: Int, val interviews: Int, val meanBand: Double)
}

/**
 * Difficulty range (P2.4 Task 6, decision 58): the highest difficulty at which the user's
 * content bands average at least [HOLD_BAND] over at least [MIN_ANSWERS] answers from at least
 * [MIN_INTERVIEWS] interviews. Describes answers, not the person (Hard Rule 7).
 */
object DifficultyRange {
    const val HOLD_BAND = 3.0
    const val MIN_ANSWERS = 3
    const val MIN_INTERVIEWS = 2

    fun compute(answers: List<DifficultyAnswer>): DifficultyRangeResult {
        val stats = answers.groupBy { it.difficulty }.mapValues { (_, list) ->
            DifficultyRangeResult.Stats(list.size, list.map { it.sessionId }.distinct().size, list.map { it.contentMean }.average())
        }
        val holding = stats.filter { (_, s) -> s.answers >= MIN_ANSWERS && s.interviews >= MIN_INTERVIEWS && s.meanBand >= HOLD_BAND }
            .keys.maxByOrNull { it.ordinal }
        return DifficultyRangeResult(holding, stats)
    }
}
