package com.example.data.teledrive.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

enum class DriveSyncStatus {
    SYNCED,
    PENDING_UPLOAD,
    UPLOADING,
    FAILED,
    FLOOD_WAIT,
    LOCAL_ONLY,
}

class DriveConverters {
    @TypeConverter
    fun fromSyncStatus(status: DriveSyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(value: String): DriveSyncStatus =
        runCatching { DriveSyncStatus.valueOf(value) }.getOrDefault(DriveSyncStatus.LOCAL_ONLY)
}

@Entity(
    tableName = "drive_entries",
    indices = [
        Index(value = ["parentFolderId", "isTrashed", "name"]),
        Index(value = ["syncStatus"]),
        Index(value = ["isStarred"]),
        Index(value = ["updatedAtMs"]),
    ],
)
data class DriveEntity(
    @PrimaryKey val id: String,
    val parentFolderId: String? = null,
    val name: String,
    val mimeType: String = "application/octet-stream",
    val isFolder: Boolean = false,
    val sizeBytes: Long = 0L,
    val localPath: String? = null,
    val sha256: String? = null,
    val remoteCaptionMeta: String? = null,
    val remoteChunkIdsCsv: String? = null,
    val syncStatus: DriveSyncStatus = DriveSyncStatus.LOCAL_ONLY,
    val lastError: String? = null,
    val isTrashed: Boolean = false,
    val isStarred: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)
