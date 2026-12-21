package com.assistant

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.domain.baseline.BaselineProgress
import com.assistant.domain.baseline.BaselineTasks
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.learning.RecommendationResult
import com.assistant.domain.learning.adaptive.PlanDay
import com.assistant.domain.learning.adaptive.PlannedItem
import com.assistant.domain.plan.ItemKind
import com.assistant.domain.plan.ItemStatus
import com.assistant.domain.plan.TargetRange
import com.assistant.domain.plan.WeaknessItem
import com.assistant.domain.plan.WeaknessPlan
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.feature.home.HOME_MAIN_CARD_TAG
import com.assistant.feature.home.HomeActions
import com.assistant.feature.home.HomeContent
import com.assistant.feature.home.HomeUiState
import com.assistant.feature.home.TodayCompletion
import com.assistant.ui.UiText
import com.assistant.ui.components.Change
import com.assistant.ui.components.ModelState
import com.assistant.ui.components.PRIMARY_BUTTON_TAG
import com.assistant.ui.theme.AssistantTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Home acceptance (DESIGN-SPEC.md 6.1): one primary button in states A, B and C; B joins objective and exercise. */
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val a = PracticeActivityCatalog.ALL[0]
    private val b = PracticeActivityCatalog.ALL[1]
    private val c = PracticeActivityCatalog.ALL[2]
    private val today = LocalDate.of(2026, 12, 19)
    private val finished = BaselineProgress.from(BaselineTasks.ALL.mapIndexed { i, t -> ExerciseAttempt("b$i", t.id, completedAt = i.toLong()) })

    private fun recommended(reason: RecommendationReason) =
        RecommendationResult.Recommended(ActivityRecommendation(a, null, reason, 1.0, 0L))

    private val pace = WeaknessItem(
        key = "pace", kind = ItemKind.PACE, dimensionKey = null, baselineValue = 185.0, target = TargetRange(120.0, 160.0),
        current = 172.0, evidenceCount = 3, status = ItemStatus.IN_PROGRESS
    )

    private val ready = HomeUiState(isLoading = false, userName = "Sam", speechModel = ModelState.READY, aiModel = ModelState.READY)

    private val stateA = ready.copy(
        recommendation = recommended(RecommendationReason.StartingPoint(FocusArea.DELIVERY)),
        todayPlan = PlanDay(today, listOf(PlannedItem(a, RecommendationReason.StartingPoint(FocusArea.DELIVERY)), PlannedItem(b, RecommendationReason.NewActivity)))
    )

    private val stateB = ready.copy(
        baseline = finished,
        weaknessPlan = WeaknessPlan(0L, listOf(pace), waiting = 0, mastered = emptyList()),
        recommendation = recommended(RecommendationReason.PlanItem("pace", measured = true)),
        todayPlan = PlanDay(today, listOf(PlannedItem(a, RecommendationReason.PlanItem("pace", true)), PlannedItem(b, RecommendationReason.NewActivity))),
        tomorrowPlan = PlanDay(today.plusDays(1), listOf(PlannedItem(c, RecommendationReason.ReviewDue("s", "S", 2))))
    )

    private val stateC = stateB.copy(
        todayPlan = PlanDay(today, listOf(PlannedItem(a, RecommendationReason.PlanItem("pace", true), done = true))),
        completion = TodayCompletion(a, recordingId = "rec1", paceWpm = 151.0, paceChange = Change.Better(UiText.Plain("21 lower than last time"), up = false))
    )

    private fun show(state: HomeUiState, actions: HomeActions = HomeActions()) = compose.setContent {
        AssistantTheme(darkTheme = false) { HomeContent(state, actions) }
    }

    @Test
    fun stateAHasOnePrimaryButtonForTheStartingPoint() {
        var opened = false
        show(stateA, HomeActions(onOpenBaseline = { opened = true }))
        compose.onAllNodesWithTag(PRIMARY_BUTTON_TAG).assertCountEquals(1)
        compose.onNodeWithText(context.getString(R.string.home_baseline_start_task)).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun stateBHasOnePrimaryButtonAndJoinsTheObjectiveAndTodaysExerciseInOneCard() {
        var started: String? = null
        show(stateB, HomeActions(onStartRecommended = { started = it.id }))
        compose.onAllNodesWithTag(PRIMARY_BUTTON_TAG).assertCountEquals(1)
        val inMainCard = hasAnyAncestor(hasTestTag(HOME_MAIN_CARD_TAG))
        compose.onNode(hasText(context.getString(R.string.wp_title_pace)) and inMainCard, useUnmergedTree = true).assertExists()
        compose.onNode(hasText(context.getString(R.string.home_today_towards), ignoreCase = true) and inMainCard, useUnmergedTree = true).assertExists()
        compose.onNode(hasText(a.title) and inMainCard, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(context.getString(R.string.home_start_minutes, a.estimatedMinutes)).performClick()
        assertEquals(a.id, started)
    }

    @Test
    fun stateCHasOnePrimaryButtonForTheFeedbackAndASuggestionFromThePlan() {
        var feedback: String? = null
        show(stateC, HomeActions(onOpenFeedback = { feedback = it }))
        compose.onAllNodesWithTag(PRIMARY_BUTTON_TAG).assertCountEquals(1)
        compose.onNodeWithText(context.getString(R.string.home_done_title, a.title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.home_next_tomorrow, c.title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.home_see_feedback)).performClick()
        assertEquals("rec1", feedback)
    }
}
