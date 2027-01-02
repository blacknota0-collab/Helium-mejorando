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
import com.example.data.security.NetworkShield
import com.example.data.teledrive.ExplorerFileCategory
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveCachedFileEntity
import com.example.data.teledrive.TeleDriveDatabase
import com.example.data.teledrive.TeleDriveFileStager
import com.example.data.teledrive.TeleDriveUploadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Main-process ForegroundService (`dataSync`) executing TeleDrive's FIFO upload queue sequentially
 * via [TdLibClientManager] while respecting anti-FLOOD_WAIT limits and Android 15's 6h quota.
 */
class TeleDriveUploadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val targetChatId = intent?.getLongExtra(EXTRA_TARGET_CHAT_ID, 0L) ?: 0L
        val targetFolderPath = intent?.getStringExtra(EXTRA_TARGET_FOLDER_PATH).orEmpty()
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
            val manager = TdLibClientManager.shared
            val effectiveChatId = targetChatId.takeIf { it != 0L } ?: manager.status.value.selectedFolderChatId

            if (manager.status.value.authState != TdAuthState.READY || effectiveChatId == 0L) {
                notifyText("Cola segura lista — conecta TDLib y elige un canal destino.")
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf(startId)
                return@launch
            }

            val uploadVideosAsDoc = com.example.data.teledrive.TeleDriveDrivePrefs.isUploadVideosAsDocument(applicationContext)
            var processedCount = 0
            while (true) {
                val job = dao.getNextPendingJob() ?: break
                if (com.example.data.teledrive.TeleDriveDrivePrefs.isUploadBlockedByNetwork(applicationContext)) {
                    notifyText("En pausa: sin Wi-Fi. Inicia la cola al conectarte.")
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf(startId)
                    return@launch
                }
                processedCount++
                val dest = job.targetChatId.takeIf { it != 0L } ?: effectiveChatId
                val folderPath = job.targetFolderPath.ifBlank {
                    targetFolderPath.ifBlank { manager.status.value.selectedVirtualFolderPath }
                }
                dao.updateJobStatus(job.id, TeleDriveUploadStatus.UPLOADING.name, 0)
                notifyText("Subiendo #$processedCount: ${job.displayName}…")

                val res = manager.uploadStagedFile(
                    context = applicationContext,
                    job = job.copy(targetFolderPath = folderPath),
                    targetChatId = dest,
                    forceAsDocument = uploadVideosAsDoc,
                    onProgress = { pct ->
                        serviceScope.launch {
                            dao.updateJobStatus(job.id, TeleDriveUploadStatus.UPLOADING.name, pct)
                        }
                        notifyText("Subiendo #$processedCount: ${job.displayName} ($pct%)")
                    },
                )

                if (res.isSuccess) {
                    val now = System.currentTimeMillis()
                    dao.updateJobStatus(job.id, TeleDriveUploadStatus.COMPLETED.name, 100)
                    dao.upsertCachedFiles(
                        listOf(
                            TeleDriveCachedFileEntity(
                                id = "up_${dest}_${job.sha256.take(12)}",
                                chatId = dest,
                                messageId = now,
                                fileId = 0,
                                fileName = job.displayName,
                                category = ExplorerFileCategory.classify(job.displayName, job.mimeType).name,
                                mimeType = job.mimeType,
                                sizeBytes = job.sizeBytes,
                                dateMs = now,
                                folderPath = folderPath,
                                sha256 = job.sha256,
                                cachedAtMs = now,
                            ),
                        ),
                    )
                    // Conservative gap between consecutive sends to protect against Telegram bans.
                    delay(1_600L)
                } else {
                    val err = NetworkShield.scrubSensitiveTokens(res.exceptionOrNull()?.message ?: "Error al subir")
                    val pausedByFlood = err.contains("FLOOD_WAIT", ignoreCase = true) ||
                        err.contains("anti-baneo", ignoreCase = true)
                    val nextStatus = if (pausedByFlood) {
                        TeleDriveUploadStatus.PAUSED_FLOOD_WAIT
                    } else {
                        TeleDriveUploadStatus.FAILED
                    }
                    dao.updateJobStatus(job.id, nextStatus.name, 0, err)
                    if (pausedByFlood) {
                        notifyText(err)
                        break
                    }
                }
            }

            stopForeground(STOP_FOREGROUND_REMOVE)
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

    private fun notifyText(text: String) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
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
        const val EXTRA_TARGET_CHAT_ID = "target_chat_id"
        const val EXTRA_TARGET_FOLDER_PATH = "target_folder_path"
        private const val CHANNEL_ID = "teledrive_sync_channel"
        private const val NOTIFICATION_ID = 4208
    }
}
