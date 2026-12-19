package com.assistant.feature.recommendations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.ActivityFilter
import com.assistant.domain.learning.ActivityProgress
import com.assistant.domain.learning.ActivityProgressRules
import com.assistant.domain.learning.ActivityRanker
import com.assistant.domain.learning.ActivityStatus
import com.assistant.domain.learning.DurationBand
import com.assistant.domain.practice.Difficulty
import com.assistant.domain.practice.Situation
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.adaptive.ContextWeaknesses
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One row: the ranked activity and the model roles it is missing, if any. */
data class DrillRow(
    val recommendation: ActivityRecommendation,
    val missingRoles: Set<ModelRole>,
    /** New, due for revision or done, and when it was last done (PLAN.md U4b). */
    val progress: ActivityProgress = ActivityProgress(ActivityStatus.NEW, null)
) {
    val canStart: Boolean get() = missingRoles.isEmpty()
}

data class RecommendationsUiState(
    val filter: ActivityFilter = ActivityFilter(),
    /** All rows, best first; the first is what Home recommends for the same data. */
    val allRows: List<DrillRow> = emptyList(),
    /** The time the statuses were worked out at. */
    val nowMs: Long = 0L,
    val isLoading: Boolean = true
) {
    /** The rows the filters leave, in the same order. */
    val rows: List<DrillRow>
        get() = allRows.filter {
            filter.matches(it.recommendation.activity, it.recommendation.area, it.recommendation.estimatedMinutes, it.recommendation.reason)
        }

    /** How many exercises the filters leave, shown beside them. */
    val resultCount: Int get() = rows.size
}

/**
 * Recommended drills (M11 Task 6, SPEC.md S5): the same ranking as Home (`ActivityRanker`), every
 * eligible activity in order. Activities whose model is missing stay listed but cannot start.
 */
@HiltViewModel
class RecommendationsViewModel @Inject constructor(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository? = null,
    private val modelRepository: ModelRepository? = null,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis

    private val _uiState = MutableStateFlow(RecommendationsUiState())
    val uiState: StateFlow<RecommendationsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val learning = combine(
                learningRepository.getSkillsFlow(),
                learningRepository.getReviewCardsFlow(),
                learningRepository.getExerciseAttemptsFlow()
            ) { skills, cards, attempts -> Triple(skills, cards, attempts) }

            combine(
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
                _uiState.value.copy(
                    allRows = ordered.map {
                        DrillRow(
                            it,
                            it.activity.missingRoles(installed),
                            ActivityProgressRules.of(it.activity, attempts, cards, sessions, input.nowMs)
                        )
                    },
                    nowMs = input.nowMs,
                    isLoading = false
                )
            }.collect { loaded -> _uiState.update { loaded.copy(filter = it.filter) } }
        }
    }

    /** Each setter turns its filter off when it is given the value already set. Filters combine. */
    fun toggleArea(area: FocusArea) = update { it.copy(area = if (it.area == area) null else area) }

    fun toggleSituation(situation: Situation) = update { it.copy(situation = if (it.situation == situation) null else situation) }

    fun toggleDifficulty(difficulty: Difficulty) = update { it.copy(difficulty = if (it.difficulty == difficulty) null else difficulty) }

    fun toggleDuration(duration: DurationBand) = update { it.copy(duration = if (it.duration == duration) null else duration) }

    fun toggleRecommendedOnly() = update { it.copy(recommendedOnly = !it.recommendedOnly) }

    fun toggleDueOnly() = update { it.copy(dueOnly = !it.dueOnly) }

    fun clearFilters() = update { it.cleared() }

    private fun update(change: (ActivityFilter) -> ActivityFilter) {
        _uiState.update { it.copy(filter = change(it.filter)) }
    }
}
