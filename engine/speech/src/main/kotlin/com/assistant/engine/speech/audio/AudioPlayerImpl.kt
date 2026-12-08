package com.assistant.engine.speech.audio

import kotlinx.coroutines.CancellationException
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.PlaybackState
import com.assistant.domain.speech.PlaybackStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioPlayerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioCipher: AudioStorageCipher
) : AudioPlayer {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var tempWavFile: File? = null
    private var progressJob: Job? = null
    private val playerScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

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

    override suspend fun prepare(sourceUri: String) = withContext(Dispatchers.Main.immediate) {
        cleanUp()
        _state.value = PlaybackState(status = PlaybackStatus.PREPARING)

        try {
            val encryptedFile = File(sourceUri)
            if (!encryptedFile.exists()) {
                throw IllegalArgumentException("Recording file does not exist: $sourceUri")
            }

            // Decrypt to transient cache file on IO dispatcher
            val cacheFile = withContext(Dispatchers.IO) {
                val file = File(context.cacheDir, "playback_temp_${System.currentTimeMillis()}.wav")
                audioCipher.decryptToWavFile(encryptedFile, file, sampleRate = 16000, channels = 1)
                file
            }
            tempWavFile = cacheFile

            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(cacheFile.absolutePath)
                prepare()

                setOnCompletionListener {
                    stopProgressUpdates()
                    _state.update { current ->
                        current.copy(
                            status = PlaybackStatus.COMPLETED,
                            currentPositionMs = current.durationMs
                        )
                    }
                }

                setOnErrorListener { _, what, extra ->
                    stopProgressUpdates()
                    _state.update { current ->
                        current.copy(
                            status = PlaybackStatus.ERROR,
                            errorMessage = "Playback error: what=$what, extra=$extra"
                        )
                    }
                    true
                }
            }

            mediaPlayer = player
            val duration = player.duration.toLong().coerceAtLeast(0L)
            _state.value = PlaybackState(
                status = PlaybackStatus.PAUSED,
                currentPositionMs = 0L,
                durationMs = duration
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cleanUp()
            _state.value = PlaybackState(
                status = PlaybackStatus.ERROR,
                errorMessage = e.message ?: "Failed to prepare audio player"
            )
        }
    }

    override suspend fun play() = withContext(Dispatchers.Main.immediate) {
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

    override suspend fun pause() = withContext(Dispatchers.Main.immediate) {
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

    override suspend fun seekTo(positionMs: Long) = withContext(Dispatchers.Main.immediate) {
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

    override suspend fun stop() = withContext(Dispatchers.Main.immediate) {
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

    override suspend fun release() = withContext(Dispatchers.Main.immediate) {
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

        try {
            tempWavFile?.let { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
        } finally {
            tempWavFile = null
        }
    }
}
