package com.example.data.teledrive.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.example.data.teledrive.db.DriveDao
import com.example.data.teledrive.db.DriveSyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class FloodWaitException(
    val retryAfterSeconds: Long,
    message: String = "FLOOD_WAIT_$retryAfterSeconds",
) : RuntimeException(message)

class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
    private val driveDao: DriveDao,
    private val uploader: TdLibChannelUploader,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (com.example.data.teledrive.TeleDriveDrivePrefs.isUploadBlockedByNetwork(applicationContext)) {
            return@withContext Result.retry()
        }
        val entryId = inputData.getString(KEY_ENTRY_ID)
        val pendingList = if (!entryId.isNullOrBlank()) {
            listOfNotNull(driveDao.findById(entryId))
        } else {
            driveDao.getPendingUploads()
        }
        if (pendingList.isEmpty()) return@withContext Result.success()

        var needsRetry = false
        for (entry in pendingList) {
            val localPath = entry.localPath.orEmpty()
            val file = File(localPath)
            if (!file.exists() || !file.isFile) {
                driveDao.upsert(
                    entry.copy(
                        syncStatus = DriveSyncStatus.FAILED,
                        lastError = "El archivo pendiente ya no existe en el dispositivo.",
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
                continue
            }

            // Asegura copia duradera fuera de cacheDir antes del reintento.
            val durableFile = ensureDurableQueueCopy(applicationContext, entry.id, file)
            if (durableFile.absolutePath != file.absolutePath) {
                driveDao.upsert(
                    entry.copy(
                        localPath = durableFile.absolutePath,
                        syncStatus = DriveSyncStatus.UPLOADING,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
            } else {
                driveDao.upsert(
                    entry.copy(
                        syncStatus = DriveSyncStatus.UPLOADING,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
            }

            val folderName = entry.parentFolderId
                ?.let { driveDao.findById(it)?.name }
                ?: DEFAULT_BACKUP_FOLDER

            try {
                val remoteRef = uploader.uploadFile(
                    localFile = durableFile,
                    fileName = entry.name,
                    mimeType = entry.mimeType,
                    targetFolderName = folderName,
                    captionMeta = entry.remoteCaptionMeta,
                )
                driveDao.upsert(
                    entry.copy(
                        localPath = durableFile.absolutePath,
                        syncStatus = DriveSyncStatus.SYNCED,
                        remoteCaptionMeta = remoteRef.captionMeta ?: entry.remoteCaptionMeta,
                        remoteChunkIdsCsv = remoteRef.chunkIdsCsv ?: entry.remoteChunkIdsCsv,
                        lastError = null,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
                deleteDurableQueueCopyIfInsideQueue(applicationContext, durableFile)
            } catch (t: Throwable) {
                val floodSec = extractFloodWaitSeconds(t)
                if (floodSec != null) {
                    val err = "FLOOD_WAIT (${floodSec}s) · Reintento ${runAttemptCount + 1}/$MAX_ATTEMPTS"
                    driveDao.upsert(
                        entry.copy(
                            localPath = durableFile.absolutePath,
                            syncStatus = DriveSyncStatus.FLOOD_WAIT,
                            lastError = err,
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                    needsRetry = true
                } else {
                    val err = t.message?.takeIf { it.isNotBlank() } ?: "Error al subir a TeleDrive."
                    driveDao.upsert(
                        entry.copy(
                            localPath = durableFile.absolutePath,
                            syncStatus = DriveSyncStatus.FAILED,
                            lastError = err,
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                    if (runAttemptCount + 1 < MAX_ATTEMPTS) {
                        needsRetry = true
                    }
                }
            }
        }

        if (needsRetry && runAttemptCount + 1 < MAX_ATTEMPTS) {
            Result.retry()
        } else if (needsRetry) {
            Result.failure()
        } else {
            Result.success()
        }
    }

    companion object {
        const val KEY_ENTRY_ID = "drive_entry_id"
        const val MAX_ATTEMPTS = 8
        const val QUEUE_DIR_NAME = "teledrive_queue"
        const val DEFAULT_BACKUP_FOLDER = "Chats Locales"

        private val FLOOD_WAIT_REGEX = Regex("FLOOD_WAIT[_:\\s]+(\\d+)", RegexOption.IGNORE_CASE)

        fun parseFloodWaitSeconds(rawMessage: String?): Long? {
            if (rawMessage.isNullOrBlank()) return null
            val m = FLOOD_WAIT_REGEX.find(rawMessage) ?: return null
            return m.groupValues.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(1L)
        }

        fun extractFloodWaitSeconds(throwable: Throwable): Long? {
            if (throwable is FloodWaitException) return throwable.retryAfterSeconds.coerceAtLeast(1L)
            val fromMsg = parseFloodWaitSeconds(throwable.message)
            if (fromMsg != null) return fromMsg
            val cause = throwable.cause
            if (cause is FloodWaitException) return cause.retryAfterSeconds.coerceAtLeast(1L)
            return parseFloodWaitSeconds(cause?.message)
        }

        fun ensureDurableQueueCopy(context: Context, entryId: String, source: File): File {
            val queueDir = File(context.applicationContext.filesDir, QUEUE_DIR_NAME).apply { mkdirs() }
            val queueRoot = runCatching { queueDir.canonicalPath }.getOrDefault(queueDir.absolutePath)
            val srcCanon = runCatching { source.canonicalPath }.getOrDefault(source.absolutePath)
            if (srcCanon.startsWith(queueRoot + File.separator)) return source

            val ext = source.extension.takeIf { it.isNotBlank() }?.let { ".$it" }.orEmpty()
            val safeId = entryId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
            val dest = File(queueDir, "${safeId}$ext")
            return runCatching {
                source.copyTo(dest, overwrite = true)
                dest
            }.getOrDefault(source)
        }

        fun deleteDurableQueueCopyIfInsideQueue(context: Context, file: File) {
            val queueDir = File(context.applicationContext.filesDir, QUEUE_DIR_NAME)
            val queueRoot = runCatching { queueDir.canonicalPath }.getOrDefault(queueDir.absolutePath)
            val fileCanon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (fileCanon.startsWith(queueRoot + File.separator)) {
                runCatching { file.delete() }
            }
        }
    }
}

class UploadWorkerFactory(
    private val driveDao: DriveDao,
    private val uploader: TdLibChannelUploader,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        return when (workerClassName) {
            UploadWorker::class.java.name -> UploadWorker(
                appContext = appContext,
                params = workerParameters,
                driveDao = driveDao,
                uploader = uploader,
            )
            else -> null
        }
    }
}
