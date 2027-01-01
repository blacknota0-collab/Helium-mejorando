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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    indices = [
        Index(value = ["chatId", "category"]),
        Index(value = ["sha256"]),
        Index(value = ["dateMs"]),
    ],
)
data class TeleDriveCachedFileEntity(
    @PrimaryKey val id: String,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int = 0,
    val fileName: String,
    val category: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateMs: Long = 0L,
    val folderPath: String = "",
    val caption: String = "",
    val localPath: String = "",
    val isDownloaded: Boolean = false,
    val thumbnailLocalPath: String = "",
    val sha256: String = "",
    val cachedAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "teledrive_virtual_folders",
    indices = [
        Index(value = ["chatId", "parentId"]),
        Index(value = ["chatId", "fullPath"], unique = true),
    ],
)
data class TeleDriveVirtualFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val chatId: Long,
    val parentId: Long = 0L,
    val name: String,
    val fullPath: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "teledrive_upload_jobs",
    indices = [Index(value = ["status", "createdAtMs"]), Index(value = ["sha256"])],
)
data class TeleDriveUploadJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val targetChatId: Long = 0L,
    val targetFolderPath: String = "",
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

    @Query("SELECT * FROM teledrive_virtual_folders WHERE chatId = :chatId ORDER BY fullPath ASC")
    fun observeVirtualFolders(chatId: Long): Flow<List<TeleDriveVirtualFolderEntity>>

    @Query("SELECT * FROM teledrive_virtual_folders WHERE chatId = :chatId AND fullPath = :fullPath LIMIT 1")
    suspend fun findVirtualFolder(chatId: Long, fullPath: String): TeleDriveVirtualFolderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVirtualFolder(folder: TeleDriveVirtualFolderEntity): Long

    @Query("DELETE FROM teledrive_virtual_folders WHERE chatId = :chatId AND (fullPath = :path OR fullPath LIKE :path || '/%')")
    suspend fun deleteVirtualFolderSubtree(chatId: Long, path: String)

    @Query("SELECT * FROM teledrive_cached_files WHERE chatId = :chatId AND category = :category ORDER BY messageId DESC")
    fun observeCachedFiles(chatId: Long, category: String): Flow<List<TeleDriveCachedFileEntity>>

    @Query("SELECT * FROM teledrive_cached_files ORDER BY dateMs DESC, cachedAtMs DESC LIMIT :limit")
    fun observeAllRecentCachedFiles(limit: Int = 150): Flow<List<TeleDriveCachedFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedFiles(files: List<TeleDriveCachedFileEntity>)

    @Query("UPDATE teledrive_cached_files SET localPath = :localPath, isDownloaded = 1, cachedAtMs = :nowMs WHERE id = :id")
    suspend fun markCachedFileDownloaded(
        id: String,
        localPath: String,
        nowMs: Long = System.currentTimeMillis(),
    )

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

    @Query("UPDATE teledrive_upload_jobs SET status = 'PENDING', progressPercent = 0, errorMessage = '', updatedAtMs = :nowMs WHERE status IN ('FAILED', 'PAUSED_FLOOD_WAIT', 'PAUSED_TIMEOUT')")
    suspend fun retryAllFailedJobs(nowMs: Long = System.currentTimeMillis()): Int
}

@Database(
    entities = [
        TeleDriveFolderEntity::class,
        TeleDriveVirtualFolderEntity::class,
        TeleDriveCachedFileEntity::class,
        TeleDriveUploadJobEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class TeleDriveDatabase : RoomDatabase() {
    abstract fun teleDriveDao(): TeleDriveDao

    companion object {
        const val DB_NAME = "chatlocal_teledrive.db"
        const val DEFAULT_CACHE_TTL_MS = 10 * 60_000L

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `teledrive_virtual_folders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `chatId` INTEGER NOT NULL,
                        `parentId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `fullPath` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_teledrive_virtual_folders_chatId_parentId` ON `teledrive_virtual_folders` (`chatId`, `parentId`)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_teledrive_virtual_folders_chatId_fullPath` ON `teledrive_virtual_folders` (`chatId`, `fullPath`)",
                )
                db.execSQL(
                    "ALTER TABLE `teledrive_upload_jobs` ADD COLUMN `targetFolderPath` TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `fileId` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `dateMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `folderPath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `caption` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `localPath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `isDownloaded` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `teledrive_cached_files` ADD COLUMN `thumbnailLocalPath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_teledrive_cached_files_dateMs` ON `teledrive_cached_files` (`dateMs`)")
            }
        }

        @Volatile
        private var instance: TeleDriveDatabase? = null

        fun getInstance(context: Context): TeleDriveDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleDriveDatabase::class.java,
                    DB_NAME,
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
        }
    }
}
