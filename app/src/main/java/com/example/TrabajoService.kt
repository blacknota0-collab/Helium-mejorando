package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Keeps local inference (chat/groups or Image Studio queue) alive in the background
 * on aggressive OEMs like Samsung One UI, showing live progress and a "Detener" button.
 */
class TrabajoService : Service() {

    companion object {
        const val CHANNEL_ID = "t"
        const val NOTIF_ID = 2
        const val EXTRA_TITLE = "nombre"
        const val EXTRA_TEXT = "texto"
        const val EXTRA_PROGRESS = "progreso"
        const val EXTRA_PROGRESS_MAX = "progreso_max"
        const val ACTION_STOP = "com.example.action.STOP_WORK"

        // CONFLATED channel guarantees we never lose the "stop" signal even if the
        // collector hasn't started yet, and it deduplicates bursts to a single event.
        private val _stopSignals = Channel<Unit>(Channel.CONFLATED)
        val stopSignals = _stopSignals.receiveAsFlow()
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            _stopSignals.trySend(Unit)
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "En curso", NotificationManager.IMPORTANCE_LOW),
            )
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Chat Local"
        val body = intent?.getStringExtra(EXTRA_TEXT) ?: "Generando respuesta local…"
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        val progressMax = intent?.getIntExtra(EXTRA_PROGRESS_MAX, 0) ?: 0

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TrabajoService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder.setSmallIcon(R.drawable.ic_chatlocal_fg)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    "Detener",
                    stopIntent,
                ).build(),
            )

        if (progressMax > 0 && progress in 0..progressMax) {
            builder.setProgress(progressMax, progress, false)
        }

        startForeground(NOTIF_ID, builder.build())

        // Acquire or renew wake lock safely. onStartCommand may be called multiple
        // times for progress updates — we must not leak a previous lock.
        val existing = wakeLock
        if (existing == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "chatlocal:respuesta")
                .apply { acquire(15 * 60 * 1000L) }
        } else if (!existing.isHeld) {
            existing.acquire(15 * 60 * 1000L)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }
}
