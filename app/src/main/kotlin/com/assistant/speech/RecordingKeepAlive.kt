package com.assistant.speech

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What the user can do from the recording notification (PLAN.md U2e-3). */
enum class RecordingCommand { PAUSE, RESUME, STOP }

/**
 * Keeps a recording alive while the app is out of sight (PLAN.md U2e-3, decision 112). Android
 * silences the microphone of an app that is not visible unless a foreground service of type
 * microphone runs with a notification. The service only holds that status: the capture itself is
 * unchanged, and nothing is sent anywhere. Its notification offers Pause, Resume and Stop, which
 * arrive here as [commands].
 */
interface RecordingKeepAlive {
    val commands: Flow<RecordingCommand>

    /** A recording started: show the notification and keep the microphone. Call while the app is visible. */
    fun begin()

    /** The recording was paused or resumed: the notification offers the matching action. */
    fun setPaused(paused: Boolean)

    /** The recording ended or was discarded: remove the notification. */
    fun end()
}

@Singleton
class AndroidRecordingKeepAlive @Inject constructor(
    @ApplicationContext private val context: Context
) : RecordingKeepAlive {

    private val _commands = MutableSharedFlow<RecordingCommand>(extraBufferCapacity = 4)
    override val commands: Flow<RecordingCommand> = _commands.asSharedFlow()

    /** Called by the service when a notification action is tapped. */
    internal fun onCommand(command: RecordingCommand) {
        _commands.tryEmit(command)
    }

    override fun begin() {
        // A start refused (no foreground-service permission to start now) must not end the recording:
        // it then simply stops when the app leaves the screen, as before.
        try {
            ContextCompat.startForegroundService(context, intent(RecordingService.ACTION_START))
        } catch (_: RuntimeException) {
        }
    }

    override fun setPaused(paused: Boolean) {
        try {
            context.startService(intent(if (paused) RecordingService.ACTION_PAUSED else RecordingService.ACTION_RESUMED))
        } catch (_: RuntimeException) {
        }
    }

    override fun end() {
        context.stopService(Intent(context, RecordingService::class.java))
    }

    private fun intent(action: String) = Intent(context, RecordingService::class.java).setAction(action)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RecordingKeepAliveModule {
    @Binds
    abstract fun keepAlive(impl: AndroidRecordingKeepAlive): RecordingKeepAlive
}
