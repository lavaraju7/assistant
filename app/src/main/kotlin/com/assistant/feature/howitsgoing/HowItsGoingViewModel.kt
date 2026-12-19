package com.assistant.feature.howitsgoing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.attempt.FourWeekMeasure
import com.assistant.domain.attempt.FourWeekResult
import com.assistant.domain.attempt.LoadRecentAttemptsUseCase
import com.assistant.domain.attempt.MeasureTargets
import com.assistant.domain.learning.HowItsGoing
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.PracticeWeek
import com.assistant.domain.learning.RecommendationChoiceRepository
import com.assistant.domain.learning.RecommendationOutcomes
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class HowItsGoingUiState(
    val isLoading: Boolean = true,
    /** The last four weeks, oldest first. */
    val weeks: List<PracticeWeek> = emptyList(),
    val outcomes: RecommendationOutcomes = RecommendationOutcomes(0, 0),
    /** The four-week measure (decision 116); null until loaded. */
    val fourWeek: FourWeekResult? = null,
    /** The title of the exercise the measure is about, when it is measured. */
    val measuredExerciseTitle: String? = null,
    /** From the baseline's weakness plan; null until a baseline is finished. */
    val weaknessesResolved: Int? = null,
    val weaknessesOpen: Int? = null
) {
    val hasAnyPractice: Boolean get() = weeks.any { it.practiceDays > 0 }
}

/**
 * "How it is going" (PLAN.md U6f): what the user did over the last four weeks, from this
 * device only. Counts are counts; whether delivery improved is answered only by
 * [FourWeekMeasure], which says "not enough evidence" until it has it (Hard Rule 6).
 */
@HiltViewModel
class HowItsGoingViewModel @Inject constructor(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository,
    private val choiceRepository: RecommendationChoiceRepository,
    private val loadRecentAttempts: LoadRecentAttemptsUseCase,
    private val loadWeaknessPlan: LoadWeaknessPlanUseCase
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val _uiState = MutableStateFlow(HowItsGoingUiState())
    val uiState: StateFlow<HowItsGoingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                learningRepository.getExerciseAttemptsFlow(),
                sessionRepository.getAllSessions(),
                choiceRepository.observe(),
                learningRepository.getSkillsFlow()
            ) { attempts, sessions, choices, skills -> Inputs(attempts, sessions, choices, skills) }
                .collect { _uiState.value = build(it) }
        }
    }

    private class Inputs(
        val attempts: List<com.assistant.domain.learning.ExerciseAttempt>,
        val sessions: List<com.assistant.domain.session.Session>,
        val choices: List<com.assistant.domain.learning.RecommendationChoice>,
        val skills: List<com.assistant.domain.learning.Skill>
    )

    private suspend fun build(inputs: Inputs): HowItsGoingUiState {
        val now = clock()
        val recent = loadRecentAttempts.load(now - FourWeekMeasure.WINDOW_DAYS * DAY_MS)
        val planState = try {
            loadWeaknessPlan.load(inputs.attempts, inputs.skills, zone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val plan = planState?.plan
        // The user's own targets (decision 119), the same ones the plan used.
        val targets = planState?.targets ?: SpeakingTargets.DEFAULT
        val fourWeek = FourWeekMeasure.of(
            recent, now,
            MeasureTargets(
                pace = targets.paceMinWpm..targets.paceMaxWpm,
                fillersPer100Words = 0.0..targets.fillersMaxPer100Words
            )
        )
        return HowItsGoingUiState(
            isLoading = false,
            weeks = HowItsGoing.practiceWeeks(inputs.sessions, inputs.attempts, now, zone),
            outcomes = HowItsGoing.outcomes(inputs.choices, PracticeActivityCatalog.ALL, inputs.attempts, inputs.sessions, now),
            fourWeek = fourWeek,
            measuredExerciseTitle = (fourWeek as? FourWeekResult.Measured)?.let { m ->
                PracticeActivityCatalog.ALL.firstOrNull { it.exerciseId == m.exerciseId }?.title
            },
            weaknessesResolved = plan?.mastered?.size,
            weaknessesOpen = plan?.let { it.open.size + it.waiting }
        )
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
