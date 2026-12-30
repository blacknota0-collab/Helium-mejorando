package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveFileStager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Main-process ForegroundService (`dataSync`) ready for verified TDLib background uploads.
 *
 * Android 14/15 safeguards:
 * - Overrides `onTimeout(startId, fgsType)` to gracefully pause active jobs and call `stopSelf()`
 *   before the 6-hour `dataSync` quota triggers a system crash.
 * - Uses a silent low-importance notification channel (`IMPORTANCE_LOW`).
 * - Runs in the main process (not `:ai_worker`) so TDLib SQLite DB locks are never duplicated.
 */
class TeleDriveUploadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification("Preparando cola segura de TeleDrive…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        serviceScope.launch {
            TeleDriveFileStager.cleanupOrphanStagingFiles(applicationContext)
            val dao = TeleDriveDatabase.getInstance(applicationContext).teleDriveDao()
            val pending = dao.getNextPendingJob()
            if (pending == null) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return@launch
            }
            // No verified TDLib AAR is bundled yet, so keep jobs safely queued without faking uploads.
            val note = buildNotification("Archivo listo en cola (${pending.displayName}) — esperando motor TDLib.")
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, note)
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        serviceScope.launch {
            runCatching {
                TeleDriveDatabase.getInstance(applicationContext).teleDriveDao().pauseActiveForTimeout()
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val existing = mgr.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Transferencias TeleDrive",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progreso silencioso de subidas y descargas seguras de TeleDrive."
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("TeleDrive")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "teledrive_sync_channel"
        private const val NOTIFICATION_ID = 4208
    }
}
