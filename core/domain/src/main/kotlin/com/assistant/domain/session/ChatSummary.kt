package com.assistant.domain.session

import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.ProblemItem
import com.assistant.domain.evaluation.Takeaways

/**
 * The end-of-chat summary (DESIGN-SPEC.md 6.6). [messages] and [words] are counted; the rest is
 * picked from AI feedback the user already asked for, so no model runs and nothing is inferred.
 */
data class ChatSummary(
    val messages: Int,
    val words: Int,
    val ratedMessages: Int,
    val strengths: List<String>,
    val focus: List<ProblemItem>,
    val exerciseId: String?
)

object ChatSummaries {
    const val MAX_STRENGTHS = 2
    const val MAX_FOCUS = 3

    /** Only the newest rating of each of the user's messages counts; newer messages come first. */
    fun of(turns: List<Turn>, assessments: List<AssessmentRecord>): ChatSummary {
        val mine = turns.filter { it.role == TurnRole.USER }
        val myIds = mine.map { it.id }.toSet()
        val latest = assessments
            .filter { it.turnId in myIds }
            .groupBy { it.turnId }
            .map { (_, ratings) -> ratings.maxBy { it.createdAtMs } }
            .sortedByDescending { it.createdAtMs }
        val takeaways = latest.map { Takeaways.of(it.report) }
        return ChatSummary(
            messages = mine.size,
            words = mine.sumOf { turn -> turn.text.split(Regex("\\s+")).count { it.isNotBlank() } },
            ratedMessages = latest.size,
            strengths = takeaways.flatMap { t -> t.strengths.map { it.point } }.distinct().take(MAX_STRENGTHS),
            focus = takeaways.mapNotNull { it.priority }.distinctBy { it.point }.take(MAX_FOCUS),
            exerciseId = latest.firstNotNullOfOrNull { it.report.exerciseId?.takeIf(String::isNotBlank) }
        )
    }
}
