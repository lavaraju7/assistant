package com.assistant.engine.speech

import com.assistant.domain.common.AppDispatchers
import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.PlaybackStatus
import com.assistant.domain.speech.RecordingTarget
import com.assistant.engine.speech.asr.SherpaAsrEngine
import com.assistant.engine.speech.audio.AudioPlayerImpl
import com.assistant.engine.speech.audio.AudioRecorderImpl
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.domain.residency.ModelResolver
import com.assistant.engine.speech.vad.SherpaVadEngine
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class DeviceSpeechEngineTest {

    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    private lateinit var context: Context
    private lateinit var cipher: AudioStorageCipher
    private lateinit var vadEngine: SherpaVadEngine
    private lateinit var asrEngine: SherpaAsrEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        cipher = AudioStorageCipher()
        // The models are pushed to /data/local/tmp by hand for device tests; the app resolves
        // the installed VAD model the same way through ModelResolver.
        vadEngine = SherpaVadEngine(object : ModelResolver {
            override suspend fun getActiveModel(role: ModelRole): InstalledModel? =
                if (role != ModelRole.VAD) null else InstalledModel(
                    id = "silero-vad-v4",
                    role = ModelRole.VAD,
                    runtime = "sherpa-onnx",
                    displayName = "Silero VAD",
                    fileName = "silero_vad.onnx",
                    path = "/data/local/tmp/sherpa/models/silero_vad.onnx",
                    sizeBytes = 0L,
                    sha256 = "",
                    status = ModelStatus.INSTALLED,
                    license = "MIT"
                )
        })
        asrEngine = SherpaAsrEngine(dispatchers = AppDispatchers.platform())
    }

    @Test
    fun testAudioStorageCipherKeystoreHardwareEncryptionAndRoundtrip() {
        val encryptedFile = File(context.cacheDir, "device_test_audio.enc")
        if (encryptedFile.exists()) encryptedFile.delete()

        val sampleCount = 3200
        val originalSamples = ShortArray(sampleCount) { i ->
            (sin(2.0 * Math.PI * 440.0 * i / 16000.0) * 16000.0).toInt().toShort()
        }

        val writer = cipher.createEncryptedWriter(encryptedFile, sampleRate = 16000, channels = 1)
        writer.writeChunk(originalSamples.copyOfRange(0, 1600))
        writer.writeChunk(originalSamples.copyOfRange(1600, 3200))
        writer.close()

        assertTrue("Encrypted file must exist", encryptedFile.exists())
        val rawBytes = encryptedFile.readBytes()

        // 1. Verify header starts with ENCWAV01
        val magic = rawBytes.copyOfRange(0, 8)
        assertArrayEquals("Must have ENCWAV01 magic", AudioStorageCipher.MAGIC, magic)

        // 2. Verify header does NOT contain plaintext RIFF / WAVE
        val header16 = String(rawBytes.copyOfRange(0, 16))
        assertFalse("Must not be plaintext RIFF", header16.contains("RIFF"))
        assertFalse("Must not be plaintext WAVE", header16.contains("WAVE"))

        // 3. Decrypt directly to ShortArray
        val decryptedSamples = cipher.decryptToShortArray(encryptedFile)
        assertEquals(originalSamples.size, decryptedSamples.size)
        assertArrayEquals(originalSamples, decryptedSamples)

        // 4. Decrypt to standard WAV file and inspect standard RIFF header
        val outputWav = File(context.cacheDir, "device_test_audio.wav")
        if (outputWav.exists()) outputWav.delete()
        cipher.decryptToWavFile(encryptedFile, outputWav)

        assertTrue(outputWav.exists())
        val wavBytes = outputWav.readBytes()
        assertEquals(44 + sampleCount * 2, wavBytes.size)
        assertEquals("RIFF", String(wavBytes.copyOfRange(0, 4)))
        assertEquals("WAVE", String(wavBytes.copyOfRange(8, 12)))

        encryptedFile.delete()
        outputWav.delete()
    }

    @Test
    fun testSherpaVadEngineDetectsSpeechSegments() {
        runBlocking {

        val wavFile = File("/data/local/tmp/sherpa/models/whisper-base.en/0.wav")
        assertTrue("Test wav 0.wav must exist on phone", wavFile.exists())
        val realSpeech = readPcmFromWav(wavFile)

        val sampleRate = 16000
        val frames = mutableListOf<AudioFrame>()
        var timestamp = 0L

        // 5 frames silence (500 ms)
        repeat(5) {
            frames.add(AudioFrame(ShortArray(1600) { 0 }, sampleRate, timestamp))
            timestamp += 100
        }

        // Chunk real speech into 1600-sample frames (100 ms)
        var offset = 0
        while (offset < realSpeech.size) {
            val end = minOf(offset + 1600, realSpeech.size)
            val chunk = realSpeech.copyOfRange(offset, end)
            frames.add(AudioFrame(chunk, sampleRate, timestamp))
            timestamp += (chunk.size * 1000L) / sampleRate
            offset = end
        }

        // 5 frames trailing silence (500 ms)
        repeat(5) {
            frames.add(AudioFrame(ShortArray(1600) { 0 }, sampleRate, timestamp))
            timestamp += 100
        }

        val pcmFlow = flow {
            for (frame in frames) {
                emit(frame)
            }
        }

        val segments = vadEngine.segments(pcmFlow).toList()
        assertTrue("VAD should detect at least one speech segment on real audio", segments.isNotEmpty())

        val speechSeg = segments.first()
        assertTrue("Speech segment should start after silence (~500ms)", speechSeg.startMs >= 300L)
        assertTrue("Speech segment is marked speech", speechSeg.isSpeech)
        }
    }

    @Test
    fun testSherpaAsrEngineLoadsWhisperAndTranscribesRealAudio() {
        runBlocking {
        val model = InstalledModel(
            id = "whisper-base.en",
            role = ModelRole.ASR,
            runtime = "sherpa-onnx",
            displayName = "Whisper Base En",
            fileName = "whisper-base.en",
            path = "/data/local/tmp/sherpa/models/whisper-base.en",
            sizeBytes = 160_000_000L,
            sha256 = "",
            status = ModelStatus.INSTALLED,
            license = "MIT"
        )

        val loadResult = asrEngine.load(model)
        assertTrue("ASR load must succeed: $loadResult", loadResult is LoadResult.Success)
        assertTrue("ASR must be reported as loaded", asrEngine.isLoaded)

        // Read real wav file from /data/local/tmp/sherpa/models/whisper-base.en/0.wav
        val wavFile = File("/data/local/tmp/sherpa/models/whisper-base.en/0.wav")
        assertTrue("Test wav 0.wav must exist on phone", wavFile.exists())

        val pcmSamples = readPcmFromWav(wavFile)
        assertTrue("Pcm samples should be > 1000", pcmSamples.size > 1000)

        val asrResult = asrEngine.transcribe(pcmSamples, offsetMs = 0L)

        assertTrue("Transcribed text should not be blank", asrResult.text.isNotBlank())
        assertTrue("Words list should not be empty", asrResult.words.isNotEmpty())

        // Clean unload
        asrEngine.unload()
        assertFalse("ASR must be reported as unloaded after unload()", asrEngine.isLoaded)
        }
    }

    @Test
    fun testAudioRecorderRecordPauseResumeAndStop() {
        runBlocking {
            val recorder = AudioRecorderImpl(cipher, dispatchers = AppDispatchers.platform())
            val encryptedFile = File(context.cacheDir, "live_record_test.enc")
            if (encryptedFile.exists()) encryptedFile.delete()

            val target = RecordingTarget(
                id = "test-rec-live",
                outputUri = encryptedFile.absolutePath
            )

            val frames = mutableListOf<AudioFrame>()
            val recordJob = launch {
                recorder.start(target).collect { frame ->
                    frames.add(frame)
                }
            }

            // Record for 400 ms
            delay(400)
            assertTrue("Recorder should be emitting frames", frames.isNotEmpty())

            // Pause for 200 ms
            recorder.pause()
            val countAtPause = frames.size
            delay(200)

            // Resume for 300 ms
            recorder.resume()
            delay(300)

            // Stop
            val info = recorder.stop()
            recordJob.cancelAndJoin()

            assertTrue("Recorded duration should be > 200 ms", info.durationMs > 200L)
            assertTrue("Total samples should be > 0", info.sampleCount > 0)
            assertTrue("Encrypted file must exist", encryptedFile.exists())

            // Header check: ENCWAV01 magic
            val rawBytes = encryptedFile.readBytes()
            assertArrayEquals(AudioStorageCipher.MAGIC, rawBytes.copyOfRange(0, 8))

            // Decrypt check: sample count matches recorded count
            val decrypted = cipher.decryptToShortArray(encryptedFile)
            assertEquals("Decrypted sample count should equal recorded samples", info.sampleCount, decrypted.size.toLong())

            encryptedFile.delete()
        }
    }

    @Test
    fun testAudioPlayerPlaybackAndCacheCleanup() {
        runBlocking {
            val encryptedFile = File(context.cacheDir, "player_test_audio.encwav")
            if (encryptedFile.exists()) encryptedFile.delete()

            // 1. Generate 2 seconds of 440 Hz synthetic audio and encrypt with Keystore cipher
            val sampleRate = 16000
            val sampleCount = sampleRate * 2 // 2 seconds
            val originalSamples = ShortArray(sampleCount) { i ->
                (sin(2.0 * Math.PI * 440.0 * i / sampleRate.toDouble()) * 16000.0).toInt().toShort()
            }

            val writer = cipher.createEncryptedWriter(encryptedFile, sampleRate = sampleRate, channels = 1)
            writer.writeChunk(originalSamples)
            writer.close()

            assertTrue("Encrypted file must exist", encryptedFile.exists())

            // 2. Initialize AudioPlayerImpl
            val player = AudioPlayerImpl(context, cipher, dispatchers = AppDispatchers.platform())
            assertEquals(PlaybackStatus.IDLE, player.state.value.status)

            // 3. Prepare audio player with encrypted file
            player.prepare(encryptedFile.absolutePath)
            assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
            assertTrue("Duration should be approx 2000 ms", player.state.value.durationMs in 1800L..2200L)
            assertEquals(0L, player.state.value.currentPositionMs)

            // 4. Verify temporary cache file exists in context.cacheDir
            val cacheFilesBeforeRelease = context.cacheDir.listFiles { _, name ->
                name.startsWith("playback_temp_") && name.endsWith(".wav")
            }
            assertTrue("Temporary WAV cache file must exist during playback readiness", !cacheFilesBeforeRelease.isNullOrEmpty())

            // 5. Play audio and verify playing state
            player.play()
            delay(300)
            assertEquals(PlaybackStatus.PLAYING, player.state.value.status)
            assertTrue("Current position should advance while playing", player.state.value.currentPositionMs > 0L)

            // 6. Seek audio
            player.seekTo(1000L)
            assertEquals(1000L, player.state.value.currentPositionMs)

            // 7. Pause audio
            player.pause()
            assertEquals(PlaybackStatus.PAUSED, player.state.value.status)

            // 8. Release audio player and verify immediate cache cleanup
            player.release()
            assertEquals(PlaybackStatus.IDLE, player.state.value.status)

            val cacheFilesAfterRelease = context.cacheDir.listFiles { _, name ->
                name.startsWith("playback_temp_") && name.endsWith(".wav")
            }
            assertTrue(
                "Temporary WAV cache file must be deleted upon release (zero plaintext audio at rest)",
                cacheFilesAfterRelease.isNullOrEmpty()
            )

            encryptedFile.delete()
        }
    }

    private fun readPcmFromWav(file: File): ShortArray {
        val bytes = file.readBytes()
        // Standard 44 byte header, skip to data
        val dataOffset = 44
        val sampleCount = (bytes.size - dataOffset) / 2
        val samples = ShortArray(sampleCount)
        val buf = ByteBuffer.wrap(bytes, dataOffset, bytes.size - dataOffset).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            samples[i] = buf.short
        }
        return samples
    }
}
