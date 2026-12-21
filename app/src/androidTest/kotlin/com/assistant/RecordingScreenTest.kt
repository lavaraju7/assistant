package com.assistant

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.speech.live.LiveNudge
import com.assistant.domain.speech.live.LiveNudgeType
import com.assistant.feature.practice.FOCUS_MODE_TOGGLE_TAG
import com.assistant.feature.practice.PracticeContent
import com.assistant.feature.practice.PracticeUiState
import com.assistant.feature.practice.RecordingState
import com.assistant.ui.components.RECORD_MAIN_CONTROL_TAG
import com.assistant.ui.theme.AssistantTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Recording acceptance (DESIGN-SPEC.md 6.3): paused and stopped each read their own label, icon
 * content description and main-control action; a nudge never shows in focus mode.
 */
@RunWith(AndroidJUnit4::class)
class RecordingScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(state: PracticeUiState) = compose.setContent {
        AssistantTheme(darkTheme = false) {
            PracticeContent(
                uiState = state,
                onNavigateBack = {},
                onRecord = { events += "record" },
                onPause = { events += "pause" },
                onResume = { events += "resume" },
                onStop = { events += "stop" },
                onReset = { events += "reset" },
                onSelectExercise = {},
                onConsent = {},
                onDismissConsent = {},
                onGrantPermission = {},
                onOpenSettings = {},
                onDismissError = {},
                onFocusModeChange = { events += "focus:$it" }
            )
        }
    }

    private fun state(recording: RecordingState, stopping: Boolean = false, focusMode: Boolean = false, nudge: LiveNudge? = null) =
        PracticeUiState(
            recordingState = recording,
            isStopping = stopping,
            hasConsent = true,
            hasAudioPermission = true,
            elapsedSeconds = 25L,
            lastRecordingDurationMs = 45_000L,
            selectedExercise = PracticeExercise.BUILT_IN_EXERCISES.first(),
            focusMode = focusMode,
            activeNudge = nudge
        )

    @Test
    fun pausedOffersResumeAsTheMainControlAndStopBesideIt() {
        show(state(RecordingState.PAUSED))
        // The label under the controls; the waveform is frozen and says so.
        compose.onAllNodesWithText("Paused, not recording").assertCountEquals(1)
        compose.onNodeWithContentDescription("Sound level, frozen while paused").assertIsDisplayed()
        compose.onNodeWithTag(RECORD_MAIN_CONTROL_TAG).assertContentDescriptionEquals("Resume recording").performClick()
        compose.onNodeWithContentDescription("Stop and save").performClick()
        assertEquals(listOf("resume", "stop"), events)
    }

    @Test
    fun stoppingShowsSavingInPlaceOfStopAndCannotBeTappedAgain() {
        show(state(RecordingState.RECORDING, stopping = true))
        compose.onAllNodesWithText("Saving…").assertCountEquals(1)
        compose.onNodeWithTag(RECORD_MAIN_CONTROL_TAG).assertContentDescriptionEquals("Saving…").assertIsNotEnabled()
    }

    @Test
    fun stoppedHasNoRecordingControlAndOffersTheTake() {
        show(state(RecordingState.STOPPED))
        compose.onNodeWithText("Saved").assertIsDisplayed()
        compose.onAllNodesWithTag(RECORD_MAIN_CONTROL_TAG).assertCountEquals(0)
        compose.onAllNodesWithText("Paused, not recording").assertCountEquals(0)
        compose.onNodeWithText("45 seconds recorded • Encrypted at rest").assertIsDisplayed()
    }

    @Test
    fun recordingOffersStopAsTheMainControlAndPauseBesideIt() {
        show(state(RecordingState.RECORDING))
        compose.onNodeWithText("Recording").assertIsDisplayed()
        compose.onNodeWithTag(RECORD_MAIN_CONTROL_TAG).assertContentDescriptionEquals("Stop and save").performClick()
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("stop", "pause"), events)
    }

    @Test
    fun aNudgeShowsOutsideFocusModeOnly() {
        val nudge = LiveNudge(atMs = 1_000L, type = LiveNudgeType.FASTER_THAN_USUAL)
        show(state(RecordingState.RECORDING, nudge = nudge))
        compose.waitForIdle()
        compose.onAllNodesWithText("Faster than your usual pace").assertCountEquals(1)
    }

    @Test
    fun focusModeHidesTheNudge() {
        val nudge = LiveNudge(atMs = 1_000L, type = LiveNudgeType.FASTER_THAN_USUAL)
        show(state(RecordingState.RECORDING, focusMode = true, nudge = nudge))
        compose.waitForIdle()
        compose.onAllNodesWithText("Faster than your usual pace").assertCountEquals(0)
        compose.onNodeWithTag(FOCUS_MODE_TOGGLE_TAG).performClick()
        assertEquals(listOf("focus:false"), events)
    }
}
