package com.assistant.engine.speech.vad

import com.assistant.domain.speech.SpeechAudio
import kotlinx.coroutines.CancellationException
import com.assistant.domain.model.ModelRole
import com.assistant.domain.residency.ModelResolver
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.SpeechSegment
import com.assistant.domain.speech.VadActivity
import com.assistant.domain.speech.VadEngine
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Voice activity detection with the installed Silero VAD model (catalog role `VAD`), found
 * through [ModelResolver] like every other model. With no usable VAD model installed it falls
 * back to an energy threshold, so recordings still get pause analysis.
 */
@Singleton
class SherpaVadEngine @Inject constructor(
    private val modelResolver: ModelResolver
) : VadEngine {

    /** The installed VAD model's file, or null when none is installed or it cannot be read. */
    internal suspend fun findSileroVadModel(): File? =
        modelResolver.getActiveModel(ModelRole.VAD)
            ?.let { File(it.path) }
            ?.takeIf { it.isFile && it.canRead() }

    override fun segments(pcm: Flow<AudioFrame>): Flow<SpeechSegment> = flow {
        val modelFile = findSileroVadModel()

        if (modelFile != null) {
            // Silero VAD through sherpa-onnx native bridge
            var vad: Vad? = null
            try {
                val sileroConfig = SileroVadModelConfig.builder()
                    .setModel(modelFile.absolutePath)
                    .setMinSilenceDuration(0.25f)
                    .setMinSpeechDuration(0.25f)
                    .setThreshold(0.5f)
                    .build()

                val vadConfig = VadModelConfig.builder()
                    .setSileroVadModelConfig(sileroConfig)
                    .setSampleRate(SpeechAudio.SAMPLE_RATE_HZ)
                    .build()

                vad = Vad(vadConfig)

                pcm.collect { frame ->
                    val floatSamples = FloatArray(frame.samples.size) { i ->
                        frame.samples[i] / 32768.0f
                    }
                    vad.acceptWaveform(floatSamples)

                    while (!vad.empty()) {
                        val seg = vad.front()
                        vad.pop()
                        val startMs = SpeechAudio.durationMs(seg.start.toLong())
                        val endMs = startMs + SpeechAudio.durationMs(seg.samples.size.toLong())
                        if (endMs > startMs) {
                            emit(SpeechSegment(startMs = startMs, endMs = endMs, isSpeech = true))
                        }
                    }
                }

                vad.flush()
                while (!vad.empty()) {
                    val seg = vad.front()
                    vad.pop()
                    val startMs = SpeechAudio.durationMs(seg.start.toLong())
                    val endMs = startMs + SpeechAudio.durationMs(seg.samples.size.toLong())
                    if (endMs > startMs) {
                        emit(SpeechSegment(startMs = startMs, endMs = endMs, isSpeech = true))
                    }
                }
            } finally {
                try {
                    vad?.release()
                } catch (e: CancellationException) {
                    throw e
                } catch (ignored: Exception) {
                }
            }
        } else {
            // Energy-based fallback when model is not yet provisioned
            var inSpeech = false
            var currentSpeechStartMs = 0L
            var lastSpeechEndMs = 0L

            val silenceThresholdDbfs = -42.0 // Speech energy threshold in dBFS
            val minSpeechDurationMs = 250L

            pcm.collect { frame ->
                val rms = calculateFrameRmsDbfs(frame.samples)
                val isVoiced = rms > silenceThresholdDbfs
                val frameTimeMs = frame.timestampMs
                val frameDurationMs = (frame.samples.size * 1000L) / frame.sampleRate

                if (isVoiced) {
                    if (!inSpeech) {
                        inSpeech = true
                        currentSpeechStartMs = frameTimeMs
                    }
                    lastSpeechEndMs = frameTimeMs + frameDurationMs
                } else {
                    if (inSpeech) {
                        val speechDur = lastSpeechEndMs - currentSpeechStartMs
                        if (speechDur >= minSpeechDurationMs) {
                            emit(SpeechSegment(startMs = currentSpeechStartMs, endMs = lastSpeechEndMs, isSpeech = true))
                        }
                        inSpeech = false
                    }
                }
            }

            if (inSpeech) {
                val speechDur = lastSpeechEndMs - currentSpeechStartMs
                if (speechDur >= minSpeechDurationMs) {
                    emit(SpeechSegment(startMs = currentSpeechStartMs, endMs = lastSpeechEndMs, isSpeech = true))
                }
            }
        }
    }

    override fun activity(pcm: Flow<AudioFrame>): Flow<VadActivity> = flow {
        val modelFile = findSileroVadModel()
        if (modelFile == null) {
            // Same energy gate as segments(), with the same 250 ms hangover as Silero.
            var lastVoicedEndMs = Long.MIN_VALUE / 2
            pcm.collect { frame ->
                val endMs = frame.timestampMs + frame.samples.size * 1000L / frame.sampleRate
                if (calculateFrameRmsDbfs(frame.samples) > ENERGY_THRESHOLD_DBFS) lastVoicedEndMs = endMs
                emit(VadActivity(frame, isSpeech = endMs - lastVoicedEndMs < LIVE_HANGOVER_MS))
            }
            return@flow
        }
        val vad = Vad(liveConfig(modelFile))
        try {
            pcm.collect { frame ->
                vad.acceptWaveform(FloatArray(frame.samples.size) { frame.samples[it] / 32768.0f })
                // Closed segments are not needed live; drop them so the queue does not grow.
                while (!vad.empty()) vad.pop()
                emit(VadActivity(frame, vad.isSpeechDetected()))
            }
        } finally {
            vad.release()
        }
    }

    private fun liveConfig(modelFile: File): VadModelConfig =
        VadModelConfig.builder()
            .setSileroVadModelConfig(
                SileroVadModelConfig.builder()
                    .setModel(modelFile.absolutePath)
                    .setMinSilenceDuration(LIVE_HANGOVER_MS / 1000f)
                    .setMinSpeechDuration(0.25f)
                    .setThreshold(0.5f)
                    // The library's 5 s default forces cuts in long speech, which would hide a
                    // long run without a pause (LC2).
                    .setMaxSpeechDuration(LIVE_MAX_SPEECH_S)
                    .build()
            )
            .setSampleRate(SpeechAudio.SAMPLE_RATE_HZ)
            .build()

    private fun calculateFrameRmsDbfs(samples: ShortArray): Double {
        if (samples.isEmpty()) return -100.0
        var sumSquares = 0.0
        for (s in samples) {
            val norm = s.toDouble() / 32768.0
            sumSquares += norm * norm
        }
        val meanSquare = sumSquares / samples.size
        val rms = sqrt(meanSquare)
        return if (rms > 1e-7) 20.0 * log10(rms) else -100.0
    }

    private companion object {
        const val ENERGY_THRESHOLD_DBFS = -42.0
        const val LIVE_HANGOVER_MS = 250L
        const val LIVE_MAX_SPEECH_S = 600f
    }
}
