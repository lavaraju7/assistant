package com.assistant.feature.recommendations

import com.assistant.domain.learning.ActivityProgressRules
import com.assistant.domain.learning.ActivityRanker
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.adaptive.ContextWeaknesses
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.SessionRepository
import com.assistant.ui.components.PracticeKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** Every drill with its row details, best first, and the time the statuses were worked out at. */
data class DrillList(val rows: List<DrillRow>, val nowMs: Long)

/**
 * The drills list shared by Recommended drills and the Practice tab (DESIGN-SPEC.md 6.2): the same
 * ranking as Home (`ActivityRanker`), each row tagged with why it is offered.
 */
object DrillRows {

    /** Watches the stored data and rebuilds the list when it changes. */
    fun observe(
        learningRepository: LearningRepository,
        sessionRepository: SessionRepository?,
        modelRepository: ModelRepository?,
        learningPreferencesRepository: LearningPreferencesRepository?,
        clock: () -> Long
    ): Flow<DrillList> {
        val learning = combine(
            learningRepository.getSkillsFlow(),
            learningRepository.getReviewCardsFlow(),
            learningRepository.getExerciseAttemptsFlow()
        ) { skills, cards, attempts -> Triple(skills, cards, attempts) }

        return combine(
            learning,
            sessionRepository?.getAllSessions() ?: flowOf(emptyList()),
            modelRepository?.getInstalledModels() ?: flowOf(emptyList()),
            learningPreferencesRepository?.observe() ?: flowOf(null)
        ) { (skills, cards, attempts), sessions, models, preferences ->
            val installed = models.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet()
            val input = RankingInput(
                preferences = preferences ?: LearningPreferences.DEFAULT,
                activities = PracticeActivityCatalog.ALL,
                skills = skills,
                reviewCards = cards,
                exerciseAttempts = attempts,
                sessions = sessions,
                installedRoles = installed,
                nowMs = clock(),
                contextWeaknesses = ContextWeaknesses.from(skills, learningRepository.getAllObservations(), sessions)
            )
            // Home's pick first (it applies starting points and model availability), then the rest.
            val top = (ActivityRanker.recommend(input) as? RecommendationResult.Recommended)?.recommendation
            val ordered = listOfNotNull(top) + ActivityRanker.rank(input).filter { it.activity.id != top?.activity?.id }
            val rows = ordered.mapIndexed { index, rec ->
                val progress = ActivityProgressRules.of(rec.activity, attempts, cards, sessions, input.nowMs)
                DrillRow(
                    recommendation = rec,
                    missingRoles = rec.activity.missingRoles(installed),
                    progress = progress,
                    kind = kindOf(progress.status, rec.reason, isTopPick = top != null && index == 0)
                )
            }
            DrillList(order(rows, hasTopPick = top != null), input.nowMs)
        }
    }

    /**
     * The tag for a drill. Home's pick is what the app recommends today, so a pick the ranker made
     * for variety alone is still "Recommended"; a due review stays "Revision due".
     */
    fun kindOf(
        status: com.assistant.domain.learning.ActivityStatus?,
        reason: com.assistant.domain.learning.RecommendationReason?,
        isTopPick: Boolean
    ): PracticeKind {
        val kind = PracticeKind.of(status, reason)
        return if (isTopPick && kind == PracticeKind.Optional) PracticeKind.Recommended else kind
    }

    /**
     * Home's pick stays first; the rest go recommended, then revision due, then optional, each
     * group keeping the ranker's order.
     */
    fun order(rows: List<DrillRow>, hasTopPick: Boolean): List<DrillRow> {
        if (rows.isEmpty()) return rows
        val head = if (hasTopPick) listOf(rows.first()) else emptyList()
        val rest = if (hasTopPick) rows.drop(1) else rows
        return head + rest.sortedBy { groupOf(it.kind) }
    }

    private fun groupOf(kind: PracticeKind): Int = when (kind) {
        PracticeKind.Baseline -> 0
        PracticeKind.Recommended -> 1
        is PracticeKind.RevisionDue -> 2
        PracticeKind.Optional -> 3
    }
}
