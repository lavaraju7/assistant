package com.assistant.engine.speech.audio

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.speech.SpeechAudio
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.assistant.domain.speech.AudioFrame
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.RecordingInfo
import com.assistant.domain.speech.RecordingTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.buffer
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
    private val audioCipher: AudioStorageCipher,
    dispatchers: AppDispatchers
) : AudioRecorder {

    // Not a native-engine dispatcher: the capture loop blocks for the whole recording, and
    // pause, resume and stop must still run beside it.
    private val dispatcher: CoroutineDispatcher = dispatchers.io
    private val mutex = Mutex()

    /** The recording in progress. Only its capture loop touches the AudioRecord and writer. */
    private var activeSession: CaptureSession? = null

    companion object {
        const val SAMPLE_RATE = SpeechAudio.SAMPLE_RATE_HZ
        const val FRAME_SIZE_SAMPLES = 1600 // 100 ms frames at 16 kHz

        /**
         * Frames buffered for a slow collector (30 s). Beyond that the oldest live frames are
         * dropped rather than blocking the mic loop; the file still gets every sample (F7).
         */
        const val FRAME_BUFFER = 300
    }

    /**
     * One recording. The capture loop owns [audioRecord] and [writer] and releases them
     * itself, so [stop] never releases a recorder or closes a stream the loop is using
     * (PRAGMA_FINDINGS F7).
     */
    private class CaptureSession(
        val target: RecordingTarget,
        val audioRecord: AudioRecord,
        val writer: EncryptedWavWriter
    ) {
        val isRecording = AtomicBoolean(true)
        val isPaused = AtomicBoolean(false)
        val startTimeMs = System.currentTimeMillis()
        @Volatile var totalPausedDurationMs = 0L
        @Volatile var pauseStartTimeMs = 0L

        /** Completed with the number of samples written once the loop has released everything. */
        val finished = CompletableDeferred<Long>()
        private var released = false

        fun release(samplesWritten: Long) {
            if (released) return
            released = true
            try {
                if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) audioRecord.stop()
                audioRecord.release()
            } catch (_: Exception) {
                // Releasing a recorder that failed mid-recording: nothing more can be done.
            }
            try {
                writer.close()
            } catch (_: Exception) {
                // The samples already written stay readable; a truncated last chunk is tolerated.
            }
            finished.complete(samplesWritten)
        }
    }

    @SuppressLint("MissingPermission")
    override fun start(target: RecordingTarget): Flow<AudioFrame> = channelFlow {
        val session = mutex.withLock {
            if (activeSession != null) {
                throw IllegalStateException("Audio recording is already in progress")
            }
            openSession(target).also { activeSession = it }
        }

        val buffer = ShortArray(FRAME_SIZE_SAMPLES)
        var samplesWritten = 0L
        var endedNormally = false
        try {
            session.audioRecord.startRecording()
            while (isActive && session.isRecording.get()) {
                if (session.isPaused.get()) {
                    delay(50)
                    continue
                }

                val readCount = session.audioRecord.read(buffer, 0, buffer.size)
                if (readCount > 0) {
                    val frameSamples = buffer.copyOf(readCount)
                    val elapsedMs = System.currentTimeMillis() - session.startTimeMs - session.totalPausedDurationMs

                    session.writer.writeChunk(frameSamples)
                    samplesWritten += readCount

                    send(AudioFrame(samples = frameSamples, sampleRate = SAMPLE_RATE, timestampMs = elapsedMs))
                } else if (readCount < 0) {
                    break // AudioRecord read error
                }
            }
            endedNormally = true
        } finally {
            session.release(samplesWritten)
            if (!endedNormally) {
                // Cancelled or failed without stop(): free the recorder for the next start.
                withContext(NonCancellable) {
                    mutex.withLock { if (activeSession === session) activeSession = null }
                }
            }
        }

        awaitClose {
            // Kept open until the collector leaves, as before; resources are already released.
        }
    }.buffer(FRAME_BUFFER, BufferOverflow.DROP_OLDEST).flowOn(dispatcher)

    @SuppressLint("MissingPermission")
    private fun openSession(target: RecordingTarget): CaptureSession {
        val outputPath = target.outputUri.removePrefix("file://")
        val writer = audioCipher.createEncryptedWriter(File(outputPath), SAMPLE_RATE, 1, 16)

        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufferSize, FRAME_SIZE_SAMPLES * 2 * 2)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            writer.close()
            throw IllegalStateException("Failed to initialize AudioRecord (check permissions and device state)")
        }
        return CaptureSession(target, record, writer)
    }

    override suspend fun pause() = withContext(dispatcher) {
        mutex.withLock {
            val session = activeSession ?: return@withLock
            if (session.isRecording.get() && !session.isPaused.get()) {
                session.pauseStartTimeMs = System.currentTimeMillis()
                session.isPaused.set(true)
            }
        }
    }

    override suspend fun resume() = withContext(dispatcher) {
        mutex.withLock {
            val session = activeSession ?: return@withLock
            if (session.isRecording.get() && session.isPaused.get()) {
                session.totalPausedDurationMs += System.currentTimeMillis() - session.pauseStartTimeMs
                session.isPaused.set(false)
            }
        }
    }

    override suspend fun stop(): RecordingInfo = withContext(dispatcher) {
        val session = mutex.withLock {
            activeSession ?: throw IllegalStateException("No active recording session to stop")
        }
        // Ask the loop to finish and wait for it to release the recorder and close the file,
        // so the count includes the last frames.
        session.isRecording.set(false)
        val samples = session.finished.await()
        mutex.withLock { if (activeSession === session) activeSession = null }

        RecordingInfo(
            id = session.target.id,
            durationMs = (samples * 1000L) / SAMPLE_RATE,
            sampleCount = samples,
            uri = session.target.outputUri
        )
    }
}
