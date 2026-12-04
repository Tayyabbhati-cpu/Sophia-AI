package com.example.sophia.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.sophia.model.ActionType
import com.example.sophia.model.BrowserBookmark
import com.example.sophia.model.BrowserDownloadItem
import com.example.sophia.model.BrowserHistoryEntry
import com.example.sophia.model.ChatMessage
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.PermissionLevel
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.StepStatus
import com.example.sophia.model.TaskStatus
import com.example.sophia.model.TaskStep
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val isUser: Boolean,
    val text: String,
    val timestamp: Long,
    val languageCode: String,
    val linkedTaskId: Long?,
    val isVoiceInput: Boolean
) {
    fun toDomain(): ChatMessage = ChatMessage(
        id = id,
        isUser = isUser,
        text = text,
        timestamp = timestamp,
        languageCode = languageCode,
        linkedTaskId = linkedTaskId,
        isVoiceInput = isVoiceInput
    )

    companion object {
        fun fromDomain(message: ChatMessage): ChatMessageEntity = ChatMessageEntity(
            id = message.id,
            isUser = message.isUser,
            text = message.text,
            timestamp = message.timestamp,
            languageCode = message.languageCode,
            linkedTaskId = message.linkedTaskId,
            isVoiceInput = message.isVoiceInput
        )
    }
}

@Entity(tableName = "sophia_tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userGoal: String,
    val createdAt: Long,
    val completionTimeMs: Long? = null,
    val stepsJson: String,
    val currentStepIndex: Int,
    val progressPercent: Int = 0,
    val category: String = "ANDROID_ACTION",
    val targetUrl: String = "",
    val sourceUrlsJson: String = "[]",
    val finalResultSummary: String = "",
    val approvalRequired: Boolean,
    val approvalReason: String,
    val status: String,
    val verificationEvidence: String,
    val errorSummary: String,
    val actionType: String,
    val actionPayload: String,
    val operatingMode: String = "AUTO",
    val recoveredFromInterruption: Boolean = false
) {
    fun toDomain(): SophiaTask = SophiaTask(
        id = id,
        userGoal = userGoal,
        createdAt = createdAt,
        completionTimeMs = completionTimeMs,
        steps = decodeSteps(stepsJson),
        currentStepIndex = currentStepIndex,
        progressPercent = progressPercent.coerceIn(0, 100),
        category = category.ifBlank { "ANDROID_ACTION" },
        targetUrl = targetUrl,
        sourceUrls = decodeStringList(sourceUrlsJson),
        finalResultSummary = finalResultSummary,
        approvalRequired = approvalRequired,
        approvalReason = approvalReason,
        status = runCatching { TaskStatus.valueOf(status) }.getOrDefault(TaskStatus.CREATED),
        verificationEvidence = verificationEvidence,
        errorSummary = errorSummary,
        actionType = runCatching { ActionType.valueOf(actionType) }.getOrDefault(ActionType.SHOW_HELP),
        actionPayload = actionPayload,
        operatingMode = OperatingMode.fromCode(operatingMode),
        permissionLevel = if (approvalRequired) PermissionLevel.LEVEL_2_CONFIRMATION else PermissionLevel.LEVEL_1_NORMAL,
        recoveredFromInterruption = recoveredFromInterruption
    )

    companion object {
        fun fromDomain(task: SophiaTask): TaskEntity = TaskEntity(
            id = task.id,
            userGoal = task.userGoal,
            createdAt = task.createdAt,
            completionTimeMs = task.completionTimeMs,
            stepsJson = encodeSteps(task.steps),
            currentStepIndex = task.currentStepIndex,
            progressPercent = task.progressPercent.coerceIn(0, 100),
            category = task.category.ifBlank { "ANDROID_ACTION" },
            targetUrl = task.targetUrl,
            sourceUrlsJson = JSONArray(task.sourceUrls).toString(),
            finalResultSummary = task.finalResultSummary,
            approvalRequired = task.approvalRequired,
            approvalReason = task.approvalReason,
            status = task.status.name,
            verificationEvidence = task.verificationEvidence,
            errorSummary = task.errorSummary,
            actionType = task.actionType.name,
            actionPayload = task.actionPayload,
            operatingMode = task.operatingMode.code,
            recoveredFromInterruption = task.recoveredFromInterruption
        )

        fun encodeSteps(steps: List<TaskStep>): String {
            val array = JSONArray()
            steps.forEach { step ->
                val obj = JSONObject()
                obj.put("i", step.stepIndex)
                obj.put("t", step.title)
                obj.put("tool", step.toolName)
                obj.put("s", step.status.name)
                obj.put("d", step.detail)
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeSteps(json: String): List<TaskStep> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(json)
                buildList {
                    for (idx in 0 until array.length()) {
                        val obj = array.getJSONObject(idx)
                        add(
                            TaskStep(
                                stepIndex = obj.optInt("i", idx),
                                title = obj.optString("t", ""),
                                toolName = obj.optString("tool", ""),
                                status = runCatching {
                                    StepStatus.valueOf(obj.optString("s", StepStatus.PENDING.name))
                                }.getOrDefault(StepStatus.PENDING),
                                detail = obj.optString("d", "")
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun decodeStringList(json: String): List<String> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

@Entity(tableName = "browser_bookmarks")
data class BrowserBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val createdAt: Long
) {
    fun toDomain(): BrowserBookmark = BrowserBookmark(id = id, title = title, url = url, createdAt = createdAt)

    companion object {
        fun fromDomain(item: BrowserBookmark) = BrowserBookmarkEntity(
            id = item.id,
            title = item.title,
            url = item.url,
            createdAt = item.createdAt
        )
    }
}

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val visitedAt: Long
) {
    fun toDomain(): BrowserHistoryEntry = BrowserHistoryEntry(id = id, title = title, url = url, visitedAt = visitedAt)

    companion object {
        fun fromDomain(item: BrowserHistoryEntry) = BrowserHistoryEntity(
            id = item.id,
            title = item.title,
            url = item.url,
            visitedAt = item.visitedAt
        )
    }
}

@Entity(tableName = "browser_downloads")
data class BrowserDownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val statusLabel: String,
    val createdAt: Long
) {
    fun toDomain(): BrowserDownloadItem = BrowserDownloadItem(
        id = id,
        fileName = fileName,
        url = url,
        mimeType = mimeType,
        statusLabel = statusLabel,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(item: BrowserDownloadItem) = BrowserDownloadEntity(
            id = item.id,
            fileName = item.fileName,
            url = item.url,
            mimeType = item.mimeType,
            statusLabel = item.statusLabel,
            createdAt = item.createdAt
        )
    }
}
