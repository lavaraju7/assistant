package com.assistant.feature.practice

import com.assistant.ui.components.RecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How the recording states are shown (DESIGN-SPEC.md 6.3): paused and stopped never look alike. */
class RecStateTest {

    @Test
    fun eachRecordingStateHasItsOwnDesignState() {
        assertEquals(RecState.READY, recStateOf(RecordingState.IDLE, isStopping = false))
        assertEquals(RecState.RECORDING, recStateOf(RecordingState.RECORDING, isStopping = false))
        assertEquals(RecState.PAUSED, recStateOf(RecordingState.PAUSED, isStopping = false))
        assertEquals(RecState.STOPPED, recStateOf(RecordingState.STOPPED, isStopping = false))
    }

    @Test
    fun savingShowsAsStoppingFromRecordingOrPaused() {
        assertEquals(RecState.STOPPING, recStateOf(RecordingState.RECORDING, isStopping = true))
        assertEquals(RecState.STOPPING, recStateOf(RecordingState.PAUSED, isStopping = true))
        // Once stored, the take is stopped whatever the flag says.
        assertEquals(RecState.STOPPED, recStateOf(RecordingState.STOPPED, isStopping = true))
    }

    @Test
    fun anErrorHasNoRecordingState() {
        assertNull(recStateOf(RecordingState.ERROR, isStopping = false))
    }
}
