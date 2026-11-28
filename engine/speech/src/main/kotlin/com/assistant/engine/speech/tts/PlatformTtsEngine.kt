package com.assistant.engine.speech.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.assistant.domain.speech.TtsEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Offline text-to-speech via the platform's own [TextToSpeech] (ARCHITECTURE.md decision 3):
 * question read-aloud is peripheral, so this avoids bundling a separate neural TTS model.
 * Only ever uses a voice reporting [android.speech.tts.Voice.isNetworkConnectionRequired] == false
 * (N1) - confirmed on the M1 benchmark device to have 28 such offline English voices available.
 *
 * PLAN.md M6 Task 8 (optional question read-aloud).
 */
@Singleton
class PlatformTtsEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : TtsEngine {

    private var tts: TextToSpeech? = null
    @Volatile private var offlineVoiceAvailable = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                val hasOfflineEnglishVoice = engine?.voices.orEmpty().any { voice ->
                    voice.locale.language == "en" && !voice.isNetworkConnectionRequired
                }
                if (hasOfflineEnglishVoice) {
                    val offlineVoice = engine!!.voices.first { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                    engine.voice = offlineVoice
                    offlineVoiceAvailable = true
                }
            }
        }
    }

    /** False until async init completes and an offline English voice is found; init is typically sub-second. */
    override val available: Boolean
        get() = offlineVoiceAvailable

    override suspend fun speak(text: String) {
        val engine = tts ?: return
        if (!available || text.isBlank()) return

        val utteranceId = UUID.randomUUID().toString()

        suspendCancellableCoroutine<Unit> { continuation ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId && continuation.isActive) continuation.resume(Unit)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId && continuation.isActive) continuation.resume(Unit)
                }

                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId && continuation.isActive) continuation.resume(Unit)
                }
            })

            continuation.invokeOnCancellation { engine.stop() }

            val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            if (result != TextToSpeech.SUCCESS && continuation.isActive) {
                continuation.resume(Unit)
            }
        }
    }

    override fun stop() {
        tts?.stop()
    }
}
