package com.example.sophia.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.AvatarAnimationState
import com.example.sophia.model.ChatMessage
import com.example.sophia.model.InspectedPageContext
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.PermissionLevel
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAiBrain"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

/**
 * Common Gemini AI Brain powered by Firebase AI Logic (`Firebase.ai`) and App Check.
 * Governs Dual Operating Modes (Phone Operator & Built-in WebView Browser Operator),
 * enforces the 3-level Permission system, and speaks in Sophia's warm conversational voice.
 */
class GeminiAiBrainProvider(
    private val context: Context
) : SophiaAiProvider {

    override val providerName: String = "Gemini AI (Firebase AI Logic)"

    private val responseSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "reply" to Schema.string(
                    description = "Sophia's warm, natural, friendly companion reply in Hindi/Hinglish/English"
                ),
                "detectedLanguage" to Schema.enumeration(
                    values = listOf("hi", "en", "hi-en"),
                    description = "Language used for the reply: hi (Hindi), en (English), or hi-en (Hinglish)"
                ),
                "operatingMode" to Schema.enumeration(
                    values = listOf("AUTO", "PHONE", "BROWSER"),
                    description = "Resolved operating environment: PHONE (Android OS/apps), BROWSER (Built-in WebView), or AUTO"
                ),
                "permissionLevel" to Schema.enumeration(
                    values = listOf("LEVEL_1_NORMAL", "LEVEL_2_CONFIRMATION", "LEVEL_3_USER_PARTICIPATION"),
                    description = "Security level classification for the action"
                ),
                "intentType" to Schema.enumeration(
                    values = listOf(
                        "CHAT",
                        "ANDROID_ACTION",
                        "MULTI_STEP_PLAN",
                        "BROWSER_SEARCH_WORKFLOW",
                        "BROWSER_AUTOMATION",
                        "FILE_TASK_PHASE4",
                        "GOODBYE"
                    ),
                    description = "Classified intent category"
                ),
                "androidAction" to Schema.enumeration(
                    values = listOf(
                        "NONE",
                        "OPEN_APP",
                        "SEARCH_YOUTUBE",
                        "SEARCH_MAPS",
                        "OPEN_PLAY_STORE",
                        "OPEN_GALLERY",
                        "PICK_LOCAL_PHOTO",
                        "READ_NOTIFICATIONS",
                        "ACCESSIBILITY_ACTION",
                        "LOCK_SCREEN",
                        "OPEN_WIFI_SETTINGS",
                        "OPEN_BLUETOOTH_SETTINGS",
                        "OPEN_DISPLAY_SETTINGS",
                        "OPEN_SOUND_SETTINGS",
                        "OPEN_BATTERY_SETTINGS",
                        "OPEN_SETTINGS",
                        "OPEN_APP_SETTINGS",
                        "OPEN_CAMERA",
                        "OPEN_DIALER",
                        "OPEN_ALARMS",
                        "SET_TIMER",
                        "OPEN_CALENDAR",
                        "OPEN_BROWSER_URL",
                        "WEB_SEARCH",
                        "SHARE_TEXT",
                        "READ_TIME_DATE",
                        "READ_DEVICE_STATUS",
                        "BROWSER_OPEN_WEBSITE",
                        "BROWSER_CONTROL",
                        "BROWSER_RESEARCH",
                        "BROWSER_READ_PAGE",
                        "BROWSER_SUMMARIZE_PAGE",
                        "BROWSER_COMPARE_PAGES",
                        "BROWSER_YOUTUBE_AUTOMATION",
                        "BROWSER_FORM_FILL_PREVIEW",
                        "BROWSER_SWITCH_TAB",
                        "BROWSER_BOOKMARK_PAGE",
                        "BROWSER_TOGGLE_PRIVATE",
                        "BROWSER_TOGGLE_DESKTOP",
                        "BROWSER_CLICK_ELEMENT",
                        "BROWSER_FILL_FORM_WEBVIEW",
                        "GMAIL_SEARCH_OTP",
                        "GMAIL_CONNECT",
                        "VOICE_STANDBY",
                        "VOICE_WAKE",
                        "STOP_ACTIVE_TASK"
                    ),
                    description = "Allowlisted Phone Operator, Built-in Browser Operator, Gmail, or Voice control action"
                ),
                "actionPayload" to Schema.string(
                    description = "Optional payload: timer seconds, digits, https URL, search query, app name, share text, click element label/index, key=value form fields, or browser control"
                ),
                "requiresApproval" to Schema.boolean(
                    description = "True for Level 2 confirmation or Level 3 direct user takeover"
                ),
                "approvalReason" to Schema.string(
                    description = "Clear human-friendly reason shown in Approval Card when requiresApproval is true"
                ),
                "planSteps" to Schema.array(
                    items = Schema.string(),
                    description = "2 to 5 concise ordered steps for the task timeline"
                ),
                "avatarMood" to Schema.enumeration(
                    values = listOf(
                        "IDLE",
                        "GREETING",
                        "SPEAKING",
                        "THINKING",
                        "WORKING",
                        "SEARCHING",
                        "SUCCESS",
                        "ERROR",
                        "GOODBYE"
                    ),
                    description = "Sophia's matching 3D avatar expression"
                )
            ),
            optionalProperties = listOf("operatingMode", "permissionLevel", "actionPayload", "approvalReason", "planSteps")
        )
    }

    private fun thinkingLevelFor(modelName: String): ThinkingLevel =
        if (modelName == FALLBACK_MODEL_ID) ThinkingLevel.MINIMAL else ThinkingLevel.LOW

    private fun createStructuredModel(
        modelId: String,
        preferredLanguage: AppLanguage,
        operatingMode: OperatingMode,
        browserContext: InspectedPageContext?,
        gmailConnected: Boolean
    ): GenerativeModel {
        val safeModelId = modelId.trim().ifBlank { DEFAULT_MODEL_ID }
        val config = generationConfig {
            temperature = 0.72f
            responseMimeType = "application/json"
            responseSchema = this@GeminiAiBrainProvider.responseSchema
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = thinkingLevelFor(safeModelId)
            }
        }

        return Firebase.ai.generativeModel(
            modelName = safeModelId,
            generationConfig = config,
            systemInstruction = content {
                text(
                    SophiaPersonality.buildSystemPrompt(
                        preferredLanguage = preferredLanguage,
                        operatingMode = operatingMode,
                        browserContext = browserContext,
                        gmailConnected = gmailConnected
                    )
                )
            }
        )
    }

    private fun createDiagnosticModel(modelId: String): GenerativeModel {
        val safeModelId = modelId.trim().ifBlank { DEFAULT_MODEL_ID }
        return Firebase.ai.generativeModel(
            modelName = safeModelId,
            generationConfig = generationConfig {
                maxOutputTokens = 256
                thinkingConfig = thinkingConfig {
                    thinkingLevel = thinkingLevelFor(safeModelId)
                }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFailover(
        primaryModelId: String,
        createModel: (String) -> GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        val primaryId = primaryModelId.trim().ifBlank { DEFAULT_MODEL_ID }
        if (primaryId == FALLBACK_MODEL_ID) {
            return withTimeout(FALLBACK_TIMEOUT_MS) {
                block(createModel(FALLBACK_MODEL_ID), FALLBACK_MODEL_ID)
            }
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                block(createModel(primaryId), primaryId)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryId timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL_ID", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $primaryId hit transient error; failing over to $FALLBACK_MODEL_ID", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) {
            block(createModel(FALLBACK_MODEL_ID), FALLBACK_MODEL_ID)
        }
    }

    override fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val activeNetwork = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    override suspend fun testConnection(modelId: String): Pair<Boolean, String> {
        if (!isNetworkAvailable()) {
            return false to "Network unavailable (Offline). Local Foundation will continue working."
        }
        val safeModel = modelId.trim().ifBlank { DEFAULT_MODEL_ID }
        val startMs = System.currentTimeMillis()
        return try {
            val (replyText, usedModel) = runWithFailover(
                primaryModelId = safeModel,
                createModel = ::createDiagnosticModel
            ) { model, activeId ->
                val buffer = StringBuilder()
                model.generateContentStream("Reply with exactly: OK").collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim() to activeId
            }
            val elapsedMs = System.currentTimeMillis() - startMs
            if (replyText.isNotEmpty()) {
                val note = if (usedModel != safeModel) " (auto-failover from $safeModel)" else ""
                true to "Connected to $usedModel via Firebase AI Logic (${elapsedMs}ms)$note."
            } else {
                false to "Connected to $usedModel, but received an empty response."
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini connectivity test timed out", e)
            false to "Timed out waiting for $safeModel and fallback $FALLBACK_MODEL_ID."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini connectivity test failed", e)
            false to (e.localizedMessage ?: "Gemini connection error (${e.javaClass.simpleName})")
        }
    }

    override suspend fun processCommand(
        userMessage: String,
        recentHistory: List<ChatMessage>,
        preferredLanguage: AppLanguage,
        modelId: String,
        operatingMode: OperatingMode,
        browserContext: InspectedPageContext?,
        gmailConnected: Boolean
    ): AiBrainResult {
        if (!isNetworkAvailable()) {
            return AiBrainResult.Offline("Internet unavailable — continuing with Local Foundation.")
        }

        val activeModelId = modelId.trim().ifBlank { DEFAULT_MODEL_ID }
        val historyContent = recentHistory.takeLast(12).map { msg ->
            content(role = if (msg.isUser) "user" else "model") {
                text(msg.text)
            }
        }

        return try {
            val (rawJson, usedModelId) = runWithFailover(
                primaryModelId = activeModelId,
                createModel = { id ->
                    createStructuredModel(
                        modelId = id,
                        preferredLanguage = preferredLanguage,
                        operatingMode = operatingMode,
                        browserContext = browserContext,
                        gmailConnected = gmailConnected
                    )
                }
            ) { model, currentId ->
                val chat = model.startChat(history = historyContent)
                val buffer = StringBuilder()
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString().trim() to currentId
            }

            if (rawJson.isBlank()) {
                return AiBrainResult.Error("Gemini returned an empty response.")
            }
            val parsed = parseStructuredResponse(rawJson, preferredLanguage)
            AiBrainResult.Success(response = parsed, modelId = usedModelId)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI request timed out after fallback attempt", e)
            AiBrainResult.Error("Gemini AI request timed out. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI generation failed", e)
            AiBrainResult.Error(e.localizedMessage ?: "Gemini AI connection failed.", e)
        }
    }

    override suspend fun summarizeBrowserContent(
        topic: String,
        extractedSourceBlocks: List<String>,
        compareMode: Boolean,
        preferredLanguage: AppLanguage,
        modelId: String
    ): Result<String> {
        if (!isNetworkAvailable()) {
            return Result.failure(IllegalStateException("Network offline"))
        }
        if (extractedSourceBlocks.isEmpty()) {
            return Result.failure(IllegalArgumentException("No extracted webpage content available to summarize."))
        }
        val activeModel = modelId.trim().ifBlank { DEFAULT_MODEL_ID }
        val langInstruction = when (preferredLanguage) {
            AppLanguage.HINDI -> "Respond in warm, clear conversational Hindi (Devanagari script)."
            AppLanguage.HINGLISH -> "Respond in clear, warm Hinglish."
            AppLanguage.ENGLISH -> "Respond in clear, warm English."
        }
        val modeInstruction = if (compareMode) {
            "Compare the extracted sources cleanly: highlight key differences, pros/cons, and practical takeaways."
        } else {
            "Provide a clear, natural spoken-friendly synthesis of the extracted webpage information."
        }
        val prompt = buildString {
            appendLine("You are Sophia summarizing REAL content extracted from the Browser.")
            appendLine("Topic/Query: $topic")
            appendLine(langInstruction)
            appendLine(modeInstruction)
            appendLine("STRICT RULE: Only state facts present in the extracted blocks below. Do NOT invent extra facts.")
            appendLine()
            extractedSourceBlocks.take(6).forEachIndexed { idx, block ->
                appendLine("--- Source ${idx + 1} ---")
                appendLine(block.take(1800))
            }
        }
        return try {
            val (text, _) = runWithFailover(
                primaryModelId = activeModel,
                createModel = ::createSummaryModel
            ) { model, _ ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    chunk.text?.let { buffer.append(it) }
                }
                buffer.toString().trim() to activeModel
            }
            if (text.isBlank()) Result.failure(IllegalStateException("Gemini returned empty summary"))
            else Result.success(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun createSummaryModel(modelId: String): GenerativeModel {
        val safeModelId = modelId.trim().ifBlank { DEFAULT_MODEL_ID }
        return Firebase.ai.generativeModel(
            modelName = safeModelId,
            generationConfig = generationConfig {
                temperature = 0.45f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = thinkingLevelFor(safeModelId)
                }
            }
        )
    }

    companion object {
        const val DEFAULT_MODEL_ID = "gemini-4-hydrogen"
        const val FALLBACK_MODEL_ID = "gemini-3.5-flash-lite"

        fun parseJsonObjectForSharedUse(rawJson: String): Map<String, Any?> =
            PureJsonParser(rawJson).parseObject()

        /**
         * Pure JSON parser exposed for deterministic JVM unit testing of allowlist, 3-level security & schema.
         */
        fun parseStructuredResponse(
            rawJson: String,
            fallbackLanguage: AppLanguage
        ): AiBrainResponse {
            val map = PureJsonParser(rawJson).parseObject()
            val reply = (map["reply"] as? String)?.trim().orEmpty()
                .ifBlank { "जी Sir, बताइए मैं आपकी कैसे मदद करूँ?" }
            val detectedLang = AppLanguage.fromCode(
                map["detectedLanguage"] as? String ?: fallbackLanguage.code
            )
            val intentType = runCatching {
                AiIntentType.valueOf((map["intentType"] as? String) ?: AiIntentType.CHAT.name)
            }.getOrDefault(AiIntentType.CHAT)

            val rawAction = (map["androidAction"] as? String) ?: "NONE"
            val allowlistedAction = validateAllowlistedAction(rawAction)
            val payload = (map["actionPayload"] as? String)?.trim().orEmpty()

            val parsedMode = OperatingMode.fromCode(map["operatingMode"] as? String)
            val parsedLevel = runCatching {
                PermissionLevel.valueOf((map["permissionLevel"] as? String) ?: PermissionLevel.LEVEL_1_NORMAL.name)
            }.getOrDefault(PermissionLevel.LEVEL_1_NORMAL)

            // Policy guard: always enforce Level 2 / Level 3 approval for sensitive actions
            val modelApproval = (map["requiresApproval"] as? Boolean) ?: false
            val isLevel2PolicyAction = allowlistedAction in setOf(
                ActionType.OPEN_BROWSER_URL,
                ActionType.WEB_SEARCH,
                ActionType.SHARE_TEXT,
                ActionType.LOCK_SCREEN,
                ActionType.BROWSER_FORM_FILL_PREVIEW,
                ActionType.BROWSER_FILL_FORM_WEBVIEW
            ) || (allowlistedAction == ActionType.OPEN_DIALER && payload.isNotBlank())

            val effectiveLevel = when {
                parsedLevel == PermissionLevel.LEVEL_3_USER_PARTICIPATION -> PermissionLevel.LEVEL_3_USER_PARTICIPATION
                isLevel2PolicyAction || modelApproval || parsedLevel == PermissionLevel.LEVEL_2_CONFIRMATION ->
                    PermissionLevel.LEVEL_2_CONFIRMATION
                else -> PermissionLevel.LEVEL_1_NORMAL
            }

            val approvalReason = (map["approvalReason"] as? String)?.trim().orEmpty()
            val steps = (map["planSteps"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: emptyList()

            val mood = runCatching {
                AvatarAnimationState.valueOf(
                    (map["avatarMood"] as? String) ?: AvatarAnimationState.SPEAKING.name
                )
            }.getOrDefault(AvatarAnimationState.SPEAKING)

            return AiBrainResponse(
                replyText = reply,
                detectedLanguage = detectedLang,
                intentType = intentType,
                androidAction = allowlistedAction,
                actionPayload = payload,
                requiresApproval = modelApproval || isLevel2PolicyAction || effectiveLevel != PermissionLevel.LEVEL_1_NORMAL,
                approvalReason = approvalReason,
                planSteps = steps,
                avatarMood = mood,
                operatingMode = parsedMode,
                permissionLevel = effectiveLevel
            )
        }

        private class PureJsonParser(raw: String) {
            private val input = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            private var pos = 0

            fun parseObject(): Map<String, Any?> {
                skipWhitespace()
                if (pos >= input.length || input[pos] != '{') {
                    throw IllegalArgumentException("Expected JSON object")
                }
                pos++
                val result = LinkedHashMap<String, Any?>()
                skipWhitespace()
                if (pos < input.length && input[pos] == '}') {
                    pos++
                    return result
                }
                while (pos < input.length) {
                    skipWhitespace()
                    val key = parseString()
                    skipWhitespace()
                    if (pos < input.length && input[pos] == ':') pos++
                    val value = parseValue()
                    result[key] = value
                    skipWhitespace()
                    if (pos < input.length && input[pos] == ',') {
                        pos++
                    } else if (pos < input.length && input[pos] == '}') {
                        pos++
                        return result
                    } else {
                        break
                    }
                }
                return result
            }

            private fun parseValue(): Any? {
                skipWhitespace()
                if (pos >= input.length) return null
                return when (input[pos]) {
                    '"' -> parseString()
                    '{' -> parseObject()
                    '[' -> parseArray()
                    't' -> { pos += 4; true }
                    'f' -> { pos += 5; false }
                    'n' -> { pos += 4; null }
                    else -> parseNumberToken()
                }
            }

            private fun parseArray(): List<Any?> {
                pos++ // '['
                val list = ArrayList<Any?>()
                skipWhitespace()
                if (pos < input.length && input[pos] == ']') {
                    pos++
                    return list
                }
                while (pos < input.length) {
                    list.add(parseValue())
                    skipWhitespace()
                    if (pos < input.length && input[pos] == ',') {
                        pos++
                    } else if (pos < input.length && input[pos] == ']') {
                        pos++
                        return list
                    } else {
                        break
                    }
                }
                return list
            }

            private fun parseString(): String {
                if (pos >= input.length || input[pos] != '"') return ""
                pos++
                val sb = StringBuilder()
                while (pos < input.length) {
                    val c = input[pos++]
                    when (c) {
                        '"' -> return sb.toString()
                        '\\' -> if (pos < input.length) {
                            when (val esc = input[pos++]) {
                                '"', '\\', '/' -> sb.append(esc)
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> if (pos + 4 <= input.length) {
                                    val hex = input.substring(pos, pos + 4)
                                    pos += 4
                                    hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                }
                                else -> sb.append(esc)
                            }
                        }
                        else -> sb.append(c)
                    }
                }
                return sb.toString()
            }

            private fun parseNumberToken(): Any {
                val start = pos
                while (pos < input.length && input[pos] !in charArrayOf(',', '}', ']', ' ', '\n', '\r', '\t')) {
                    pos++
                }
                val token = input.substring(start, pos)
                return token.toLongOrNull() ?: token.toDoubleOrNull() ?: token
            }

            private fun skipWhitespace() {
                while (pos < input.length && input[pos].isWhitespace()) pos++
            }
        }

        private fun validateAllowlistedAction(name: String): ActionType? {
            if (name == "NONE" || name.isBlank()) return null
            val allowed = setOf(
                ActionType.OPEN_APP,
                ActionType.SEARCH_YOUTUBE,
                ActionType.SEARCH_MAPS,
                ActionType.OPEN_PLAY_STORE,
                ActionType.OPEN_GALLERY,
                ActionType.PICK_LOCAL_PHOTO,
                ActionType.READ_NOTIFICATIONS,
                ActionType.ACCESSIBILITY_ACTION,
                ActionType.LOCK_SCREEN,
                ActionType.OPEN_SETTINGS,
                ActionType.OPEN_WIFI_SETTINGS,
                ActionType.OPEN_BLUETOOTH_SETTINGS,
                ActionType.OPEN_DISPLAY_SETTINGS,
                ActionType.OPEN_SOUND_SETTINGS,
                ActionType.OPEN_BATTERY_SETTINGS,
                ActionType.OPEN_APP_SETTINGS,
                ActionType.OPEN_DIALER,
                ActionType.OPEN_CAMERA,
                ActionType.OPEN_ALARMS,
                ActionType.SET_TIMER,
                ActionType.OPEN_CALENDAR,
                ActionType.OPEN_BROWSER_URL,
                ActionType.WEB_SEARCH,
                ActionType.SHARE_TEXT,
                ActionType.READ_TIME_DATE,
                ActionType.READ_DEVICE_STATUS,
                ActionType.BROWSER_OPEN_WEBSITE,
                ActionType.BROWSER_CONTROL,
                ActionType.BROWSER_RESEARCH,
                ActionType.BROWSER_READ_PAGE,
                ActionType.BROWSER_SUMMARIZE_PAGE,
                ActionType.BROWSER_COMPARE_PAGES,
                ActionType.BROWSER_YOUTUBE_AUTOMATION,
                ActionType.BROWSER_FORM_FILL_PREVIEW,
                ActionType.BROWSER_SWITCH_TAB,
                ActionType.BROWSER_BOOKMARK_PAGE,
                ActionType.BROWSER_TOGGLE_PRIVATE,
                ActionType.BROWSER_TOGGLE_DESKTOP,
                ActionType.BROWSER_CLICK_ELEMENT,
                ActionType.BROWSER_FILL_FORM_WEBVIEW,
                ActionType.GMAIL_SEARCH_OTP,
                ActionType.GMAIL_CONNECT,
                ActionType.VOICE_STANDBY,
                ActionType.VOICE_WAKE,
                ActionType.STOP_ACTIVE_TASK
            )
            val candidate = runCatching { ActionType.valueOf(name) }.getOrNull() ?: return null
            return if (candidate in allowed) candidate else null
        }
    }
}
