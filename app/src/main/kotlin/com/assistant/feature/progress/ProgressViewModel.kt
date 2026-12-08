package com.assistant.feature.progress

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

data class TrendComparison(
    val thisPeriodAvg: Float,
    val previousPeriodAvg: Float,
    val percentChange: Float,
    val isImproving: Boolean
)

data class MeasuredTrend(
    val title: String,
    val metricKey: String,
    val points: List<MetricPoint>,
    val currentBaseline: MetricBaseline?,
    val comparison: TrendComparison?,
    val unit: String
)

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
        val paceTrend = buildPaceTrend(reports)
        val pauseTrend = buildPauseTrend(reports)
        val fillerTrend = buildFillerTrend(reports)

        // --- 2. AI Evaluated Skills (Hard Rule 5: Labeled as Model Opinion) ---
        val commSkills = skills
            .filter { it.category == SkillCategory.COMMUNICATION }
            .sortedBy { it.name }
            .map { skill ->
                val skillObs = observations
                    .filter { it.skillId == skill.id }
                    .sortedBy { it.timestamp }
                    .map { MetricPoint(it.timestamp, it.score.toFloat(), String.format("%.1f", it.score)) }
                AiSkillHistory(skill, skillObs)
            }

        val interviewSkills = skills
            .filter { it.category == SkillCategory.INTERVIEW_CONTENT }
            .sortedBy { it.name }
            .map { skill ->
                val skillObs = observations
                    .filter { it.skillId == skill.id }
                    .sortedBy { it.timestamp }
                    .map { MetricPoint(it.timestamp, it.score.toFloat(), String.format("%.1f", it.score)) }
                AiSkillHistory(skill, skillObs)
            }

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

    private fun buildPaceTrend(reports: List<SpeechReport>): MeasuredTrend? {
        val paceValues: List<Pair<Long, Double>> = reports.mapIndexedNotNull { index, report ->
            val wpm = report.pace.value.overallWpm
            if (wpm > 0.0) Pair(index.toLong(), wpm) else null
        }

        if (paceValues.isEmpty()) return null

        val points = paceValues.map { (ts, v) ->
            MetricPoint(ts, v.toFloat(), "${v.toInt()} WPM")
        }
        val rawValues = paceValues.map { it.second }
        val baseline = LearningEngine.computeMetricBaseline(rawValues, sessionCount = reports.size)
        val comparison = computeComparison(rawValues.map { it.toFloat() }, isLowerBetter = false)

        return MeasuredTrend(
            title = "Speech Pace",
            metricKey = "pace_wpm",
            points = points,
            currentBaseline = baseline,
            comparison = comparison,
            unit = "WPM"
        )
    }

    private fun buildPauseTrend(reports: List<SpeechReport>): MeasuredTrend? {
        val pauseValues: List<Pair<Long, Double>> = reports.mapIndexedNotNull { index, report ->
            val rate = report.pauses.value.pausesPerMinute
            if (rate >= 0.0) Pair(index.toLong(), rate) else null
        }

        if (pauseValues.isEmpty()) return null

        val points = pauseValues.map { (ts, v) ->
            MetricPoint(ts, v.toFloat(), String.format("%.1f/min", v))
        }
        val rawValues = pauseValues.map { it.second }
        val baseline = LearningEngine.computeMetricBaseline(rawValues, sessionCount = reports.size)
        val comparison = computeComparison(rawValues.map { it.toFloat() }, isLowerBetter = true)

        return MeasuredTrend(
            title = "Pause Frequency",
            metricKey = "pause_rate",
            points = points,
            currentBaseline = baseline,
            comparison = comparison,
            unit = "pauses/min"
        )
    }

    private fun buildFillerTrend(reports: List<SpeechReport>): MeasuredTrend? {
        val fillerValues: List<Pair<Long, Double>> = reports.mapIndexedNotNull { index, report ->
            val rate = report.fluency.value.fillersPer100Words
            if (rate >= 0.0) Pair(index.toLong(), rate) else null
        }

        if (fillerValues.isEmpty()) return null

        val points = fillerValues.map { (ts, v) ->
            MetricPoint(ts, v.toFloat(), String.format("%.1f%%", v))
        }
        val rawValues = fillerValues.map { it.second }
        val baseline = LearningEngine.computeMetricBaseline(rawValues, sessionCount = reports.size)
        val comparison = computeComparison(rawValues.map { it.toFloat() }, isLowerBetter = true)

        return MeasuredTrend(
            title = "Filler Word Rate",
            metricKey = "filler_rate",
            points = points,
            currentBaseline = baseline,
            comparison = comparison,
            unit = "fillers / 100 words"
        )
    }

    private fun computeComparison(values: List<Float>, isLowerBetter: Boolean): TrendComparison? {
        if (values.size < 2) return null
        val mid = values.size / 2
        val prevSlice = values.subList(0, mid)
        val thisSlice = values.subList(mid, values.size)

        val prevAvg = prevSlice.average().toFloat()
        val thisAvg = thisSlice.average().toFloat()
        val change = if (prevAvg > 0.001f) ((thisAvg - prevAvg) / prevAvg) * 100f else 0f
        val isImproving = if (isLowerBetter) thisAvg <= prevAvg else thisAvg >= prevAvg

        return TrendComparison(
            thisPeriodAvg = thisAvg,
            previousPeriodAvg = prevAvg,
            percentChange = change,
            isImproving = isImproving
        )
    }
}
