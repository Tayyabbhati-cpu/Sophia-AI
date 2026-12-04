package com.example.sophia.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM sophia_tasks ORDER BY createdAt DESC, id DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM sophia_tasks WHERE status IN ('RUNNING', 'PLANNING', 'VERIFYING', 'CREATED')")
    suspend fun getInterruptedActiveTasks(): List<TaskEntity>

    @Query("SELECT * FROM sophia_tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: Long): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM sophia_tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: Long)

    @Query("DELETE FROM sophia_tasks")
    suspend fun clearAllTasks()
}

@Dao
interface BrowserBookmarkDao {
    @Query("SELECT * FROM browser_bookmarks ORDER BY createdAt DESC, id DESC")
    fun observeBookmarks(): Flow<List<BrowserBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BrowserBookmarkEntity): Long

    @Query("DELETE FROM browser_bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)

    @Query("DELETE FROM browser_bookmarks WHERE url = :url")
    suspend fun deleteBookmarkByUrl(url: String)
}

@Dao
interface BrowserHistoryDao {
    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC, id DESC LIMIT 150")
    fun observeHistory(): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: BrowserHistoryEntity): Long

    @Query("DELETE FROM browser_history")
    suspend fun clearHistory()
}

@Dao
interface BrowserDownloadDao {
    @Query("SELECT * FROM browser_downloads ORDER BY createdAt DESC, id DESC LIMIT 100")
    fun observeDownloads(): Flow<List<BrowserDownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(item: BrowserDownloadEntity): Long

    @Query("DELETE FROM browser_downloads")
    suspend fun clearDownloads()
}
