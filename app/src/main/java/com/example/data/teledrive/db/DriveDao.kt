package com.example.data.teledrive.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DriveDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DriveEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<DriveEntity>)

    @Query("SELECT * FROM drive_entries WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): DriveEntity?

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE ((:parentFolderId IS NULL AND parentFolderId IS NULL) OR parentFolderId = :parentFolderId)
          AND name = :name
          AND isTrashed = 0
        LIMIT 1
        """,
    )
    suspend fun findByNameAndParent(parentFolderId: String?, name: String): DriveEntity?

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE isFolder = 1
          AND ((:parentFolderId IS NULL AND parentFolderId IS NULL) OR parentFolderId = :parentFolderId)
          AND name = :name
          AND isTrashed = 0
        LIMIT 1
        """,
    )
    suspend fun findFolderByNameAndParent(parentFolderId: String?, name: String): DriveEntity?

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE ((:parentFolderId IS NULL AND parentFolderId IS NULL) OR parentFolderId = :parentFolderId)
          AND isTrashed = 0
        ORDER BY isFolder DESC, name COLLATE NOCASE ASC
        """,
    )
    fun observeChildren(parentFolderId: String?): Flow<List<DriveEntity>>

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE isStarred = 1 AND isTrashed = 0
        ORDER BY updatedAtMs DESC
        """,
    )
    fun observeStarred(): Flow<List<DriveEntity>>

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE isTrashed = 1
        ORDER BY updatedAtMs DESC
        """,
    )
    fun observeTrashed(): Flow<List<DriveEntity>>

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE isTrashed = 0 AND name LIKE '%' || :query || '%'
        ORDER BY isFolder DESC, updatedAtMs DESC
        LIMIT 100
        """,
    )
    fun searchByName(query: String): Flow<List<DriveEntity>>

    @Query(
        """
        SELECT * FROM drive_entries
        WHERE isFolder = 0
          AND isTrashed = 0
          AND syncStatus IN ('PENDING_UPLOAD', 'FAILED', 'FLOOD_WAIT')
        ORDER BY updatedAtMs ASC
        """,
    )
    suspend fun getPendingUploads(): List<DriveEntity>

    @Query("UPDATE drive_entries SET isTrashed = :trashed, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setTrashed(id: String, trashed: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM drive_entries WHERE id = :id")
    suspend fun deleteById(id: String)
}
