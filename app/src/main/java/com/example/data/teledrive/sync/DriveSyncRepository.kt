package com.example.data.teledrive.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.teledrive.db.DriveDao
import com.example.data.teledrive.db.DriveEntity
import com.example.data.teledrive.db.DriveSyncStatus
import com.example.ui.screens.chat.ExportedChatTxt
import com.example.ui.screens.chat.TeleDriveTxtUploader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

data class RemoteUploadRef(
    val messageId: Long = 0L,
    val captionMeta: String? = null,
    val chunkIdsCsv: String? = null,
)

interface TdLibChannelUploader {
    suspend fun uploadFile(
        localFile: File,
        fileName: String,
        mimeType: String,
        targetFolderName: String,
        captionMeta: String?,
    ): RemoteUploadRef
}

class DriveSyncRepository(
    private val context: Context,
    private val driveDao: DriveDao,
    private val uploader: TdLibChannelUploader,
) : TeleDriveTxtUploader {

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun uploadChatTxt(
        exported: ExportedChatTxt,
        folderName: String,
        onResult: (Result<String>) -> Unit,
    ) {
        repoScope.launch {
            val res = uploadChatTxtSuspend(exported, folderName)
            withContext(Dispatchers.Main) {
                onResult(res)
            }
        }
    }

    override suspend fun uploadChatTxtSuspend(
        exported: ExportedChatTxt,
        folderName: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = getOrCreateRootFolder(folderName)
            val entryId = UUID.randomUUID().toString()
            val durableCopy = UploadWorker.ensureDurableQueueCopy(context, entryId, exported.file)
            val sha256 = computeSha256(durableCopy)
            val now = System.currentTimeMillis()
            val optimistic = DriveEntity(
                id = entryId,
                parentFolderId = folder.id,
                name = exported.fileName,
                mimeType = "text/plain",
                isFolder = false,
                sizeBytes = durableCopy.length(),
                localPath = durableCopy.absolutePath,
                sha256 = sha256,
                remoteCaptionMeta = "chat_local_backup|sha256:${sha256.take(16)}",
                syncStatus = DriveSyncStatus.PENDING_UPLOAD,
                createdAtMs = now,
                updatedAtMs = now,
            )
            driveDao.upsert(optimistic)

            try {
                val remoteRef = uploader.uploadFile(
                    localFile = durableCopy,
                    fileName = exported.fileName,
                    mimeType = "text/plain",
                    targetFolderName = folder.name,
                    captionMeta = optimistic.remoteCaptionMeta,
                )
                driveDao.upsert(
                    optimistic.copy(
                        syncStatus = DriveSyncStatus.SYNCED,
                        remoteCaptionMeta = remoteRef.captionMeta ?: optimistic.remoteCaptionMeta,
                        remoteChunkIdsCsv = remoteRef.chunkIdsCsv,
                        lastError = null,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
                UploadWorker.deleteDurableQueueCopyIfInsideQueue(context, durableCopy)
                "Respaldado en TeleDrive › ${folder.name}: ${exported.fileName}"
            } catch (t: Throwable) {
                val floodSec = UploadWorker.extractFloodWaitSeconds(t)
                val status = if (floodSec != null) DriveSyncStatus.FLOOD_WAIT else DriveSyncStatus.PENDING_UPLOAD
                val errNote = if (floodSec != null) {
                    "FLOOD_WAIT (${floodSec}s). Programado reintento automático."
                } else {
                    t.message?.takeIf { it.isNotBlank() } ?: "En cola para subir cuando haya conexión."
                }
                driveDao.upsert(
                    optimistic.copy(
                        syncStatus = status,
                        lastError = errNote,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
                enqueueRetryWorker(entryId)
                "Guardado en cola de TeleDrive (${folder.name}). $errNote"
            }
        }
    }

    suspend fun getOrCreateRootFolder(folderName: String): DriveEntity {
        val clean = folderName.trim().ifBlank { UploadWorker.DEFAULT_BACKUP_FOLDER }
        val existing = driveDao.findFolderByNameAndParent(parentFolderId = null, name = clean)
        if (existing != null) return existing
        val now = System.currentTimeMillis()
        val created = DriveEntity(
            id = "folder_${clean.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
            parentFolderId = null,
            name = clean,
            mimeType = "resource/folder",
            isFolder = true,
            syncStatus = DriveSyncStatus.LOCAL_ONLY,
            createdAtMs = now,
            updatedAtMs = now,
        )
        driveDao.upsert(created)
        return created
    }

    fun enqueueRetryWorker(entryId: String? = null) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (com.example.data.teledrive.TeleDriveDrivePrefs.isWifiOnly(context)) NetworkType.UNMETERED else NetworkType.CONNECTED,
            )
            .build()
        val input = if (!entryId.isNullOrBlank()) {
            Data.Builder().putString(UploadWorker.KEY_ENTRY_ID, entryId).build()
        } else {
            Data.EMPTY
        }
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(constraints)
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        val uniqueName = if (!entryId.isNullOrBlank()) "td_upload_$entryId" else "td_upload_pending_batch"
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request)
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
