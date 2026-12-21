package com.assistant

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.domain.common.FocusArea
import com.assistant.feature.progress.ProgressIntro
import com.assistant.feature.progress.ProgressUiState
import com.assistant.ui.components.PRIMARY_BUTTON_TAG
import com.assistant.ui.theme.AssistantTheme
import com.assistant.ui.titleRes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** DESIGN-SPEC.md 6.5, the empty state: the way in, the four areas, how improvement works, one primary action. */
@RunWith(AndroidJUnit4::class)
class ProgressIntroTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun show(onOpenBaseline: () -> Unit = {}) = compose.setContent {
        AssistantTheme(darkTheme = false) {
            ProgressIntro(ProgressUiState(isLoading = false), onOpenBaseline)
        }
    }

    @Test
    fun showsTheFourAreasAndHowImprovementIsCalculated() {
        show()
        FocusArea.entries.forEach { area ->
            compose.onNode(hasText(context.getString(area.titleRes))).assertExists()
        }
        compose.onNodeWithText(context.getString(R.string.progress_intro_how_title)).assertExists()
    }

    @Test
    fun hasExactlyOnePrimaryButtonAndItOpensTheBaseline() {
        var opened = false
        show(onOpenBaseline = { opened = true })
        compose.onAllNodesWithTag(PRIMARY_BUTTON_TAG, useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText(context.getString(R.string.home_baseline_start_task)).performClick()
        assertTrue(opened)
    }
}
