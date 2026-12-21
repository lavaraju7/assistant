package com.assistant.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.attempt.FourWeekMeasure
import com.assistant.domain.attempt.FourWeekResult
import com.assistant.domain.attempt.LoadRecentAttemptsUseCase
import com.assistant.domain.attempt.MeasureTargets
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.Milestones
import com.assistant.domain.learning.ReachedMilestone
import com.assistant.domain.learning.RecommendationChoice
import com.assistant.domain.learning.RecommendationChoiceRepository
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.WeeklySummaries
import com.assistant.domain.learning.WeeklySummary
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.SpeakingTargets
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.session.Session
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

data class EngagementUiState(
    /** Last week's counts, until the user closes it for this week. */
    val summary: WeeklySummary? = null,
    /** The measured four-week change that goes with the summary (decision 116). */
    val fourWeek: FourWeekResult? = null,
    val measuredExerciseTitle: String? = null,
    /** Milestones reached and not yet shown. */
    val milestones: List<ReachedMilestone> = emptyList()
)

/** Home's weekly summary and milestones (PLAN.md X6). No reminders: nothing runs unless Home is open. */
@HiltViewModel
class EngagementViewModel @Inject constructor(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository,
    private val choiceRepository: RecommendationChoiceRepository,
    private val profileRepository: UserProfileRepository,
    private val loadRecentAttempts: LoadRecentAttemptsUseCase,
    private val loadWeaknessPlan: LoadWeaknessPlanUseCase
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val _uiState = MutableStateFlow(EngagementUiState())
    val uiState: StateFlow<EngagementUiState> = _uiState.asStateFlow()

    private class Inputs(
        val attempts: List<ExerciseAttempt>,
        val sessions: List<Session>,
        val choices: List<RecommendationChoice>,
        val profile: UserProfile?,
        val skills: List<Skill>
    )

    init {
        viewModelScope.launch {
            combine(
                learningRepository.getExerciseAttemptsFlow(),
                sessionRepository.getAllSessions(),
                choiceRepository.observe(),
                profileRepository.getProfileFlow(),
                learningRepository.getSkillsFlow()
            ) { attempts, sessions, choices, profile, skills -> Inputs(attempts, sessions, choices, profile, skills) }
                .collect { _uiState.value = build(it) }
        }
    }

    fun dismissSummary() {
        _uiState.value = _uiState.value.copy(summary = null)
        val week = WeeklySummaries.weekKey(clock(), zone)
        save { ProfilePreferences.withSummaryWeek(it, week) }
    }

    fun dismissMilestones() {
        val names = _uiState.value.milestones.map { it.milestone.name }.toSet()
        _uiState.value = _uiState.value.copy(milestones = emptyList())
        save { ProfilePreferences.withSeenMilestones(it, names) }
    }

    private fun save(change: (String) -> String) {
        viewModelScope.launch {
            profileRepository.updateProfile { current ->
                current.copy(preferencesJson = change(current.preferencesJson), updatedAt = clock())
            }
        }
    }

    private suspend fun build(inputs: Inputs): EngagementUiState {
        val profile = inputs.profile ?: return EngagementUiState()
        val now = clock()
        val planState = try {
            loadWeaknessPlan.load(inputs.attempts, inputs.skills, zone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val seen = ProfilePreferences.seenMilestones(profile.preferencesJson)
        val milestones = Milestones.reached(
            inputs.sessions, inputs.attempts,
            baselineCompletedAt = planState?.plan?.baselineCompletedAt,
            masteredCount = planState?.plan?.mastered?.size ?: 0,
            zone = zone
        ).filterNot { it.milestone.name in seen }

        val summary = if (ProfilePreferences.summaryWeek(profile.preferencesJson) == WeeklySummaries.weekKey(now, zone)) null
        else WeeklySummaries.of(inputs.sessions, inputs.attempts, inputs.choices, PracticeActivityCatalog.ALL, now, zone)
        if (summary == null) return EngagementUiState(milestones = milestones)

        val targets = planState?.targets ?: SpeakingTargets.DEFAULT
        val fourWeek = FourWeekMeasure.of(
            loadRecentAttempts.load(now - FourWeekMeasure.WINDOW_DAYS * DAY_MS), now,
            MeasureTargets(targets.paceMinWpm..targets.paceMaxWpm, 0.0..targets.fillersMaxPer100Words)
        )
        val title = (fourWeek as? FourWeekResult.Measured)?.let { measured ->
            PracticeActivityCatalog.ALL.firstOrNull { it.exerciseId == measured.exerciseId }?.title
        }
        return EngagementUiState(summary, fourWeek, title, milestones)
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
