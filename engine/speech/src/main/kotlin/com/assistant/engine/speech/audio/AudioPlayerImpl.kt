package com.assistant.engine.speech.audio

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.speech.SpeechAudio
import kotlinx.coroutines.CancellationException
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioPlayerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioCipher: AudioStorageCipher,
    private val dispatchers: AppDispatchers
) : AudioPlayer {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    /** Bumped by every prepare and release, so a preparation that was overtaken is discarded. */
    private var preparation = 0L
    private var progressJob: Job? = null
    private val playerScope = CoroutineScope(dispatchers.main.immediate + SupervisorJob())

    // Earlier versions decrypted to playback_temp_*.wav in the cache folder; remove any left behind.
    init {
        cleanupOrphanedCacheFiles()
    }

    private fun cleanupOrphanedCacheFiles() {
        try {
            val cacheFiles = context.cacheDir.listFiles { _, name ->
                name.startsWith("playback_temp_") && name.endsWith(".wav")
            }
            cacheFiles?.forEach { it.delete() }
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
        }
    }

    override suspend fun prepare(sourceUri: String) = withContext(dispatchers.main.immediate) {
        cleanUp()
        val generation = preparation
        _state.value = PlaybackState(status = PlaybackStatus.PREPARING)

        var player: MediaPlayer? = null
        try {
            val encryptedFile = File(sourceUri)
            if (!encryptedFile.exists()) {
                throw IllegalArgumentException("Recording file does not exist: $sourceUri")
            }

            // Decrypted into memory and served through a MediaDataSource: no plaintext WAV is
            // ever written to the cache folder (O13).
            val wavBytes = withContext(dispatchers.io) {
                audioCipher.decryptToWavBytes(encryptedFile, sampleRate = SpeechAudio.SAMPLE_RATE_HZ, channels = 1)
            }
            if (generation != preparation) return@withContext // released or re-prepared meanwhile

            val created = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(InMemoryMediaDataSource(wavBytes))
            }
            player = created
            awaitPrepared(created)
            if (generation != preparation) {
                created.release()
                return@withContext
            }

            created.setOnCompletionListener {
                stopProgressUpdates()
                _state.update { current ->
                    current.copy(
                        status = PlaybackStatus.COMPLETED,
                        currentPositionMs = current.durationMs
                    )
                }
            }
            created.setOnErrorListener { _, what, extra ->
                stopProgressUpdates()
                _state.update { current ->
                    current.copy(
                        status = PlaybackStatus.ERROR,
                        errorMessage = "Playback error: what=$what, extra=$extra"
                    )
                }
                true
            }

            mediaPlayer = created
            player = null
            val duration = created.duration.toLong().coerceAtLeast(0L)
            _state.value = PlaybackState(
                status = PlaybackStatus.PAUSED,
                currentPositionMs = 0L,
                durationMs = duration
            )
        } catch (e: CancellationException) {
            player?.release()
            throw e
        } catch (e: Exception) {
            player?.release()
            if (generation != preparation) return@withContext
            cleanUp()
            _state.value = PlaybackState(
                status = PlaybackStatus.ERROR,
                errorMessage = e.message ?: "Failed to prepare audio player"
            )
        }
    }

    /** Prepares off the main thread (prepareAsync) and resumes on the player's callback (O13). */
    private suspend fun awaitPrepared(player: MediaPlayer) = suspendCancellableCoroutine { continuation ->
        player.setOnPreparedListener {
            if (continuation.isActive) continuation.resume(Unit)
        }
        player.setOnErrorListener { _, what, extra ->
            if (continuation.isActive) {
                continuation.resumeWithException(
                    IllegalStateException("Could not prepare playback: what=$what, extra=$extra")
                )
            }
            true
        }
        player.prepareAsync()
    }

    override suspend fun play() = withContext(dispatchers.main.immediate) {
        val player = mediaPlayer ?: return@withContext
        try {
            if (_state.value.status == PlaybackStatus.COMPLETED) {
                player.seekTo(0)
                _state.update { it.copy(currentPositionMs = 0L) }
            }
            player.start()
            _state.update { it.copy(status = PlaybackStatus.PLAYING) }
            startProgressUpdates()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(status = PlaybackStatus.ERROR, errorMessage = e.message) }
        }
    }

    override suspend fun pause() = withContext(dispatchers.main.immediate) {
        val player = mediaPlayer ?: return@withContext
        try {
            if (player.isPlaying) {
                player.pause()
            }
            stopProgressUpdates()
            val pos = player.currentPosition.toLong().coerceAtLeast(0L)
            _state.update { it.copy(status = PlaybackStatus.PAUSED, currentPositionMs = pos) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(status = PlaybackStatus.ERROR, errorMessage = e.message) }
        }
    }

    override suspend fun seekTo(positionMs: Long) = withContext(dispatchers.main.immediate) {
        val player = mediaPlayer ?: return@withContext
        try {
            val targetPos = positionMs.coerceIn(0L, _state.value.durationMs).toInt()
            player.seekTo(targetPos)
            _state.update { it.copy(currentPositionMs = targetPos.toLong()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(status = PlaybackStatus.ERROR, errorMessage = e.message) }
        }
    }

    override suspend fun stop() = withContext(dispatchers.main.immediate) {
        val player = mediaPlayer ?: return@withContext
        try {
            stopProgressUpdates()
            if (player.isPlaying) {
                player.pause()
            }
            player.seekTo(0)
            _state.update { it.copy(status = PlaybackStatus.PAUSED, currentPositionMs = 0L) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(status = PlaybackStatus.ERROR, errorMessage = e.message) }
        }
    }

    override suspend fun release() = withContext(dispatchers.main.immediate) {
        cleanUp()
        _state.value = PlaybackState(status = PlaybackStatus.IDLE)
    }

    private fun startProgressUpdates() {
        stopProgressUpdates()
        progressJob = playerScope.launch {
            while (isActive) {
                mediaPlayer?.let { player ->
                    if (player.isPlaying) {
                        val pos = player.currentPosition.toLong().coerceAtLeast(0L)
                        _state.update { it.copy(currentPositionMs = pos) }
                    }
                }
                delay(50L)
            }
        }
    }

    private fun stopProgressUpdates() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun cleanUp() {
        stopProgressUpdates()
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
        } finally {
            mediaPlayer = null
        }

        preparation++
    }
}
