package com.assistant.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DeviceTtsBenchmarkTest {

    @Test
    fun testPlatformTtsVoicesAndOfflineSynthesis() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val initLatch = CountDownLatch(1)
        var ttsEngine: TextToSpeech? = null
        var initStatus = -1

        ttsEngine = TextToSpeech(context) { status ->
            initStatus = status
            initLatch.countDown()
        }

        val initialized = initLatch.await(5, TimeUnit.SECONDS)
        assertTrue("TTS failed to initialize within 5 seconds", initialized)
        assertEquals("TTS init returned error", TextToSpeech.SUCCESS, initStatus)
        assertNotNull(ttsEngine)

        val tts = ttsEngine!!
        val voices = tts.voices
        assertNotNull("Voices should not be null", voices)
        println("=== PLATFORM TTS DISCOVERY ===")
        println("Default engine: ${tts.defaultEngine}")
        println("Total voices installed: ${voices.size}")

        val englishVoices = voices.filter { it.locale.language == "en" }
        println("English voices: ${englishVoices.size}")

        val offlineEnglishVoices = englishVoices.filter { !it.isNetworkConnectionRequired }
        println("Offline English voices: ${offlineEnglishVoices.size}")

        for (voice in offlineEnglishVoices) {
            println("Voice: name=${voice.name}, locale=${voice.locale}, quality=${voice.quality}, latency=${voice.latency}, networkReq=${voice.isNetworkConnectionRequired}")
        }

        assertTrue("Expected at least one offline English voice on target phone", offlineEnglishVoices.isNotEmpty())

        // Test offline synthesis to file
        val targetVoice = offlineEnglishVoices.first()
        tts.voice = targetVoice

        val testText = "Welcome to the offline AI communication and interview assistant. Your voice metrics and privacy are fully protected."
        val outFile = File(context.cacheDir, "tts_sample.wav")
        if (outFile.exists()) outFile.delete()

        val synthLatch = CountDownLatch(1)
        var synthError: String? = null

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                synthLatch.countDown()
            }
            override fun onError(utteranceId: String?) {
                synthError = "Generic TTS synthesis error"
                synthLatch.countDown()
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                synthError = "TTS error code: $errorCode"
                synthLatch.countDown()
            }
        })

        val t0 = System.currentTimeMillis()
        val synthResult = tts.synthesizeToFile(testText, Bundle(), outFile, "test_utterance_1")
        assertEquals("synthesizeToFile failed to queue", TextToSpeech.SUCCESS, synthResult)

        val synthCompleted = synthLatch.await(10, TimeUnit.SECONDS)
        val elapsedMs = System.currentTimeMillis() - t0

        assertTrue("Synthesis timed out", synthCompleted)
        assertTrue("Synthesis reported error: $synthError", synthError == null)
        assertTrue("Synthesized file does not exist", outFile.exists())
        val fileSize = outFile.length()
        println("Offline TTS synthesis succeeded in $elapsedMs ms. Output file size: $fileSize bytes at ${outFile.absolutePath}")
        assertTrue("Synthesized WAV file is too small ($fileSize bytes)", fileSize > 10000)

        tts.shutdown()
    }

    private fun assertEquals(msg: String, expected: Int, actual: Int) {
        org.junit.Assert.assertEquals(msg, expected, actual)
    }
}
