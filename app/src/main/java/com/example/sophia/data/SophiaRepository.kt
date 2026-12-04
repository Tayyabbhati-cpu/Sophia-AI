package com.example.sophia.data

import com.example.sophia.data.local.BrowserBookmarkDao
import com.example.sophia.data.local.BrowserBookmarkEntity
import com.example.sophia.data.local.BrowserDownloadDao
import com.example.sophia.data.local.BrowserDownloadEntity
import com.example.sophia.data.local.BrowserHistoryDao
import com.example.sophia.data.local.BrowserHistoryEntity
import com.example.sophia.data.local.ChatMessageDao
import com.example.sophia.data.local.ChatMessageEntity
import com.example.sophia.data.local.SettingsDataStore
import com.example.sophia.data.local.TaskDao
import com.example.sophia.data.local.TaskEntity
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.BrowserBookmark
import com.example.sophia.model.BrowserDownloadItem
import com.example.sophia.model.BrowserHistoryEntry
import com.example.sophia.model.BrowserThemeMode
import com.example.sophia.model.ChatMessage
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.SophiaSettings
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.TaskStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SophiaRepository(
    private val chatDao: ChatMessageDao,
    private val taskDao: TaskDao,
    private val settingsDataStore: SettingsDataStore,
    private val bookmarkDao: BrowserBookmarkDao? = null,
    private val historyDao: BrowserHistoryDao? = null,
    private val downloadDao: BrowserDownloadDao? = null
) {
    val messages: Flow<List<ChatMessage>> = chatDao.observeAllMessages().map { list ->
        list.map { it.toDomain() }
    }

    val tasks: Flow<List<SophiaTask>> = taskDao.observeAllTasks().map { list ->
        list.map { it.toDomain() }
    }

    val bookmarks: Flow<List<BrowserBookmark>>? = bookmarkDao?.observeBookmarks()?.map { list ->
        list.map { it.toDomain() }
    }

    val browserHistory: Flow<List<BrowserHistoryEntry>>? = historyDao?.observeHistory()?.map { list ->
        list.map { it.toDomain() }
    }

    val browserDownloads: Flow<List<BrowserDownloadItem>>? = downloadDao?.observeDownloads()?.map { list ->
        list.map { it.toDomain() }
    }

    val settings: Flow<SophiaSettings> = settingsDataStore.settingsFlow

    suspend fun saveMessage(message: ChatMessage): Long {
        return chatDao.insertMessage(ChatMessageEntity.fromDomain(message))
    }

    suspend fun clearMessages() {
        chatDao.clearAllMessages()
    }

    suspend fun createTask(task: SophiaTask): Long {
        return taskDao.insertTask(TaskEntity.fromDomain(task))
    }

    suspend fun updateTask(task: SophiaTask) {
        taskDao.updateTask(TaskEntity.fromDomain(task))
    }

    suspend fun getTask(taskId: Long): SophiaTask? {
        return taskDao.getTaskById(taskId)?.toDomain()
    }

    suspend fun deleteTask(taskId: Long) {
        taskDao.deleteTaskById(taskId)
    }

    suspend fun clearTasks() {
        taskDao.clearAllTasks()
    }

    /**
     * Task State Recovery: marks any active task interrupted by process termination as PAUSED safely.
     */
    suspend fun recoverInterruptedTasks(): Int {
        val interrupted = taskDao.getInterruptedActiveTasks()
        interrupted.forEach { entity ->
            val domain = entity.toDomain()
            val paused = domain.copy(
                status = TaskStatus.PAUSED,
                recoveredFromInterruption = true,
                verificationEvidence = "Paused safely after interruption — tap Resume or Retry"
            )
            taskDao.updateTask(TaskEntity.fromDomain(paused))
        }
        return interrupted.size
    }

    suspend fun addBookmark(title: String, url: String) {
        bookmarkDao?.insertBookmark(
            BrowserBookmarkEntity(
                title = title.ifBlank { url },
                url = url,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteBookmarkById(id: Long) {
        bookmarkDao?.deleteBookmarkById(id)
    }

    suspend fun deleteBookmarkByUrl(url: String) {
        bookmarkDao?.deleteBookmarkByUrl(url)
    }

    suspend fun addHistoryEntry(title: String, url: String) {
        if (!url.startsWith("http")) return
        historyDao?.insertHistory(
            BrowserHistoryEntity(
                title = title.ifBlank { url },
                url = url,
                visitedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearBrowserHistory() {
        historyDao?.clearHistory()
    }

    suspend fun recordDownload(fileName: String, url: String, mimeType: String, statusLabel: String) {
        downloadDao?.insertDownload(
            BrowserDownloadEntity(
                fileName = fileName,
                url = url,
                mimeType = mimeType,
                statusLabel = statusLabel,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearBrowserDownloads() {
        downloadDao?.clearDownloads()
    }

    suspend fun setLanguage(language: AppLanguage) = settingsDataStore.updateLanguage(language)
    suspend fun setTtsEnabled(enabled: Boolean) = settingsDataStore.updateTtsEnabled(enabled)
    suspend fun setTtsRate(rate: Float) = settingsDataStore.updateTtsRate(rate)
    suspend fun setTtsPitch(pitch: Float) = settingsDataStore.updateTtsPitch(pitch)
    suspend fun setConfirmExternal(confirm: Boolean) = settingsDataStore.updateConfirmExternal(confirm)
    suspend fun setSaveHistory(save: Boolean) = settingsDataStore.updateSaveHistory(save)
    suspend fun setAiBrainEnabled(enabled: Boolean) = settingsDataStore.updateAiBrainEnabled(enabled)
    suspend fun setFloatingPopupEnabled(enabled: Boolean) = settingsDataStore.updateFloatingPopupEnabled(enabled)
    suspend fun setSelectedModelId(modelId: String) = settingsDataStore.updateSelectedModelId(modelId)
    suspend fun setCloudBackendUrl(url: String) = settingsDataStore.updateCloudBackendUrl(url)
    suspend fun setOperatingMode(mode: OperatingMode) = settingsDataStore.updateOperatingMode(mode)
    suspend fun setBrowserThemeMode(mode: BrowserThemeMode) = settingsDataStore.updateBrowserThemeMode(mode)
    suspend fun setBrowserDesktopDefault(enabled: Boolean) = settingsDataStore.updateBrowserDesktopDefault(enabled)
    suspend fun setBrowserJavascriptEnabled(enabled: Boolean) = settingsDataStore.updateBrowserJavascriptEnabled(enabled)
    suspend fun setBrowserCookiesEnabled(enabled: Boolean) = settingsDataStore.updateBrowserCookiesEnabled(enabled)
    suspend fun setBrowserThirdPartyCookies(enabled: Boolean) = settingsDataStore.updateBrowserThirdPartyCookies(enabled)
    suspend fun setBrowserTextZoom(zoom: Int) = settingsDataStore.updateBrowserTextZoom(zoom)
    suspend fun setVoiceStandby(standby: Boolean) = settingsDataStore.updateVoiceStandby(standby)
}
