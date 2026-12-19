package com.assistant.speech

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.assistant.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The foreground service that holds the microphone while a recording runs out of sight (PLAN.md
 * U2e-3). It does no recording itself and uses no network: it shows the notification and passes the
 * Pause, Resume and Stop taps to [AndroidRecordingKeepAlive].
 */
@AndroidEntryPoint
class RecordingService : Service() {

    @Inject lateinit var keepAlive: AndroidRecordingKeepAlive

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> show(paused = false)
            ACTION_PAUSED -> show(paused = true)
            ACTION_RESUMED -> show(paused = false)
            ACTION_TAP_PAUSE -> keepAlive.onCommand(RecordingCommand.PAUSE)
            ACTION_TAP_RESUME -> keepAlive.onCommand(RecordingCommand.RESUME)
            ACTION_TAP_STOP -> keepAlive.onCommand(RecordingCommand.STOP)
        }
        return START_NOT_STICKY
    }

    private fun show(paused: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.recording_channel_name), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(if (paused) R.string.recording_notification_paused else R.string.recording_notification_title))
            .setContentText(getString(R.string.recording_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(if (paused) R.string.practice_btn_resume else R.string.practice_btn_pause), tap(if (paused) ACTION_TAP_RESUME else ACTION_TAP_PAUSE))
            .addAction(0, getString(R.string.practice_btn_stop), tap(ACTION_TAP_STOP))
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun tap(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, RecordingService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    companion object {
        const val ACTION_START = "com.assistant.recording.START"
        const val ACTION_PAUSED = "com.assistant.recording.PAUSED"
        const val ACTION_RESUMED = "com.assistant.recording.RESUMED"
        const val ACTION_TAP_PAUSE = "com.assistant.recording.TAP_PAUSE"
        const val ACTION_TAP_RESUME = "com.assistant.recording.TAP_RESUME"
        const val ACTION_TAP_STOP = "com.assistant.recording.TAP_STOP"
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 41
    }
}
