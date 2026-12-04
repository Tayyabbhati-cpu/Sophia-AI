package com.example.sophia.ai

import android.net.Uri
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.BrowserResultItem
import com.example.sophia.model.FormSubmissionPreview
import com.example.sophia.model.YouTubeVideoItem

enum class BrowserAgentStatus {
    PHASE_3_NOT_CONNECTED,
    AUTH_REQUIRED,
    NEEDS_USER,
    AWAITING_CONFIRMATION,
    SUCCESS,
    FAILED,
    CANCELLED
}

enum class RemoteBrowserAction {
    OPEN_WEBSITE,
    BROWSER_CONTROL,
    WEB_RESEARCH,
    YOUTUBE_AUTOMATION,
    FILL_FORM_PREVIEW
}

data class BrowserSearchRequest(
    val query: String,
    val maxItems: Int = 6,
    val preferredEngine: String = "Google"
)

data class RemoteBrowserRequest(
    val action: RemoteBrowserAction,
    val command: String,
    val url: String? = null,
    val query: String? = null,
    val controlAction: String? = null,
    val fields: Map<String, String> = emptyMap(),
    val youtubeMode: String = "SEARCH_VIDEOS",
    val openFirstVideo: Boolean = false,
    val tabIndex: Int? = null,
    val clickText: String? = null
)

data class RemoteBrowserTaskResponse(
    val status: BrowserAgentStatus,
    val backendTaskId: String = "",
    val backendStatusRaw: String = "",
    val progressPercent: Int = 0,
    val currentStep: String = "",
    val completedSteps: List<String> = emptyList(),
    val pendingSteps: List<String> = emptyList(),
    val failedSteps: List<String> = emptyList(),
    val currentUrl: String = "",
    val pageTitle: String = "",
    val headings: List<String> = emptyList(),
    val paragraphs: List<String> = emptyList(),
    val results: List<BrowserResultItem> = emptyList(),
    val youtubeVideos: List<YouTubeVideoItem> = emptyList(),
    val sourceUrls: List<String> = emptyList(),
    val screenshotBase64: String = "",
    val formPreview: FormSubmissionPreview? = null,
    val safeHandoffUrl: String = "",
    val honestNotice: String = "",
    val errorDetail: String? = null
)

data class BrowserSearchResult(
    val status: BrowserAgentStatus,
    val query: String,
    val items: List<BrowserResultItem> = emptyList(),
    val safeHandoffUrl: String,
    val honestNotice: String
)

data class BackendHealthResult(
    val reachable: Boolean,
    val playwrightAvailable: Boolean = false,
    val activeSessions: Int = 0,
    val message: String
)

/**
 * Integration Contract between Sophia AI Android Engine and the Playwright Cloud Browser Backend.
 */
interface CloudBrowserAgent {
    val isConnected: Boolean

    suspend fun checkHealth(baseUrl: String): BackendHealthResult

    suspend fun executeTask(
        baseUrl: String,
        request: RemoteBrowserRequest,
        language: AppLanguage
    ): RemoteBrowserTaskResponse

    suspend fun pauseBackendTask(baseUrl: String, backendTaskId: String): Result<Unit>

    suspend fun resumeBackendTask(baseUrl: String, backendTaskId: String): Result<Unit>

    suspend fun cancelBackendTask(baseUrl: String, backendTaskId: String): Result<Unit>

    suspend fun confirmSubmitForm(
        baseUrl: String,
        backendTaskId: String,
        userConfirmedSubmit: Boolean
    ): RemoteBrowserTaskResponse

    suspend fun searchAndExtract(
        request: BrowserSearchRequest,
        language: AppLanguage
    ): BrowserSearchResult
}

/**
 * Legacy stub kept strictly for offline/unit fallback when no backend URL is provided.
 */
class Phase2BrowserAgentStub : CloudBrowserAgent {
    override val isConnected: Boolean = false

    override suspend fun checkHealth(baseUrl: String): BackendHealthResult =
        BackendHealthResult(
            reachable = false,
            message = "Cloud Browser Backend URL is not configured."
        )

    override suspend fun executeTask(
        baseUrl: String,
        request: RemoteBrowserRequest,
        language: AppLanguage
    ): RemoteBrowserTaskResponse {
        val q = request.query ?: request.url ?: request.command
        val safeUrl = request.url ?: "https://www.google.com/search?q=${Uri.encode(q)}"
        return RemoteBrowserTaskResponse(
            status = BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
            currentUrl = safeUrl,
            safeHandoffUrl = safeUrl,
            honestNotice = searchAndExtract(BrowserSearchRequest(q), language).honestNotice
        )
    }

    override suspend fun pauseBackendTask(baseUrl: String, backendTaskId: String): Result<Unit> =
        Result.failure(IllegalStateException("Backend not connected"))

    override suspend fun resumeBackendTask(baseUrl: String, backendTaskId: String): Result<Unit> =
        Result.failure(IllegalStateException("Backend not connected"))

    override suspend fun cancelBackendTask(baseUrl: String, backendTaskId: String): Result<Unit> =
        Result.failure(IllegalStateException("Backend not connected"))

    override suspend fun confirmSubmitForm(
        baseUrl: String,
        backendTaskId: String,
        userConfirmedSubmit: Boolean
    ): RemoteBrowserTaskResponse = RemoteBrowserTaskResponse(
        status = BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
        errorDetail = "Backend not connected"
    )

    override suspend fun searchAndExtract(
        request: BrowserSearchRequest,
        language: AppLanguage
    ): BrowserSearchResult {
        val encoded = Uri.encode(request.query)
        val handoffUrl = "https://www.google.com/search?q=$encoded"
        val notice = when (language) {
            AppLanguage.HINDI ->
                "ईमानदार स्थिति: Cloud Browser Backend URL अभी Settings में सेट नहीं है। असली Playwright वेब ऑटोमेशन के लिए Settings में अपना Cloud Browser Backend URL डालें, या नीचे फ़ोन ब्राउज़र में \"${request.query}\" खोलें।"
            AppLanguage.HINGLISH ->
                "Honest status: Cloud Browser Backend URL abhi Settings mein set nahi hai. Real Playwright web automation ke liye Settings mein Backend URL daalein, ya neeche phone browser mein \"${request.query}\" kholein."
            AppLanguage.ENGLISH ->
                "Honest status: Cloud Browser Backend URL is not configured in Settings yet. Enter your Playwright Cloud Backend URL in Settings for automated browsing, or approve opening \"${request.query}\" in your phone browser below."
        }
        return BrowserSearchResult(
            status = BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
            query = request.query,
            items = emptyList(),
            safeHandoffUrl = handoffUrl,
            honestNotice = notice
        )
    }
}
