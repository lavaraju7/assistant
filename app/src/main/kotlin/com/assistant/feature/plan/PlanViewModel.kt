package com.assistant.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.adaptive.ContextWeaknesses
import com.assistant.domain.learning.adaptive.LearningPlan
import com.assistant.domain.learning.adaptive.LearningPlanner
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class PlanUiState(
    val plan: LearningPlan? = null,
    /** The daily budget: enabled tracks' preferred minutes added up. */
    val dailyMinutes: Int = 0,
    val isLoading: Boolean = true
)

/**
 * "Your plan" (P2.4 Task 10, SPEC AL7): the 7-day plan from [LearningPlanner], rebuilt whenever
 * history, priorities or installed models change. Nothing is stored.
 */
@HiltViewModel
class PlanViewModel @Inject constructor(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository? = null,
    private val modelRepository: ModelRepository? = null,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val _uiState = MutableStateFlow(PlanUiState())
    val uiState: StateFlow<PlanUiState> = _uiState.asStateFlow()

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
            ) { (skills, cards, attempts), sessions, models, saved ->
                val preferences = saved ?: LearningPreferences.DEFAULT
                val input = RankingInput(
                    preferences = preferences,
                    activities = PracticeActivityCatalog.ALL,
                    skills = skills,
                    reviewCards = cards,
                    exerciseAttempts = attempts,
                    sessions = sessions,
                    installedRoles = models.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet(),
                    nowMs = clock(),
                    contextWeaknesses = ContextWeaknesses.from(skills, learningRepository.getAllObservations(), sessions)
                )
                PlanUiState(
                    plan = LearningPlanner.plan(input, zone),
                    dailyMinutes = preferences.tracks.filter { it.enabled }.sumOf { it.preferredMinutes },
                    isLoading = false
                )
            }.collect { _uiState.value = it }
        }
    }
}
