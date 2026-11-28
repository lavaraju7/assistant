package com.assistant.engine.speech.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.RecordingInfo
import com.assistant.domain.speech.RecordingTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioRecorderImpl @Inject constructor(
    private val audioCipher: AudioStorageCipher
) : AudioRecorder {

    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
    private val mutex = Mutex()

    private var activeTarget: RecordingTarget? = null
    private var activeWriter: EncryptedWavWriter? = null
    private var audioRecord: AudioRecord? = null

    private val isRecording = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)

    private var totalSamplesRecorded = 0L
    private var recordingStartTimeMs = 0L
    private var totalPausedDurationMs = 0L
    private var pauseStartTimeMs = 0L

    companion object {
        const val SAMPLE_RATE = 16000
        const val FRAME_SIZE_SAMPLES = 1600 // 100 ms frames at 16 kHz
    }

    @SuppressLint("MissingPermission")
    override fun start(target: RecordingTarget): Flow<AudioFrame> = channelFlow {
        mutex.withLock {
            if (isRecording.get()) {
                throw IllegalStateException("Audio recording is already in progress")
            }

            activeTarget = target
            totalSamplesRecorded = 0L
            totalPausedDurationMs = 0L
            recordingStartTimeMs = System.currentTimeMillis()
            isRecording.set(true)
            isPaused.set(false)

            val outputPath = if (target.outputUri.startsWith("file://")) {
                target.outputUri.removePrefix("file://")
            } else {
                target.outputUri
            }
            val outputFile = File(outputPath)
            activeWriter = audioCipher.createEncryptedWriter(outputFile, SAMPLE_RATE, 1, 16)

            val minBufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minBufferSize, FRAME_SIZE_SAMPLES * 2 * 2)

            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                audioRecord?.release()
                audioRecord = null
                activeWriter?.close()
                activeWriter = null
                isRecording.set(false)
                throw IllegalStateException("Failed to initialize AudioRecord (check permissions and device state)")
            }

            audioRecord?.startRecording()
        }

        val buffer = ShortArray(FRAME_SIZE_SAMPLES)

        try {
            while (isActive && isRecording.get()) {
                if (isPaused.get()) {
                    kotlinx.coroutines.delay(50)
                    continue
                }

                val record = audioRecord ?: break
                val readCount = record.read(buffer, 0, buffer.size)

                if (readCount > 0) {
                    val frameSamples = buffer.copyOf(readCount)
                    val currentElapsedMs = System.currentTimeMillis() - recordingStartTimeMs - totalPausedDurationMs

                    activeWriter?.writeChunk(frameSamples)
                    totalSamplesRecorded += readCount

                    send(
                        AudioFrame(
                            samples = frameSamples,
                            sampleRate = SAMPLE_RATE,
                            timestampMs = currentElapsedMs
                        )
                    )
                } else if (readCount < 0) {
                    // AudioRecord read error
                    break
                }
            }
        } finally {
            // Channel closure cleanup
        }

        awaitClose {
            // When collector cancels without calling stop()
            if (isRecording.get()) {
                cleanupRecording()
            }
        }
    }.flowOn(dispatcher)

    override suspend fun pause() = withContext(dispatcher) {
        mutex.withLock {
            if (isRecording.get() && !isPaused.get()) {
                isPaused.set(true)
                pauseStartTimeMs = System.currentTimeMillis()
            }
        }
    }

    override suspend fun resume() = withContext(dispatcher) {
        mutex.withLock {
            if (isRecording.get() && isPaused.get()) {
                isPaused.set(false)
                totalPausedDurationMs += (System.currentTimeMillis() - pauseStartTimeMs)
            }
        }
    }

    override suspend fun stop(): RecordingInfo = withContext(dispatcher) {
        mutex.withLock {
            val target = activeTarget
                ?: throw IllegalStateException("No active recording session to stop")

            isRecording.set(false)

            try {
                audioRecord?.apply {
                    if (recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        stop()
                    }
                    release()
                }
            } catch (ignored: Exception) {
            } finally {
                audioRecord = null
            }

            try {
                activeWriter?.close()
            } catch (ignored: Exception) {
            } finally {
                activeWriter = null
            }

            val durationMs = (totalSamplesRecorded * 1000L) / SAMPLE_RATE
            val info = RecordingInfo(
                id = target.id,
                durationMs = durationMs,
                sampleCount = totalSamplesRecorded,
                uri = target.outputUri
            )

            isPaused.set(false)
            activeTarget = null

            info
        }
    }

    private fun cleanupRecording() {
        try {
            audioRecord?.apply {
                if (recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    stop()
                }
                release()
            }
        } catch (ignored: Exception) {
        } finally {
            audioRecord = null
        }

        try {
            activeWriter?.close()
        } catch (ignored: Exception) {
        } finally {
            activeWriter = null
        }

        isRecording.set(false)
        isPaused.set(false)
        activeTarget = null
    }
}
