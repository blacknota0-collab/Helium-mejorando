package com.example.data.teledrive.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DriveEntity::class,
        ChatMessageEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
@TypeConverters(DriveConverters::class)
abstract class DriveDatabase : RoomDatabase() {

    abstract fun driveDao(): DriveDao
    abstract fun chatMessageDao(): ChatMessageDao

    companion object {
        const val DB_NAME = "teledrive_ecosystem.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_messages` (
                        `id` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `attachmentFileName` TEXT,
                        `attachmentContent` TEXT,
                        `attachmentTruncated` INTEGER NOT NULL,
                        `attachmentSourcePath` TEXT,
                        `timestampMs` INTEGER NOT NULL,
                        `isStreaming` INTEGER NOT NULL,
                        `isError` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_messages_sessionId_timestampMs` ON `chat_messages` (`sessionId`, `timestampMs`)",
                )
            }
        }

        @Volatile
        private var INSTANCE: DriveDatabase? = null

        fun getInstance(context: Context): DriveDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DriveDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
