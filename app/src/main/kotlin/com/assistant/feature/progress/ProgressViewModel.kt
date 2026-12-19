package com.assistant.feature.progress

import java.util.Locale
import com.assistant.domain.learning.PeriodComparison
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.update
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.ProgressAggregator
import com.assistant.domain.learning.ProgressChange
import com.assistant.domain.learning.ProgressChanges
import com.assistant.domain.learning.ProgressOverview
import com.assistant.domain.learning.PracticeStats
import com.assistant.domain.learning.PracticeStatsCalculator
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.adaptive.LearningInsights
import com.assistant.domain.learning.adaptive.LearningInsightsUseCase
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.MetricBaseline
import com.assistant.domain.speech.metrics.SpeechReport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class MetricPoint(
    val timestamp: Long,
    val value: Float,
    val label: String
)

/** One measured metric's history; title and unit come from [metric] as string resources (S4). */
data class MeasuredTrend(
    val metric: MeasuredMetric,
    val points: List<MetricPoint>,
    val currentBaseline: MetricBaseline?,
    val comparison: PeriodComparison?
) {
    val metricKey: String get() = metric.key
}

data class AiSkillHistory(
    val skill: Skill,
    val points: List<MetricPoint>
)

/** Dashboard tabs (SPEC.md S1). */
enum class ProgressTab { OVERVIEW, SPEECH, SKILLS }

/** Per-area screen tabs (SPEC.md S2). */
enum class AreaTab { OVERVIEW, SKILLS, TRENDS }

data class ProgressUiState(
    val selectedTab: ProgressTab = ProgressTab.OVERVIEW,
    val selectedAreaTab: AreaTab = AreaTab.OVERVIEW,
    /** Area and combined 1–5 levels (decision 23). Null until loaded. */
    val overview: ProgressOverview? = null,
    /** 7-day changes that pass S8; null fields mean "show no change". */
    val changes: ProgressChanges? = null,
    /** Established skills whose trend rule says improving. */
    val recentImprovements: List<Skill> = emptyList(),
    val measuredPaceTrend: MeasuredTrend? = null,
    val measuredPauseTrend: MeasuredTrend? = null,
    val measuredFillerTrend: MeasuredTrend? = null,
    /** Every AI-rated communication skill; a focus area's skills are those whose id is in its dimensions. */
    val skills: List<AiSkillHistory> = emptyList(),
    val recurringMistakes: List<MemoryItem> = emptyList(),
    val totalExercisesCompleted: Int = 0,
    val exerciseAttemptsByTitle: Map<String, Int> = emptyMap(),
    val thisPeriodExercisesCount: Int = 0,
    val previousPeriodExercisesCount: Int = 0,
    /** Day streak, estimated practice time, sessions this week (decision 29); same figures as Home. */
    val practiceStats: PracticeStats = PracticeStats(0, 0, 0, 0),
    /** P2.4 Insights; null until loaded or when not available. */
    val insights: LearningInsights? = null,
    /** The weakness plan from the latest baseline (P3.4); null until a baseline is finished (P3.5, HP5). */
    val weaknessPlan: com.assistant.domain.plan.WeaknessPlan? = null,
    /** AI-judged skills the user's language profile relates to; null when the lens is off. */
    val nativeLanguageHint: com.assistant.feature.baseline.NativeLanguageHint? = null,
    val isLoading: Boolean = true
)

private data class ProgressInputs(
    val skills: List<Skill>,
    val memoryItems: List<MemoryItem>,
    val attempts: List<ExerciseAttempt>,
    val sessions: List<com.assistant.domain.session.Session>
)

@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val recordingRepository: RecordingRepository,
    private val learningRepository: LearningRepository,
    private val sessionRepository: SessionRepository? = null,
    private val learningPreferencesRepository: LearningPreferencesRepository? = null,
    private val insightsUseCase: LearningInsightsUseCase? = null,
    private val loadWeaknessPlan: com.assistant.domain.plan.LoadWeaknessPlanUseCase? = null,
    private val profileRepository: com.assistant.domain.profile.UserProfileRepository? = null,
    private val languageProfiles: com.assistant.domain.lens.LanguageProfileRepository? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val _uiState = MutableStateFlow(ProgressUiState())
    val uiState: StateFlow<ProgressUiState> = _uiState.asStateFlow()

    init {
        loadProgress()
    }

    fun selectTab(tab: ProgressTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectAreaTab(tab: AreaTab) {
        _uiState.update { it.copy(selectedAreaTab = tab) }
    }

    fun refresh() {
        loadProgress()
    }

    private fun loadProgress() {
        viewModelScope.launch {
            combine(
                learningRepository.getSkillsFlow(),
                learningRepository.getMemoryItemsFlow(),
                learningRepository.getExerciseAttemptsFlow(),
                sessionRepository?.getAllSessions() ?: flowOf(emptyList())
            ) { skills, memoryItems, attempts, sessions -> ProgressInputs(skills, memoryItems, attempts, sessions) }
                // One recording emits several of these at once; rebuild once per burst (O8).
                .conflate()
                .map { (skills, memoryItems, attempts, sessions) ->
                val allObservations = learningRepository.getAllObservations()
                val speechReports = recordingRepository.getAllSpeechReports()

                buildProgressState(
                    skills = skills,
                    observations = allObservations,
                    memoryItems = memoryItems,
                    attempts = attempts,
                    reports = speechReports
                ).let { base ->
                    val now = clock()
                    val preferences = learningPreferencesRepository?.get() ?: LearningPreferences.DEFAULT
                    base.copy(
                        practiceStats = PracticeStatsCalculator.stats(sessions, attempts, now, zone),
                        overview = ProgressAggregator.overview(
                            preferences, skills, allObservations, sessions, attempts, PracticeActivityCatalog.ALL
                        ),
                        changes = ProgressChange.changes(preferences, skills, allObservations, now),
                        recentImprovements = ProgressChange.recentImprovements(skills),
                        insights = insightsUseCase?.load(PracticeActivityCatalog.ALL),
                        weaknessPlan = weaknessPlanOrNull(attempts, skills),
                        nativeLanguageHint = nativeLanguageHintOrNull()
                    )
                }
            }.collect { state ->
                // Keep the tab choices made while this state was computed (F20).
                _uiState.update { current ->
                    state.copy(selectedTab = current.selectedTab, selectedAreaTab = current.selectedAreaTab)
                }
            }
        }
    }

    private suspend fun weaknessPlanOrNull(attempts: List<ExerciseAttempt>, skills: List<Skill>) = try {
        loadWeaknessPlan?.load(attempts, skills, zone)?.plan
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Same rule as the Baseline screen: on only when the user's own answer names a language with a profile. */
    private suspend fun nativeLanguageHintOrNull(): com.assistant.feature.baseline.NativeLanguageHint? = try {
        val communication = com.assistant.domain.profile.ProfilePreferences.communicationProfile(
            profileRepository?.getProfile()?.preferencesJson ?: "{}"
        )
        val code = communication.nativeLanguage?.takeIf { communication.lensAvailable }
        val profile = code?.let { languageProfiles?.profileFor(it) }
        val name = communication.knownNativeLanguage?.name
        if (profile == null || name == null) null else com.assistant.feature.baseline.NativeLanguageHint(name, profile.aiDimensionKeys())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun buildProgressState(
        skills: List<Skill>,
        observations: List<SkillObservation>,
        memoryItems: List<MemoryItem>,
        attempts: List<ExerciseAttempt>,
        reports: List<SpeechReport>
    ): ProgressUiState {
        // --- 1. Measured Speech Metrics (Hard Rule 5: Pure Deterministic Metrics) ---
        val paceTrend = measuredTrend(MeasuredMetric.PACE, reports)
        val pauseTrend = measuredTrend(MeasuredMetric.PAUSES, reports)
        val fillerTrend = measuredTrend(MeasuredMetric.FILLERS, reports)

        // --- 2. AI Evaluated Skills (Hard Rule 5: Labeled as Model Opinion) ---
        val observationsBySkill = observations.groupBy { it.skillId }
        val commSkills = skillHistories(skills, SkillCategory.COMMUNICATION, observationsBySkill)

        // --- 3. Recurring Weaknesses (Confirmed items of type RECURRING_MISTAKE) ---
        val recurringMistakes = memoryItems.filter {
            it.status == MemoryItemStatus.CONFIRMED && it.type == MemoryItemType.RECURRING_MISTAKE
        }

        // --- 4. Exercise Completion Stats ---
        val exerciseMap = (PracticeExercise.BUILT_IN_EXERCISES + com.assistant.domain.baseline.BaselineTasks.EXERCISES).associateBy { it.id }
        val attemptsByTitle = attempts
            .groupBy { it.exerciseId }
            .mapKeys { (exId, _) -> exerciseMap[exId]?.title ?: exId.replace('_', ' ') }
            .mapValues { it.value.size }

        val (prevAttemptsCount, thisAttemptsCount) = PeriodComparison.periodSizes(attempts.size)

        return ProgressUiState(
            measuredPaceTrend = paceTrend,
            measuredPauseTrend = pauseTrend,
            measuredFillerTrend = fillerTrend,
            skills = commSkills,
            recurringMistakes = recurringMistakes,
            totalExercisesCompleted = attempts.size,
            exerciseAttemptsByTitle = attemptsByTitle,
            thisPeriodExercisesCount = thisAttemptsCount,
            previousPeriodExercisesCount = prevAttemptsCount,
            isLoading = false
        )
    }

    /** Every measured metric goes through this one builder (S4); reports are oldest first. */
    private fun measuredTrend(metric: MeasuredMetric, reports: List<SpeechReport>): MeasuredTrend? {
        val values = reports.mapIndexedNotNull { index, report -> metric.valueOf(report)?.let { index.toLong() to it } }
        if (values.isEmpty()) return null
        val labelFormat = "%.${metric.decimals}f"
        return MeasuredTrend(
            metric = metric,
            points = values.map { (order, v) -> MetricPoint(order, v.toFloat(), String.format(Locale.getDefault(), labelFormat, v)) },
            currentBaseline = LearningEngine.computeMetricBaseline(values.map { it.second }, sessionCount = reports.size),
            comparison = PeriodComparison.of(values.map { it.second.toFloat() }, metric.lowerIsBetter)
        )
    }

    private fun skillHistories(
        skills: List<Skill>,
        category: SkillCategory,
        observationsBySkill: Map<String, List<SkillObservation>>
    ): List<AiSkillHistory> = skills
        .filter { it.category == category }
        .sortedBy { it.name }
        .map { skill ->
            val points = observationsBySkill[skill.id].orEmpty()
                .sortedBy { it.timestamp }
                .map { MetricPoint(it.timestamp, it.score.toFloat(), String.format(Locale.getDefault(), "%.1f", it.score)) }
            AiSkillHistory(skill, points)
        }
}
