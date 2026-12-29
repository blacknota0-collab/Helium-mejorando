package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.Process
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Foreground worker host isolated in the `:ai_worker` process (`android:process=":ai_worker"`).
 *
 * Cross-process IPC design:
 * - Outbound stop signals: package-scoped broadcast (`ACTION_STOP_BROADCAST`) received by the
 *   main UI process via a `RECEIVER_NOT_EXPORTED` BroadcastReceiver so tapping "Detener" works
 *   reliably across Linux process boundaries.
 * - Inbound commands & telemetry: `Messenger` binder (`MSG_GET_WORKER_STATS`, `MSG_STOP_WORKER`)
 *   exposing the worker PID and real native heap usage (`Debug.getNativeHeapAllocatedSize()`).
 *
 * Keeps `stopSignals` for any in-process callers/tests.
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
        const val ACTION_STOP_BROADCAST = "com.example.action.STOP_WORK_IPC"
        const val EXTRA_WORKER_PID = "worker_pid"
        const val EXTRA_WORKER_NATIVE_HEAP_MB = "worker_native_heap_mb"

        // Messenger IPC command codes
        const val MSG_GET_WORKER_STATS = 1
        const val MSG_WORKER_STATS_REPLY = 2
        const val MSG_STOP_WORKER = 3

        private val _stopSignals = Channel<Unit>(Channel.CONFLATED)
        val stopSignals = _stopSignals.receiveAsFlow()
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private val messenger by lazy {
        Messenger(WorkerCommandHandler(this))
    }

    private class WorkerCommandHandler(
        private val service: TrabajoService,
    ) : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                MSG_GET_WORKER_STATS -> {
                    val reply = Message.obtain(null, MSG_WORKER_STATS_REPLY).apply {
                        data = Bundle().apply {
                            putInt(EXTRA_WORKER_PID, Process.myPid())
                            putLong(
                                EXTRA_WORKER_NATIVE_HEAP_MB,
                                Debug.getNativeHeapAllocatedSize() / 1_048_576L,
                            )
                        }
                    }
                    runCatching { msg.replyTo?.send(reply) }
                }

                MSG_STOP_WORKER -> service.dispatchStopAndShutdown()
                else -> super.handleMessage(msg)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            dispatchStopAndShutdown()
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

        // Acquire or renew wake lock safely without leaking across progress updates.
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

    private fun dispatchStopAndShutdown() {
        // Private package-scoped IPC broadcast reaches MainActivity/ViewModel in the UI process.
        val ipcStop = Intent(ACTION_STOP_BROADCAST).setPackage(packageName)
        sendBroadcast(ipcStop)
        _stopSignals.trySend(Unit)
        releaseWakeLock()
        stopSelf()
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }
}
