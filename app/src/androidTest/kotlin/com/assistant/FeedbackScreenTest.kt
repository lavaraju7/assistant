package com.assistant

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.attempt.AttemptComparison
import com.assistant.domain.attempt.NotComparable
import com.assistant.domain.evaluation.AssessmentConfidence
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.evaluation.DimensionScore
import com.assistant.domain.evaluation.EvaluationReport
import com.assistant.domain.evaluation.ProblemItem
import com.assistant.domain.evaluation.StrengthItem
import com.assistant.feature.evaluation.EvaluationContent
import com.assistant.feature.evaluation.EvaluationUiState
import com.assistant.ui.components.PRIMARY_BUTTON_TAG
import com.assistant.ui.theme.AssistantTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Feedback acceptance (DESIGN-SPEC.md 6.4): one primary action, and a quote opens the transcript. */
@RunWith(AndroidJUnit4::class)
class FeedbackScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val transcript = "So the build broke at midnight and we had one night to fix it so yeah that was it"

    private val assessment = AssessmentRecord(
        id = "a1", turnId = "", kind = AssessmentKind.COMMUNICATION, rubricId = "story", rubricVersion = "1",
        packId = "p", packVersion = "1", promptVersion = "1", modelId = "test-model", samplingParameters = "",
        evidence = emptyList(), confidence = AssessmentConfidence.MEDIUM,
        report = EvaluationReport(
            dimensions = listOf(DimensionScore("story_resolution", 2), DimensionScore("story_tension", 4)),
            strengths = listOf(StrengthItem("The stakes are clear early", "we had one night to fix it")),
            problems = listOf(ProblemItem("The ending trails off", "so yeah that was it", "The point is lost", "Close with what you learned"))
        ),
        createdAtMs = 0L
    )

    private fun show(state: EvaluationUiState, onPractise: (String) -> Unit = {}) = compose.setContent {
        AssistantTheme(darkTheme = false) {
            EvaluationContent(
                state, onNavigateBack = {}, onStartEvaluation = {}, onCancelEvaluation = {}, onRetryEvaluation = {},
                onPractise = onPractise
            )
        }
    }

    private val base = EvaluationUiState(
        assessment = assessment,
        userAnswer = transcript,
        recordingId = "rec1",
        practiseAgainExerciseId = "slow_down",
        comparison = AttemptComparison.Refused(NotComparable.LOW_CONFIDENCE)
    )

    @Test
    fun thereIsExactlyOnePrimaryButton() {
        show(base)
        compose.onAllNodesWithTag(PRIMARY_BUTTON_TAG, useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Practise again").assertExists()
    }

    @Test
    fun practiseAgainOpensTheSameExercise() {
        var opened: String? = null
        show(base, onPractise = { opened = it })
        compose.onAllNodesWithTag(PRIMARY_BUTTON_TAG, useUnmergedTree = true)[0].performClick()
        org.junit.Assert.assertEquals("slow_down", opened)
    }

    @Test
    fun tappingAQuoteOpensTheTranscript() {
        show(base)
        compose.onAllNodesWithText(transcript).assertCountEquals(0)
        compose.onAllNodesWithText("“we had one night to fix it”")[0].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(transcript).assertCountEquals(1)
    }

    @Test
    fun theAiColumnIsLabelledAndSpeaksOfThisAnswer() {
        show(base)
        compose.onNodeWithText("AI opinion").assertExists()
        compose.onAllNodesWithText("On this device · can be wrong")[0].assertExists()
        compose.onNodeWithText("One answer never changes a skill rating.").assertExists()
    }
}
