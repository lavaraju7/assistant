package com.assistant

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.domain.learning.ActivityProgress
import com.assistant.domain.learning.ActivityRecommendation
import com.assistant.domain.learning.ActivityStatus
import com.assistant.domain.learning.RecommendationReason
import com.assistant.domain.model.ModelRole
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.feature.practicehub.MODE_CARD_TAG
import com.assistant.feature.practicehub.PracticeHubContent
import com.assistant.feature.practicehub.PracticeHubUiState
import com.assistant.feature.recommendations.DrillRow
import com.assistant.feature.recommendations.DrillRows
import com.assistant.ui.components.EXERCISE_CARD_TAG
import com.assistant.ui.components.KIND_TAG
import com.assistant.ui.theme.AssistantTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Practice acceptance (DESIGN-SPEC.md 6.2): one tag per exercise, and a missing model leads to setup. */
@RunWith(AndroidJUnit4::class)
class PracticeHubTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun row(index: Int, reason: RecommendationReason, status: ActivityStatus, top: Boolean = false, missing: Set<ModelRole> = emptySet()) = DrillRow(
        ActivityRecommendation(PracticeActivityCatalog.ALL[index], null, reason, 1.0, 0L),
        missing,
        ActivityProgress(status, null),
        DrillRows.kindOf(status, reason, top)
    )

    private val state = PracticeHubUiState(
        hasChatModel = false,
        hasSpeechModel = true,
        isLoading = false,
        drills = listOf(
            row(0, RecommendationReason.PlanItem("pace", measured = true), ActivityStatus.NEW, top = true),
            row(1, RecommendationReason.ReviewDue("s", "Structure", 3), ActivityStatus.DUE_FOR_REVISION),
            row(2, RecommendationReason.NewActivity, ActivityStatus.NEW, missing = setOf(ModelRole.CHAT))
        ),
        drillCount = 12
    )

    private fun show(onOpenModels: () -> Unit = {}) = compose.setContent {
        AssistantTheme(darkTheme = false) {
            PracticeHubContent(
                state = state, onOpenChat = {}, onOpenSpeakingPractice = {}, onOpenDrills = {}, onOpenBaseline = {},
                onOpenStories = {}, onOpenLens = {}, onOpenHistory = {}, onStartActivity = {}, onOpenModels = onOpenModels
            )
        }
    }

    @Test
    fun everyExerciseShowsExactlyOneKindTag() {
        show()
        val cards = compose.onAllNodesWithTag(EXERCISE_CARD_TAG, useUnmergedTree = true)
        cards.assertCountEquals(3)
        // Every card holds a tag, and there are no more tags than cards: exactly one each.
        compose.onAllNodes(hasTestTag(EXERCISE_CARD_TAG) and hasAnyDescendant(hasTestTag(KIND_TAG)), useUnmergedTree = true).assertCountEquals(3)
        compose.onAllNodesWithTag(KIND_TAG, useUnmergedTree = true).assertCountEquals(3)
        // Revision due says how many days overdue.
        compose.onNode(hasText(context.resources.getQuantityString(R.plurals.ds_kind_revision_due_days, 3, 3), ignoreCase = true), useUnmergedTree = true).assertExists()
    }

    @Test
    fun aModeWithAMissingModelSaysWhichAndLeadsToSetup() {
        var setUp = false
        show(onOpenModels = { setUp = true })
        val inModeCard = hasAnyAncestor(hasTestTag(MODE_CARD_TAG))
        compose.onNode(hasText(context.getString(R.string.needs_ai_model)) and inModeCard, useUnmergedTree = true).assertExists()
        compose.onNode(hasText(context.getString(R.string.ds_models_set_up)) and inModeCard, useUnmergedTree = true).performClick()
        assertEquals(true, setUp)
    }
}
