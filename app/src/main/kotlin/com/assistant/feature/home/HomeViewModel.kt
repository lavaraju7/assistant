package com.assistant.feature.home

import com.assistant.domain.model.activeModelFor
import com.assistant.domain.common.AppDispatchers
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.baseline.BaselineProgress
import com.assistant.domain.learning.ActivityRanker
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.PracticeStats
import com.assistant.domain.learning.PracticeStatsCalculator
import com.assistant.domain.learning.ProgressAggregator
import com.assistant.domain.learning.ProgressOverview
import com.assistant.domain.learning.RankingInput
import com.assistant.domain.learning.ChoiceKind
import com.assistant.domain.learning.RecommendationChoice
import com.assistant.domain.learning.RecommendationChoiceRepository
import com.assistant.domain.learning.RecommendationChoices
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.practice.PracticeActivity
import kotlinx.coroutines.flow.first
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.adaptive.ContextWeaknesses
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelAvailability
import com.assistant.domain.model.ModelAvailabilityRule
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.isSatisfiedBy
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.session.ResumableSessions
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

enum class Greeting { MORNING, AFTERNOON, EVENING }

/** Home's single state (M10 Task 9, SPEC.md H2–H9). Built only from stored data. */
data class HomeUiState(
    val isLoading: Boolean = true,
    val userName: String = "",
    val greeting: Greeting = Greeting.MORNING,
    /** No learning priorities saved yet: show area setup and a starting point, no charts (H9). */
    val isFirstTime: Boolean = false,
    val modelAvailability: ModelAvailability =
        ModelAvailabilityRule.availability(emptySet(), emptySet(), emptySet()),
    val chatModelName: String? = null,
    val recommendation: RecommendationResult? = null,
    val progress: ProgressOverview? = null,
    val stats: PracticeStats = PracticeStats(0, 0, 0, 0),
    val continueSession: Session? = null,
    /** Where the baseline stands (P3.1), from the stored attempts. */
    val baseline: BaselineProgress = BaselineProgress.from(emptyList()),
    /** Four weeks have passed since the last finished baseline. */
    val baselineRepeatDue: Boolean = false,
    /** Today's planned activities, the first day of the plan (P3.5, HP2); null when none can run. */
    val todayPlan: com.assistant.domain.learning.adaptive.PlanDay? = null,
    /** The weakness plan from the latest baseline (P3.4); null until a baseline is finished (HP3). */
    val weaknessPlan: com.assistant.domain.plan.WeaknessPlan? = null,
    /** Recordings whose analysis the app being killed cut short, newest first (PLAN.md U2d). */
    val interruptedTakes: List<com.assistant.domain.practice.PendingAnalysis> = emptyList(),
    /** The user said "Not today": no suggestion until tomorrow (PLAN.md U6a). */
    val restDay: Boolean = false,
    /** Reviews that are due but not in today's plan, waiting their turn (PLAN.md U6d). */
    val reviewsWaiting: Int = 0,
    /** Tomorrow in the same plan, for Home's upcoming cards and "what next" (DESIGN-SPEC.md 6.1). */
    val tomorrowPlan: com.assistant.domain.learning.adaptive.PlanDay? = null,
    /** Speech recognition and the AI model as the header chip shows them (installed or not). */
    val speechModel: com.assistant.ui.components.ModelState = com.assistant.ui.components.ModelState.MISSING,
    val aiModel: com.assistant.ui.components.ModelState = com.assistant.ui.components.ModelState.MISSING,
    /** Today's planned practice once it is all done (state C); null otherwise. */
    val completion: TodayCompletion? = null
) {
    val stage: HomeStage get() = HomeStages.of(this)

    /** Progress is shown once there is something to show: practice done or a level measured. */
    val showProgress: Boolean
        get() = !isFirstTime && stats.totalSessions > 0
}

private data class LearningData(
    val skills: List<Skill>,
    val cards: List<ReviewCard>,
    val attempts: List<ExerciseAttempt>
)

private data class BaseData(
    val profile: UserProfile?,
    val models: List<InstalledModel>,
    val sessions: List<Session>,
    val preferences: LearningPreferences?
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val modelRepository: ModelRepository,
    private val sessionRepository: SessionRepository,
    private val learningRepository: LearningRepository? = null,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null,
    private val residencyManager: ModelResidencyManager? = null,
    private val loadWeaknessPlan: com.assistant.domain.plan.LoadWeaknessPlanUseCase? = null,
    private val dispatchers: AppDispatchers,
    private val pendingAnalyses: com.assistant.speech.PendingAnalysisStore? = null,
    private val choiceRepository: RecommendationChoiceRepository? = null,
    private val recentAttempts: com.assistant.domain.attempt.LoadRecentAttemptsUseCase? = null,
    private val attemptComparison: com.assistant.domain.attempt.LoadAttemptComparisonUseCase? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val baseFlow = combine(
                profileRepository.getProfileFlow(),
                modelRepository.getInstalledModels(),
                sessionRepository.getAllSessions(),
                learningPreferencesRepository?.observe() ?: flowOf(null)
            ) { profile, models, sessions, preferences -> BaseData(profile, models, sessions, preferences) }

            val learningFlow = learningRepository?.let { repo ->
                combine(repo.getSkillsFlow(), repo.getReviewCardsFlow(), repo.getExerciseAttemptsFlow()) { skills, cards, attempts ->
                    LearningData(skills, cards, attempts)
                }
            } ?: flowOf(LearningData(emptyList(), emptyList(), emptyList()))

            val choicesFlow = choiceRepository?.observe() ?: flowOf(emptyList())

            combine(baseFlow, learningFlow, choicesFlow) { base, learning, choices -> Triple(base, learning, choices) }
                // One recording changes skills, attempts and sessions in a burst; rebuild once per
                // burst, off the main thread (O8).
                .conflate()
                .map { (base, learning, choices) ->
                    // Observations have no stream; they change together with skills, which do.
                    val observations = learningRepository?.getAllObservations().orEmpty()
                    // Open weakness plan items steer the pick (P3.4, WP4); none without a baseline.
                    val weakness = try {
                        loadWeaknessPlan?.load(learning.attempts, learning.skills, zone)?.plan
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    val built = build(base, learning, observations, weakness, choices)
                    built.copy(completion = completionOf(built.todayPlan, base.profile))
                }
                .flowOn(dispatchers.default) // where Home is rebuilt (O8)
                // The interrupted takes are loaded separately and kept across rebuilds.
                .collect { built -> _uiState.update { built.copy(interruptedTakes = it.interruptedTakes) } }
        }
        refreshInterruptedTakes()
    }

    /**
     * Rereads the interrupted takes. Called again each time Home is shown: a take analysed since
     * then has a marker of this process, or none, and is no longer offered.
     */
    fun refreshInterruptedTakes() {
        val store = pendingAnalyses ?: return
        viewModelScope.launch {
            val takes = store.interrupted()
            _uiState.update { it.copy(interruptedTakes = takes) }
        }
    }

    /** Deletes the take: the user chose not to analyse it (they confirmed on screen). */
    fun discardInterruptedTake(take: com.assistant.domain.practice.PendingAnalysis) {
        val store = pendingAnalyses ?: return
        viewModelScope.launch {
            store.discard(take)
            _uiState.update { state -> state.copy(interruptedTakes = state.interruptedTakes - take) }
        }
    }

    private fun build(
        base: BaseData,
        learning: LearningData,
        observations: List<com.assistant.domain.learning.SkillObservation>,
        weakness: com.assistant.domain.plan.WeaknessPlan?,
        choices: List<RecommendationChoice>
    ): HomeUiState {
        val now = clock()
        val baseline = BaselineProgress.from(learning.attempts)
        val preferences = base.preferences ?: LearningPreferences.DEFAULT
        val installed = base.models.filter { it.status == ModelStatus.INSTALLED }
        val installedRoles = installed.map { it.role }.toSet()
        // Snapshot: the residency manager has no stream, so this is read on each recompute.
        val loadedRoles = ModelRole.entries.filter { residencyManager?.isLoaded(it) == true }.toSet()

        val rankingInput = RankingInput(
            preferences = preferences,
            activities = PracticeActivityCatalog.ALL,
            skills = learning.skills,
            reviewCards = learning.cards,
            exerciseAttempts = learning.attempts,
            sessions = base.sessions,
            installedRoles = installedRoles,
            nowMs = now,
            contextWeaknesses = ContextWeaknesses.from(learning.skills, observations, base.sessions),
            planFocus = weakness?.focus().orEmpty()
        )
        // What the user set aside today is not offered again today; "Not today" offers nothing (U6a).
        val setAside = RecommendationChoices.setAsideToday(choices, now, zone)
        val restDay = RecommendationChoices.isRestDay(choices, now, zone)
        val recommendation = ActivityRanker.recommend(
            rankingInput.copy(activities = rankingInput.activities.filter { it.id !in setAside })
        )
        // Today's plan is the first day of the same plan as the Your plan screen (P3.5, HP2).
        val fullPlan = RecommendationChoices.applyToPlan(
            com.assistant.domain.learning.adaptive.LearningPlanner.plan(rankingInput, zone), choices, now, zone
        )
        val todayPlan = fullPlan.days.first().takeIf { it.items.isNotEmpty() }
        val tomorrowPlan = fullPlan.days.getOrNull(1)?.takeIf { it.items.isNotEmpty() }
        val requiredRoles = (recommendation as? RecommendationResult.Recommended)
            ?.recommendation?.requiredModelRoles.orEmpty()

        val chatModel = activeModelFor(ModelRole.CHAT, base.models)
        return HomeUiState(
            isLoading = false,
            userName = base.profile?.name.orEmpty(),
            greeting = greetingAt(now),
            isFirstTime = base.preferences == null,
            modelAvailability = ModelAvailabilityRule.availability(requiredRoles, installedRoles, loadedRoles),
            chatModelName = chatModel?.displayName,
            recommendation = recommendation,
            progress = ProgressAggregator.overview(
                preferences = preferences,
                skills = learning.skills,
                observations = observations,
                sessions = base.sessions,
                exerciseAttempts = learning.attempts,
                activities = PracticeActivityCatalog.ALL
            ),
            stats = PracticeStatsCalculator.stats(base.sessions, learning.attempts, now, zone),
            continueSession = ResumableSessions.mostRecent(base.sessions),
            baseline = baseline,
            baselineRepeatDue = baseline.isRepeatDue(now),
            todayPlan = todayPlan,
            weaknessPlan = weakness,
            restDay = restDay,
            reviewsWaiting = fullPlan.reviewsWaiting,
            tomorrowPlan = tomorrowPlan,
            speechModel = modelState(ModelRole.ASR, installedRoles),
            aiModel = modelState(ModelRole.CHAT, installedRoles)
        )
    }

    private fun modelState(role: ModelRole, installed: Set<ModelRole>) =
        if (role.isSatisfiedBy(installed)) com.assistant.ui.components.ModelState.READY else com.assistant.ui.components.ModelState.MISSING

    /**
     * State C's completion row (DESIGN-SPEC.md 6.1): the last item of a finished day, with today's
     * measured pace and how it moved since the last comparable attempt. Reads only; a failure
     * leaves out the measured part, never the completion.
     */
    private suspend fun completionOf(
        day: com.assistant.domain.learning.adaptive.PlanDay?,
        profile: UserProfile?
    ): TodayCompletion? {
        val done = day?.takeIf { it.isComplete }?.lastDone ?: return null
        val exerciseId = done.activity.exerciseId
        val attempt = try {
            exerciseId?.let { id ->
                val startOfToday = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                recentAttempts?.load(startOfToday)?.filter { it.exerciseId == id }?.maxByOrNull { it.completedAt }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val comparison = try {
            attempt?.let { attemptComparison?.load(it.recordingId) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val targets = profile?.preferencesJson?.let(com.assistant.domain.profile.ProfilePreferences::speakingTargets)
            ?: com.assistant.domain.profile.SpeakingTargets.DEFAULT
        return TodayCompletion(
            activity = done.activity,
            recordingId = attempt?.recordingId,
            paceWpm = attempt?.facts?.wordsPerMinute,
            paceChange = com.assistant.feature.evaluation.FeedbackChanges.of(comparison, com.assistant.domain.attempt.Measure.PACE, targets)
        )
    }

    /** "Not today": no suggestion until tomorrow. The reason it was offered is kept with the answer. */
    fun notToday() = recordChoice(ChoiceKind.NOT_TODAY)

    /** "Something else": this one is set aside for today and the next best is offered. */
    fun somethingElse() = recordChoice(ChoiceKind.SOMETHING_ELSE)

    /** Takes "Not today" back. */
    fun undoNotToday() {
        val repo = choiceRepository ?: return
        viewModelScope.launch {
            val now = clock()
            repo.observe().first()
                .filter { it.kind == ChoiceKind.NOT_TODAY && RecommendationChoices.isRestDay(listOf(it), now, zone) }
                .forEach { repo.remove(it.id) }
        }
    }

    /** Remembers that the user started [activity] from today's suggestion (PLAN.md U6b). */
    fun activityStarted(activity: PracticeActivity) {
        val reason = (_uiState.value.recommendation as? RecommendationResult.Recommended)
            ?.recommendation?.takeIf { it.activity.id == activity.id }?.reason
        recordChoice(ChoiceKind.STARTED, activity.id, reason)
    }

    private fun recordChoice(kind: ChoiceKind, activityId: String? = null, reason: RecommendationReason? = null) {
        val repo = choiceRepository ?: return
        val pick = (_uiState.value.recommendation as? RecommendationResult.Recommended)?.recommendation
        val id = activityId ?: pick?.activity?.id ?: return
        val why = reason ?: pick?.reason
        viewModelScope.launch {
            repo.record(
                RecommendationChoice(
                    id = java.util.UUID.randomUUID().toString(),
                    activityId = id,
                    kind = kind,
                    at = clock(),
                    reasonKey = why?.let { RecommendationChoices.reasonKey(it) }.orEmpty()
                )
            )
        }
    }

    private fun greetingAt(nowMs: Long): Greeting = when (Instant.ofEpochMilli(nowMs).atZone(zone).hour) {
        in 5..11 -> Greeting.MORNING
        in 12..16 -> Greeting.AFTERNOON
        else -> Greeting.EVENING
    }
}
