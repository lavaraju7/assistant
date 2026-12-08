package com.assistant

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.RecordingTarget
import com.assistant.engine.speech.audio.AudioRecorderImpl
import com.assistant.engine.speech.audio.AudioStorageCipher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DevicePracticeRecordingTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setup() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            context.packageName,
            android.Manifest.permission.RECORD_AUDIO
        )
    }

    @Test
    fun testHardwareMicrophoneRecordingPauseResumeAndStop(): Unit = runBlocking {
        val cipher = AudioStorageCipher()
        val recorder = AudioRecorderImpl(cipher, dispatchers = AppDispatchers.platform())

        val outputFile = File(context.filesDir, "test_live_practice_${System.currentTimeMillis()}.encwav")
        val target = RecordingTarget(
            id = UUID.randomUUID().toString(),
            outputUri = outputFile.absolutePath
        )

        val receivedFrames = mutableListOf<AudioFrame>()
        val collectJob = launch {
            recorder.start(target).collect { frame ->
                receivedFrames.add(frame)
            }
        }

        // Record for 1.5 seconds
        kotlinx.coroutines.delay(1500)
        assertTrue("Should have collected live audio frames", receivedFrames.isNotEmpty())

        // Pause
        recorder.pause()
        // Allow in-flight buffer read (up to 100ms) to settle
        kotlinx.coroutines.delay(150)
        val countAtPause = receivedFrames.size
        kotlinx.coroutines.delay(500)
        val countDuringPause = receivedFrames.size
        assertEquals("No new frames should be collected while paused", countAtPause, countDuringPause)

        // Resume
        recorder.resume()
        kotlinx.coroutines.delay(1000)
        assertTrue("New frames should arrive after resume", receivedFrames.size > countAtPause)

        // Stop
        val info = recorder.stop()
        collectJob.cancel()

        assertTrue("Output encrypted file should exist", outputFile.exists())
        assertTrue("Duration should be around 2.5s (>= 2000ms)", info.durationMs >= 2000L)
        assertTrue("Total samples should be >= 32,000", info.sampleCount >= 32000L)

        // Verify encrypted format at rest:
        val bytes = outputFile.readBytes()
        assertEquals('E'.code.toByte(), bytes[0])
        assertEquals('N'.code.toByte(), bytes[1])
        assertEquals('C'.code.toByte(), bytes[2])
        assertEquals('W'.code.toByte(), bytes[3])
        assertEquals('A'.code.toByte(), bytes[4])
        assertEquals('V'.code.toByte(), bytes[5])
        assertEquals('0'.code.toByte(), bytes[6])
        assertEquals('1'.code.toByte(), bytes[7])

        // Verify decryption roundtrip
        val decryptedSamples = cipher.decryptToShortArray(outputFile)
        assertEquals(info.sampleCount, decryptedSamples.size.toLong())

        outputFile.delete()
    }
}
