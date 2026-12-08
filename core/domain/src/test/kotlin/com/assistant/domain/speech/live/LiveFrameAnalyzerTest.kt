package com.assistant.domain.speech.live

import com.assistant.domain.speech.metrics.RmsLoudnessEstimator
import com.assistant.domain.speech.metrics.YinPitchEstimator
import org.junit.Assert.assertEquals
import org.junit.Test

/** P2.3 Task 2: live frames match the offline analysis exactly. */
class LiveFrameAnalyzerTest {

    @Test
    fun chunkedFramesEqualTheOfflineFramesOfTheWholeRecording() {
        val audio = LiveTestAudio.tone(1_000, hz = 180.0) + LiveTestAudio.silence(300) + LiveTestAudio.tone(700, hz = 120.0)
        val live = LiveTestAudio.frames(audio)

        val floats = FloatArray(audio.size) { audio[it] / 32768.0f }
        val pitch = YinPitchEstimator(sampleRate = LiveTestAudio.RATE).processAudio(floats)
        val db = RmsLoudnessEstimator(sampleRate = LiveTestAudio.RATE).processAudio(floats)

        assertEquals(pitch.size, live.size)
        live.forEachIndexed { i, f ->
            assertEquals(i * 10L, f.timeMs)
            assertEquals(pitch[i], f.pitch)
            assertEquals(db[i], f.dbfs, 1e-9)
        }
    }

    @Test
    fun framesCarryTheChunkStartTime() {
        val live = LiveTestAudio.frames(LiveTestAudio.tone(200), startMs = 5_000L)
        assertEquals(5_000L, live.first().timeMs)
    }
}
