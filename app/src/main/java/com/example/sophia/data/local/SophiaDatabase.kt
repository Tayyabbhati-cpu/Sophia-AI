package com.example.sophia.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatMessageEntity::class,
        TaskEntity::class,
        BrowserBookmarkEntity::class,
        BrowserHistoryEntity::class,
        BrowserDownloadEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class SophiaDatabase : RoomDatabase() {
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun taskDao(): TaskDao
    abstract fun bookmarkDao(): BrowserBookmarkDao
    abstract fun historyDao(): BrowserHistoryDao
    abstract fun downloadDao(): BrowserDownloadDao

    companion object {
        @Volatile
        private var INSTANCE: SophiaDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN completionTimeMs INTEGER")
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN progressPercent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN category TEXT NOT NULL DEFAULT 'ANDROID_ACTION'")
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN targetUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN sourceUrlsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN finalResultSummary TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN operatingMode TEXT NOT NULL DEFAULT 'AUTO'")
                db.execSQL("ALTER TABLE sophia_tasks ADD COLUMN recoveredFromInterruption INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS browser_bookmarks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        url TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS browser_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        url TEXT NOT NULL,
                        visitedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS browser_downloads (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        fileName TEXT NOT NULL,
                        url TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        statusLabel TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): SophiaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SophiaDatabase::class.java,
                    "sophia_ai_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
