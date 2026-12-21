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
import com.assistant.domain.model.isSatisfiedBy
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
    val progress: ActivityProgress = ActivityProgress(ActivityStatus.NEW, null),
    /** Why it is offered, as its tag shows it (DESIGN-SPEC.md 6.2). */
    val kind: com.assistant.ui.components.PracticeKind =
        com.assistant.ui.components.PracticeKind.of(progress.status, recommendation.reason)
) {
    val canStart: Boolean get() = missingRoles.isEmpty()
}

data class RecommendationsUiState(
    val filter: ActivityFilter = ActivityFilter(),
    /** All rows, best first; the first is what Home recommends for the same data. */
    val allRows: List<DrillRow> = emptyList(),
    /** The time the statuses were worked out at. */
    val nowMs: Long = 0L,
    val isLoading: Boolean = true,
    /** Whether each kind of model is installed; the list shows one status chip when either is missing. True until known, so it does not flash. */
    val hasChatModel: Boolean = true,
    val hasSpeechModel: Boolean = true
) {
    val modelsMissing: Boolean get() = !hasChatModel || !hasSpeechModel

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
        modelRepository?.let { models ->
            viewModelScope.launch {
                models.getInstalledModels().collect { installedModels ->
                    val installed = installedModels.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet()
                    _uiState.update {
                        it.copy(hasChatModel = ModelRole.CHAT.isSatisfiedBy(installed), hasSpeechModel = ModelRole.ASR.isSatisfiedBy(installed))
                    }
                }
            }
        }
        viewModelScope.launch {
            DrillRows.observe(learningRepository, sessionRepository, modelRepository, learningPreferencesRepository) { clock() }
                .collect { list ->
                    _uiState.update { it.copy(allRows = list.rows, nowMs = list.nowMs, isLoading = false) }
                }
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
