package com.example.sophia.ai

import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.AvatarAnimationState
import com.example.sophia.model.ChatMessage
import com.example.sophia.model.InspectedPageContext
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.PermissionLevel

enum class AiIntentType {
    CHAT,
    ANDROID_ACTION,
    MULTI_STEP_PLAN,
    BROWSER_SEARCH_WORKFLOW,
    BROWSER_AUTOMATION,
    FILE_TASK_PHASE4,
    GOODBYE
}

data class AiBrainResponse(
    val replyText: String,
    val detectedLanguage: AppLanguage,
    val intentType: AiIntentType,
    val androidAction: ActionType?,
    val actionPayload: String,
    val requiresApproval: Boolean,
    val approvalReason: String,
    val planSteps: List<String>,
    val avatarMood: AvatarAnimationState,
    val operatingMode: OperatingMode = OperatingMode.AUTO,
    val permissionLevel: PermissionLevel = PermissionLevel.LEVEL_1_NORMAL
)

sealed interface AiBrainResult {
    data class Success(val response: AiBrainResponse, val modelId: String) : AiBrainResult
    data class Offline(val reason: String) : AiBrainResult
    data class Error(val message: String, val cause: Throwable? = null) : AiBrainResult
}

/**
 * Common AI Brain abstraction powering both Phone Operator and Built-in Browser Operator.
 */
interface SophiaAiProvider {
    val providerName: String

    fun isNetworkAvailable(): Boolean

    suspend fun testConnection(modelId: String): Pair<Boolean, String>

    suspend fun processCommand(
        userMessage: String,
        recentHistory: List<ChatMessage>,
        preferredLanguage: AppLanguage,
        modelId: String,
        operatingMode: OperatingMode = OperatingMode.AUTO,
        browserContext: InspectedPageContext? = null,
        gmailConnected: Boolean = false
    ): AiBrainResult

    suspend fun summarizeBrowserContent(
        topic: String,
        extractedSourceBlocks: List<String>,
        compareMode: Boolean,
        preferredLanguage: AppLanguage,
        modelId: String
    ): Result<String>
}
