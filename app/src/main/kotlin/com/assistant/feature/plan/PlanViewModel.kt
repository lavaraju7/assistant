package com.assistant.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.ChoiceKind
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.RecommendationChoice
import com.assistant.domain.learning.RecommendationChoiceRepository
import com.assistant.domain.learning.RecommendationChoices
import com.assistant.domain.practice.PracticeActivity
import com.assistant.domain.learning.adaptive.ContextWeaknesses
import com.assistant.domain.learning.adaptive.LearningPlan
import com.assistant.domain.learning.adaptive.LearningPlanner
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.plan.LoadWeaknessPlanUseCase
import com.assistant.domain.plan.PlanSummary
import com.assistant.domain.plan.SinceLastPractice
import com.assistant.domain.plan.WeaknessPlan
import kotlinx.coroutines.CancellationException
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
    /** The daily budget: the enabled areas' preferred minutes, averaged by their shares. */
    val dailyMinutes: Int = 0,
    val isLoading: Boolean = true,
    /** Weakness items from the latest baseline (P3.4); null until a baseline is finished. */
    val weaknessPlan: WeaknessPlan? = null,
    /** True when the weekly review is due (WP7). */
    val reviewDue: Boolean = false,
    /** The "since your last practice" card (WP5); null without a baseline or any practice since. */
    val since: SinceLastPractice? = null,
    /** Minutes chosen for today, or null for the usual budget. Held here only, never saved (WP5). */
    val todayMinutes: Int? = null,
    /** Reviews that are due but not planned for today (PLAN.md U6d). */
    val reviewsWaiting: Int = 0,
    /** Counts for the top of the screen: objectives met, open and waiting, and what moved; null without a baseline. */
    val summary: PlanSummary? = null
) {
    companion object {
        /** The "time today" choices; the usual budget is the fourth. */
        val TIME_CHOICES = listOf(10, 20, 30)
    }
}

/**
 * "Your plan" (P2.4 Task 10, SPEC AL7): the 7-day plan from [LearningPlanner], rebuilt whenever
 * history, priorities or installed models change. Nothing is stored.
 */
@HiltViewModel
class PlanViewModel @Inject constructor(
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository? = null,
    private val modelRepository: ModelRepository? = null,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null,
    private val loadWeaknessPlan: LoadWeaknessPlanUseCase? = null,
    private val choiceRepository: RecommendationChoiceRepository? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val _uiState = MutableStateFlow(PlanUiState())
    val uiState: StateFlow<PlanUiState> = _uiState.asStateFlow()

    private val todayMinutes = MutableStateFlow<Int?>(null)

    /** Skips [activity] today: it leaves today's list and is not offered again today (PLAN.md U6c). */
    fun skipToday(activity: PracticeActivity, item: PlannedItem) = record(activity, ChoiceKind.SKIPPED_IN_PLAN, item.reason)

    /** Moves [activity] from today to tomorrow. */
    fun moveToTomorrow(activity: PracticeActivity, item: PlannedItem) = record(activity, ChoiceKind.MOVED_TO_TOMORROW, item.reason)

    /** Remembers that the user started [activity] from the plan (PLAN.md U6b). */
    fun started(activity: PracticeActivity, item: PlannedItem) = record(activity, ChoiceKind.STARTED, item.reason)

    private fun record(activity: PracticeActivity, kind: ChoiceKind, reason: com.assistant.domain.learning.RecommendationReason) {
        val repo = choiceRepository ?: return
        viewModelScope.launch {
            repo.record(
                RecommendationChoice(
                    id = java.util.UUID.randomUUID().toString(),
                    activityId = activity.id,
                    kind = kind,
                    at = clock(),
                    reasonKey = RecommendationChoices.reasonKey(reason)
                )
            )
        }
    }

    /** Plans today for [minutes] (one of [PlanUiState.TIME_CHOICES]), or the usual budget for null. */
    fun selectTodayMinutes(minutes: Int?) {
        todayMinutes.value = minutes
    }

    init {
        viewModelScope.launch {
            val learning = combine(
                learningRepository.getSkillsFlow(),
                learningRepository.getReviewCardsFlow(),
                learningRepository.getExerciseAttemptsFlow()
            ) { skills, cards, attempts -> Triple(skills, cards, attempts) }

            val settings = combine(
                learningPreferencesRepository?.observe() ?: flowOf(null),
                todayMinutes,
                choiceRepository?.observe() ?: flowOf(emptyList())
            ) { saved, minutes, choices -> Triple(saved, minutes, choices) }

            combine(
                learning,
                sessionRepository?.getAllSessions() ?: flowOf(emptyList()),
                modelRepository?.getInstalledModels() ?: flowOf(emptyList()),
                settings
            ) { (skills, cards, attempts), sessions, models, (saved, minutes, choices) ->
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
                val state = try {
                    loadWeaknessPlan?.load(attempts, skills, zone)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                val weakness = state?.plan
                // With open plan items the ranker favours their drills (WP4); without a baseline
                // the plan is exactly the one it always was.
                val ranked = input.copy(planFocus = weakness?.focus().orEmpty())
                val builtPlan = LearningPlanner.plan(ranked, zone, todayMinutes = minutes)
                val sinceCard = if (weakness != null && state.lastPracticeAt != null) {
                    SinceLastPractice(state.lastPracticeAt, state.changes, LearningPlanner.skippedYesterday(ranked, zone))
                } else {
                    null
                }
                PlanUiState(
                    plan = RecommendationChoices.applyToPlan(builtPlan, choices, clock(), zone),
                    dailyMinutes = LearningPlanner.dailyBudget(preferences),
                    isLoading = false,
                    weaknessPlan = weakness,
                    reviewDue = weakness?.reviewDue(clock()) == true,
                    since = sinceCard,
                    todayMinutes = minutes,
                    reviewsWaiting = builtPlan.reviewsWaiting,
                    summary = weakness?.let { PlanSummary.of(it, sinceCard) }
                )
            }.collect { _uiState.value = it }
        }
    }
}
