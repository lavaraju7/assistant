package com.assistant

import com.assistant.domain.common.AppDispatchers
import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingTarget
import com.assistant.engine.speech.audio.AudioPlayerImpl
import com.assistant.engine.speech.audio.AudioRecorderImpl
import com.assistant.engine.speech.audio.AudioStorageCipher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DevicePracticePlaybackTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private lateinit var cipher: AudioStorageCipher
    private lateinit var recorder: AudioRecorderImpl
    private lateinit var player: AudioPlayerImpl

    @Before
    fun setup() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.RECORD_AUDIO
        )
        cipher = AudioStorageCipher()
        recorder = AudioRecorderImpl(cipher, dispatchers = AppDispatchers.platform())
        player = AudioPlayerImpl(context, cipher, dispatchers = AppDispatchers.platform())
    }

    @Test
    fun testLiveRecordingAndDecryptedPlaybackRoundtripOnDevice() {
        runBlocking {
            val recordingFile = File(context.cacheDir, "live_playback_test_${UUID.randomUUID().toString().take(6)}.encwav")
            if (recordingFile.exists()) recordingFile.delete()

            val target = RecordingTarget(
                id = UUID.randomUUID().toString(),
                outputUri = recordingFile.absolutePath
            )

            val capturedFrames = mutableListOf<com.assistant.domain.speech.AudioFrame>()

            // 1. Record live microphone audio for 1.5 seconds
            val recordJob = launch {
                recorder.start(target).toList(capturedFrames)
            }
            delay(1500) // leaves room for microphone start-up latency

            // 2. Stop recording
            val info = recorder.stop()
            recordJob.cancelAndJoin()

            assertTrue("Recording duration should be >= 1000 ms, was ${info.durationMs}", info.durationMs >= 1000L)
            assertTrue("Sample count should be >= 16000", info.sampleCount >= 16000L)
            assertTrue("Encrypted file must exist", recordingFile.exists())

            // 3. Verify ENCWAV01 magic header
            val headerBytes = recordingFile.readBytes().take(8).toByteArray()
            assertArrayEquals(AudioStorageCipher.MAGIC, headerBytes)

            // 4. Prepare AudioPlayer with encrypted file
            assertEquals(PlaybackStatus.IDLE, player.state.value.status)
            player.prepare(info.uri)
            assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
            assertTrue("Duration reported by player should be >= 1000 ms", player.state.value.durationMs >= 1000L)
            assertEquals(0L, player.state.value.currentPositionMs)

            // 5. Playback decrypts into memory: no plaintext WAV may be written to cacheDir
            val cacheFilesBeforeRelease = context.cacheDir.listFiles { _, name ->
                name.startsWith("playback_temp_") && name.endsWith(".wav")
            }
            assertTrue("No plaintext WAV may be written for playback", cacheFilesBeforeRelease.isNullOrEmpty())

            // 6. Play audio
            player.play()
            delay(300)
            assertEquals(PlaybackStatus.PLAYING, player.state.value.status)
            assertTrue("Position should advance while playing", player.state.value.currentPositionMs > 0L)

            // 7. Seek to 500 ms
            player.seekTo(500L)
            assertEquals(500L, player.state.value.currentPositionMs)

            // 8. Pause audio
            player.pause()
            assertEquals(PlaybackStatus.PAUSED, player.state.value.status)

            // 9. Stop audio (rewinds to 0)
            player.stop()
            assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
            assertEquals(0L, player.state.value.currentPositionMs)

            // 10. Release audio player and verify immediate deletion of temporary plaintext file
            player.release()
            assertEquals(PlaybackStatus.IDLE, player.state.value.status)

            val cacheFilesAfterRelease = context.cacheDir.listFiles { _, name ->
                name.startsWith("playback_temp_") && name.endsWith(".wav")
            }
            assertTrue(
                "Temporary decrypted WAV cache file must be deleted upon release per ARCHITECTURE.md section 13",
                cacheFilesAfterRelease.isNullOrEmpty()
            )

            // Cleanup test recording
            recordingFile.delete()
            assertFalse(recordingFile.exists())
        }
    }
}
