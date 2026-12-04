package com.example.sophia.model

import java.util.Locale

enum class AppLanguage(
    val code: String,
    val displayName: String,
    val speechLocaleTag: String,
    val ttsLocale: Locale
) {
    HINDI(
        code = "hi",
        displayName = "हिन्दी",
        speechLocaleTag = "hi-IN",
        ttsLocale = Locale.forLanguageTag("hi-IN")
    ),
    ENGLISH(
        code = "en",
        displayName = "English",
        speechLocaleTag = "en-IN",
        ttsLocale = Locale.forLanguageTag("en-IN")
    ),
    HINGLISH(
        code = "hi-en",
        displayName = "Hinglish",
        speechLocaleTag = "en-IN",
        ttsLocale = Locale.forLanguageTag("hi-IN")
    );

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: HINDI
    }
}

/**
 * Dual operating modes controlled by the common Gemini AI Brain.
 */
enum class OperatingMode(
    val code: String,
    val labelHi: String,
    val labelHiEn: String,
    val labelEn: String
) {
    AUTO("AUTO", "ऑटो (स्मार्ट)", "Auto (Smart)", "Auto (Smart)"),
    PHONE("PHONE", "मोड A: फ़ोन ऑपरेटर", "Mode A: Phone Operator", "Mode A: Phone Operator"),
    BROWSER("BROWSER", "मोड B: ब्राउज़र ऑपरेटर", "Mode B: Browser Operator", "Mode B: Browser Operator");

    fun localizedLabel(language: AppLanguage): String = when (language) {
        AppLanguage.HINDI -> labelHi
        AppLanguage.HINGLISH -> labelHiEn
        AppLanguage.ENGLISH -> labelEn
    }

    companion object {
        fun fromCode(code: String?): OperatingMode =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: AUTO
    }
}

/**
 * 3-Level Permission & Security System.
 */
enum class PermissionLevel {
    LEVEL_1_NORMAL,
    LEVEL_2_CONFIRMATION,
    LEVEL_3_USER_PARTICIPATION
}

enum class BrowserThemeMode(val code: String) {
    SYSTEM("SYSTEM"),
    DARK("DARK"),
    LIGHT("LIGHT");

    companion object {
        fun fromCode(code: String?): BrowserThemeMode =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
    }
}

data class BrowserTabState(
    val id: String,
    val title: String = "Google",
    val url: String = "https://www.google.com",
    val progress: Int = 100,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isPrivate: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isSecureHttps: Boolean = true,
    val textZoomPercent: Int = 100,
    val errorMessage: String? = null
)

data class BrowserInteractiveElement(
    val index: Int,
    val tag: String,
    val text: String,
    val href: String = "",
    val isSensitiveSubmit: Boolean = false
)

data class BrowserFormFieldInfo(
    val name: String,
    val inputType: String,
    val label: String,
    val valuePreview: String = "",
    val required: Boolean = false,
    val isSensitive: Boolean = false
)

data class InspectedPageContext(
    val tabId: String = "",
    val url: String = "",
    val title: String = "",
    val headings: List<String> = emptyList(),
    val summaryText: String = "",
    val interactiveItems: List<BrowserInteractiveElement> = emptyList(),
    val formFields: List<BrowserFormFieldInfo> = emptyList(),
    val hasPasswordField: Boolean = false,
    val hasOtpField: Boolean = false,
    val hasCaptcha: Boolean = false,
    val hasPaymentKeyword: Boolean = false,
    val inspectedAtMs: Long = 0L
) {
    val hasLevel3Barrier: Boolean
        get() = hasPasswordField || hasOtpField || hasCaptcha || hasPaymentKeyword
}

data class BrowserBookmark(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class BrowserHistoryEntry(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class BrowserDownloadItem(
    val id: Long = 0L,
    val fileName: String,
    val url: String,
    val mimeType: String = "",
    val statusLabel: String = "Started",
    val createdAt: Long = System.currentTimeMillis()
)

data class GmailConnectionState(
    val connected: Boolean = false,
    val accountEmail: String = "",
    val hasAccessToken: Boolean = false,
    val statusMessage: String = "",
    val isChecking: Boolean = false
)

/**
 * Ephemeral OTP notice surfaced directly to user UI. NEVER written to Room, DataStore, Firestore, or logs.
 */
data class GmailOtpNotice(
    val sender: String,
    val subject: String,
    val otpCode: String?,
    val snippet: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

data class LocalPhotoPickRequest(
    val id: Long = System.currentTimeMillis(),
    val queryHint: String = ""
)

/**
 * All 10 required animations for Sophia's 3D Animated Female Character.
 */
enum class AvatarAnimationState(
    val labelHi: String,
    val labelEn: String
) {
    IDLE("तैयार (Idle)", "Idle"),
    GREETING("नमस्ते Sir! (Greeting)", "Greeting"),
    LISTENING("सुन रही हूँ (Listening)", "Listening"),
    SPEAKING("बोल रही हूँ (Lip-Sync)", "Speaking"),
    THINKING("सोच रही हूँ (Thinking)", "Thinking"),
    WORKING("लैपटॉप पर काम (Working)", "Working"),
    SEARCHING("सर्च कर रही हूँ (Searching)", "Searching"),
    SUCCESS("काम पूरा! (Success)", "Success"),
    ERROR("समस्या समझा रही हूँ (Error)", "Error"),
    GOODBYE("अलविदा Sir! (Goodbye)", "Goodbye");

    fun localizedLabel(language: AppLanguage): String =
        if (language == AppLanguage.HINDI) labelHi else labelEn
}

enum class AiBrainState {
    READY,
    THINKING,
    OFFLINE_FALLBACK,
    ERROR
}

enum class CloudBrowserStatus {
    NOT_CONFIGURED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class BrowserResultItem(
    val rank: Int,
    val title: String,
    val source: String,
    val url: String,
    val snippet: String = ""
)

data class YouTubeVideoItem(
    val rank: Int,
    val title: String,
    val channel: String,
    val description: String,
    val url: String
)

data class FormFieldPreview(
    val field: String,
    val valuePreview: String,
    val filled: Boolean
)

data class FormSubmissionPreview(
    val backendTaskId: String,
    val pageUrl: String,
    val pageTitle: String,
    val filledFields: List<FormFieldPreview> = emptyList(),
    val missingRequiredFields: List<String> = emptyList(),
    val submitButtons: List<String> = emptyList(),
    val warning: String = ""
)

data class BrowserWorkflowState(
    val isActive: Boolean = false,
    val taskId: Long? = null,
    val backendTaskId: String = "",
    val taskName: String = "",
    val category: String = "",
    val query: String = "",
    val currentUrl: String = "",
    val pageTitle: String = "",
    val currentStep: String = "",
    val stageLabel: String = "",
    val progressPercent: Int = 0,
    val startTimeMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val phase3Connected: Boolean = false,
    val completedSteps: List<String> = emptyList(),
    val pendingSteps: List<String> = emptyList(),
    val failedSteps: List<String> = emptyList(),
    val results: List<BrowserResultItem> = emptyList(),
    val youtubeVideos: List<YouTubeVideoItem> = emptyList(),
    val extractedHeadings: List<String> = emptyList(),
    val extractedSummary: String = "",
    val comparisonSummary: String = "",
    val sourceUrls: List<String> = emptyList(),
    val screenshotBase64: String = "",
    val formPreview: FormSubmissionPreview? = null,
    val handoffUrl: String = "",
    val honestStatusNote: String = "",
    val isPaused: Boolean = false,
    val barrierDetected: Boolean = false,
    val operatingModeLabel: String = "Built-in Browser",
    val activeTabTitle: String = "",
    val formFieldInputs: Map<String, String> = emptyMap(),
    val localWebViewFormFill: Boolean = false
)

enum class TaskStatus {
    CREATED,
    PLANNING,
    AWAITING_APPROVAL,
    RUNNING,
    VERIFYING,
    COMPLETED,
    PAUSED,
    NEEDS_USER,
    FAILED,
    CANCELLED;

    val isActive: Boolean
        get() = this == CREATED ||
            this == PLANNING ||
            this == AWAITING_APPROVAL ||
            this == RUNNING ||
            this == VERIFYING ||
            this == PAUSED
}

enum class StepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    PAUSED,
    FAILED,
    SKIPPED
}

data class TaskStep(
    val stepIndex: Int,
    val title: String,
    val toolName: String,
    val status: StepStatus = StepStatus.PENDING,
    val detail: String = ""
)

enum class ActionType {
    OPEN_SETTINGS,
    OPEN_WIFI_SETTINGS,
    OPEN_BLUETOOTH_SETTINGS,
    OPEN_DISPLAY_SETTINGS,
    OPEN_SOUND_SETTINGS,
    OPEN_BATTERY_SETTINGS,
    OPEN_APP_SETTINGS,
    OPEN_DIALER,
    OPEN_CAMERA,
    OPEN_ALARMS,
    SET_TIMER,
    OPEN_CALENDAR,
    OPEN_BROWSER_URL,
    WEB_SEARCH,
    SHARE_TEXT,
    READ_TIME_DATE,
    READ_DEVICE_STATUS,
    SWITCH_LANGUAGE,
    SHOW_HELP,
    UNSUPPORTED_PHASE_FEATURE,
    // Phase 2 additions
    OPEN_APP,
    SEARCH_YOUTUBE,
    LOCK_SCREEN,
    AI_CONVERSATION,
    AI_TASK_PLAN,
    BROWSER_SEARCH_WORKFLOW,
    GOODBYE_ACTION,
    // Phase 3 Cloud Browser Automation & Task Control additions
    BROWSER_OPEN_WEBSITE,
    BROWSER_CONTROL,
    BROWSER_RESEARCH,
    BROWSER_READ_PAGE,
    BROWSER_SUMMARIZE_PAGE,
    BROWSER_COMPARE_PAGES,
    BROWSER_YOUTUBE_AUTOMATION,
    BROWSER_FORM_FILL_PREVIEW,
    STOP_ACTIVE_TASK,
    // Final Upgrade: Dual Operator (Mode A Phone + Mode B Built-in Browser + Gmail + Voice Standby)
    SEARCH_MAPS,
    OPEN_PLAY_STORE,
    OPEN_GALLERY,
    PICK_LOCAL_PHOTO,
    READ_NOTIFICATIONS,
    ACCESSIBILITY_ACTION,
    BROWSER_SWITCH_TAB,
    BROWSER_BOOKMARK_PAGE,
    BROWSER_TOGGLE_PRIVATE,
    BROWSER_TOGGLE_DESKTOP,
    BROWSER_CLICK_ELEMENT,
    BROWSER_FILL_FORM_WEBVIEW,
    GMAIL_SEARCH_OTP,
    GMAIL_CONNECT,
    VOICE_STANDBY,
    VOICE_WAKE
}

data class SophiaTask(
    val id: Long = 0L,
    val userGoal: String,
    val createdAt: Long = System.currentTimeMillis(),
    val completionTimeMs: Long? = null,
    val steps: List<TaskStep> = emptyList(),
    val currentStepIndex: Int = 0,
    val progressPercent: Int = 0,
    val category: String = "ANDROID_ACTION",
    val targetUrl: String = "",
    val sourceUrls: List<String> = emptyList(),
    val finalResultSummary: String = "",
    val approvalRequired: Boolean = false,
    val approvalReason: String = "",
    val status: TaskStatus = TaskStatus.CREATED,
    val verificationEvidence: String = "",
    val errorSummary: String = "",
    val actionType: ActionType = ActionType.SHOW_HELP,
    val actionPayload: String = "",
    val operatingMode: OperatingMode = OperatingMode.AUTO,
    val permissionLevel: PermissionLevel = PermissionLevel.LEVEL_1_NORMAL,
    val recoveredFromInterruption: Boolean = false
)

data class ChatMessage(
    val id: Long = 0L,
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val languageCode: String = AppLanguage.HINDI.code,
    val linkedTaskId: Long? = null,
    val isVoiceInput: Boolean = false
)

data class SophiaSettings(
    val language: AppLanguage = AppLanguage.HINDI,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val confirmBeforeExternalAction: Boolean = true,
    val saveHistoryLocally: Boolean = true,
    val aiBrainEnabled: Boolean = true,
    val floatingPopupEnabled: Boolean = false,
    val selectedModelId: String = "gemini-4-hydrogen",
    val cloudBackendUrl: String = "",
    val operatingMode: OperatingMode = OperatingMode.AUTO,
    val browserThemeMode: BrowserThemeMode = BrowserThemeMode.SYSTEM,
    val browserDesktopDefault: Boolean = false,
    val browserJavascriptEnabled: Boolean = true,
    val browserCookiesEnabled: Boolean = true,
    val browserThirdPartyCookies: Boolean = false,
    val browserTextZoom: Int = 100,
    val voiceStandby: Boolean = false
)

enum class VoiceState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR
}

data class VoiceUiStatus(
    val state: VoiceState = VoiceState.IDLE,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val statusMessage: String = "",
    val speechRecognitionAvailable: Boolean = true,
    val ttsReady: Boolean = false
)

enum class SophiaTab {
    HOME,
    CHAT,
    AUTOMATION,
    TASKS,
    SETTINGS
}
