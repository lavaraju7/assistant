package com.assistant.domain.interview

/**
 * Difficulty adaptation (F7.7), a pure rule with no model or storage (PRAGMA_FINDINGS S2): one step
 * up after two consecutive content bands of 4+, one step down after two consecutive bands of 2 or
 * less.
 */
object DifficultyAdaptation {

    fun afterContentBand(state: InterviewState, band: Int): InterviewState {
        val isHigh = band >= 4
        val isLow = band <= 2

        var consecutiveHigh = if (isHigh) state.consecutiveHighBands + 1 else 0
        var consecutiveLow = if (isLow) state.consecutiveLowBands + 1 else 0
        var difficulty = state.difficulty

        if (consecutiveHigh >= 2) {
            difficulty = stepUp(difficulty)
            consecutiveHigh = 0
        } else if (consecutiveLow >= 2) {
            difficulty = stepDown(difficulty)
            consecutiveLow = 0
        }

        return state.copy(
            difficulty = difficulty,
            consecutiveHighBands = consecutiveHigh,
            consecutiveLowBands = consecutiveLow
        )
    }


    private fun stepUp(difficulty: InterviewDifficulty): InterviewDifficulty = when (difficulty) {
        InterviewDifficulty.EASY -> InterviewDifficulty.MEDIUM
        InterviewDifficulty.MEDIUM -> InterviewDifficulty.HARD
        InterviewDifficulty.HARD -> InterviewDifficulty.HARD
    }

    private fun stepDown(difficulty: InterviewDifficulty): InterviewDifficulty = when (difficulty) {
        InterviewDifficulty.HARD -> InterviewDifficulty.MEDIUM
        InterviewDifficulty.MEDIUM -> InterviewDifficulty.EASY
        InterviewDifficulty.EASY -> InterviewDifficulty.EASY
    }
}
