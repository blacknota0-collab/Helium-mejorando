package com.example.data.teledrive

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "teledrive_folders")
data class TeleDriveFolderEntity(
    @PrimaryKey val chatId: Long,
    val title: String,
    val isPrivate: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
)

@Entity(
    tableName = "teledrive_cached_files",
    indices = [Index(value = ["chatId", "category"]), Index(value = ["sha256"])],
)
data class TeleDriveCachedFileEntity(
    @PrimaryKey val id: String,
    val chatId: Long,
    val messageId: Long,
    val fileName: String,
    val category: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String = "",
    val cachedAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "teledrive_upload_jobs",
    indices = [Index(value = ["status", "createdAtMs"]), Index(value = ["sha256"])],
)
data class TeleDriveUploadJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val targetChatId: Long = 0L,
    val displayName: String,
    val localStagingPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val isDangerousExtension: Boolean = false,
    val status: String = TeleDriveUploadStatus.PENDING.name,
    val progressPercent: Int = 0,
    val errorMessage: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface TeleDriveDao {
    @Query("SELECT * FROM teledrive_folders ORDER BY title ASC")
    fun observeFolders(): Flow<List<TeleDriveFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolders(folders: List<TeleDriveFolderEntity>)

    @Query("DELETE FROM teledrive_folders WHERE chatId = :chatId")
    suspend fun deleteFolderById(chatId: Long)

    @Query("SELECT * FROM teledrive_cached_files WHERE chatId = :chatId AND category = :category ORDER BY messageId DESC")
    fun observeCachedFiles(chatId: Long, category: String): Flow<List<TeleDriveCachedFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedFiles(files: List<TeleDriveCachedFileEntity>)

    @Query("DELETE FROM teledrive_cached_files WHERE cachedAtMs < :cutoffMs")
    suspend fun evictExpiredCache(cutoffMs: Long)

    @Query("SELECT * FROM teledrive_upload_jobs ORDER BY createdAtMs DESC LIMIT 100")
    fun observeUploadJobs(): Flow<List<TeleDriveUploadJobEntity>>

    @Query("SELECT * FROM teledrive_upload_jobs WHERE status IN ('PENDING', 'UPLOADING') ORDER BY createdAtMs ASC LIMIT 1")
    suspend fun getNextPendingJob(): TeleDriveUploadJobEntity?

    @Query("SELECT * FROM teledrive_upload_jobs WHERE status = 'UPLOADING'")
    suspend fun getActiveUploadingJobs(): List<TeleDriveUploadJobEntity>

    @Query("SELECT * FROM teledrive_upload_jobs WHERE sha256 = :sha256 AND status IN ('PENDING', 'UPLOADING', 'COMPLETED') LIMIT 1")
    suspend fun findExistingBySha256(sha256: String): TeleDriveUploadJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUploadJob(job: TeleDriveUploadJobEntity): Long

    @Query("UPDATE teledrive_upload_jobs SET status = :status, progressPercent = :progress, errorMessage = :error, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun updateJobStatus(
        id: Long,
        status: String,
        progress: Int,
        error: String = "",
        nowMs: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE teledrive_upload_jobs SET status = 'PAUSED_TIMEOUT', errorMessage = 'Pausado por límite de 6h de Android 15.', updatedAtMs = :nowMs WHERE status = 'UPLOADING'")
    suspend fun pauseActiveForTimeout(nowMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM teledrive_upload_jobs WHERE id = :id")
    suspend fun deleteUploadJob(id: Long)

    @Query("DELETE FROM teledrive_upload_jobs WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearFinishedJobs()
}

@Database(
    entities = [
        TeleDriveFolderEntity::class,
        TeleDriveCachedFileEntity::class,
        TeleDriveUploadJobEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class TeleDriveDatabase : RoomDatabase() {
    abstract fun teleDriveDao(): TeleDriveDao

    companion object {
        const val DB_NAME = "chatlocal_teledrive.db"
        const val DEFAULT_CACHE_TTL_MS = 10 * 60_000L

        @Volatile
        private var instance: TeleDriveDatabase? = null

        fun getInstance(context: Context): TeleDriveDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleDriveDatabase::class.java,
                    DB_NAME,
                ).build().also { instance = it }
            }
        }
    }
}
