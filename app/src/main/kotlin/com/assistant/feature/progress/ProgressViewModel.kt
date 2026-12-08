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
import com.assistant.domain.learning.LearningTrack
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
enum class ProgressTab { OVERVIEW, COMMUNICATION, INTERVIEW }

/** Per-track screen tabs (SPEC.md S2). */
enum class TrackTab { OVERVIEW, SKILLS, TRENDS }

data class ProgressUiState(
    val selectedTab: ProgressTab = ProgressTab.OVERVIEW,
    val selectedTrackTab: TrackTab = TrackTab.OVERVIEW,
    /** Track and combined 1–5 levels (decision 23). Null until loaded. */
    val overview: ProgressOverview? = null,
    /** 7-day changes that pass S8; null fields mean "show no change". */
    val changes: ProgressChanges? = null,
    /** Established skills whose trend rule says improving. */
    val recentImprovements: List<Skill> = emptyList(),
    /** Recurring weaknesses split by the track of their skill; unknown skills count as Communication. */
    val communicationMistakes: List<MemoryItem> = emptyList(),
    val interviewMistakes: List<MemoryItem> = emptyList(),
    val measuredPaceTrend: MeasuredTrend? = null,
    val measuredPauseTrend: MeasuredTrend? = null,
    val measuredFillerTrend: MeasuredTrend? = null,
    val communicationSkills: List<AiSkillHistory> = emptyList(),
    val interviewSkills: List<AiSkillHistory> = emptyList(),
    val recurringMistakes: List<MemoryItem> = emptyList(),
    val totalExercisesCompleted: Int = 0,
    val exerciseAttemptsByTitle: Map<String, Int> = emptyMap(),
    val thisPeriodExercisesCount: Int = 0,
    val previousPeriodExercisesCount: Int = 0,
    /** Day streak, estimated practice time, sessions this week (decision 29); same figures as Home. */
    val practiceStats: PracticeStats = PracticeStats(0, 0, 0, 0),
    /** P2.4 Insights; null until loaded or when not available. */
    val insights: LearningInsights? = null,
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
    private val insightsUseCase: LearningInsightsUseCase? = null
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

    fun selectTrackTab(tab: TrackTab) {
        _uiState.update { it.copy(selectedTrackTab = tab) }
    }

    fun refresh() {
        loadProgress()
    }

    private fun loadProgress() {
        viewModelScope.launch {
            // Topic observations for interviews evaluated before P2.4; a no-op once done.
            runCatching { insightsUseCase?.backfillTopics() }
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
                    val interviewCategories = ProgressAggregator.categoriesFor(LearningTrack.INTERVIEW)
                    val categoryById = skills.associate { it.id to it.category }
                    val (interviewMistakes, communicationMistakes) = base.recurringMistakes
                        .partition { categoryById[it.skillId] in interviewCategories }
                    base.copy(
                        practiceStats = PracticeStatsCalculator.stats(sessions, attempts, now, zone),
                        overview = ProgressAggregator.overview(
                            preferences, skills, allObservations, sessions, attempts, PracticeActivityCatalog.ALL
                        ),
                        changes = ProgressChange.changes(preferences, skills, allObservations, now),
                        recentImprovements = ProgressChange.recentImprovements(skills),
                        communicationMistakes = communicationMistakes,
                        interviewMistakes = interviewMistakes,
                        insights = insightsUseCase?.load(PracticeActivityCatalog.ALL)
                    )
                }
            }.collect { state ->
                // Keep the tab choices made while this state was computed (F20).
                _uiState.update { current ->
                    state.copy(selectedTab = current.selectedTab, selectedTrackTab = current.selectedTrackTab)
                }
            }
        }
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
        val interviewSkills = skillHistories(skills, SkillCategory.INTERVIEW_CONTENT, observationsBySkill)

        // --- 3. Recurring Weaknesses (Confirmed items of type RECURRING_MISTAKE) ---
        val recurringMistakes = memoryItems.filter {
            it.status == MemoryItemStatus.CONFIRMED && it.type == MemoryItemType.RECURRING_MISTAKE
        }

        // --- 4. Exercise Completion Stats ---
        val exerciseMap = PracticeExercise.BUILT_IN_EXERCISES.associateBy { it.id }
        val attemptsByTitle = attempts
            .groupBy { it.exerciseId }
            .mapKeys { (exId, _) -> exerciseMap[exId]?.title ?: exId.replace('_', ' ') }
            .mapValues { it.value.size }

        val sortedAttempts = attempts.sortedBy { it.completedAt }
        val halfAttempts = sortedAttempts.size / 2
        val prevAttemptsCount = if (sortedAttempts.size >= 2) halfAttempts else 0
        val thisAttemptsCount = if (sortedAttempts.size >= 2) sortedAttempts.size - halfAttempts else sortedAttempts.size

        return ProgressUiState(
            measuredPaceTrend = paceTrend,
            measuredPauseTrend = pauseTrend,
            measuredFillerTrend = fillerTrend,
            communicationSkills = commSkills,
            interviewSkills = interviewSkills,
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
