package com.example.sophia.ai

import com.example.sophia.model.AppLanguage
import com.example.sophia.model.BrowserResultItem
import com.example.sophia.model.FormFieldPreview
import com.example.sophia.model.FormSubmissionPreview
import com.example.sophia.model.YouTubeVideoItem
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Real OkHttp client connecting Sophia AI Android to the Node.js + Playwright Cloud Browser Backend.
 * Uses Firebase Auth ID Token (`Authorization: Bearer <idToken>`) and NEVER stores credentials or fakes results.
 */
class RemotePlaywrightBrowserAgent(
    private val idTokenProvider: suspend () -> String?,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val wakeBackoffDelaysMs: List<Long> = DEFAULT_WAKE_BACKOFF_MS
) : CloudBrowserAgent {

    @Volatile
    private var lastVerifiedConnected: Boolean = false

    override val isConnected: Boolean
        get() = lastVerifiedConnected

    override suspend fun checkHealth(baseUrl: String): BackendHealthResult =
        checkHealthWithWakeUp(baseUrl = baseUrl)

    suspend fun checkHealthWithWakeUp(
        baseUrl: String,
        language: AppLanguage = AppLanguage.ENGLISH,
        onWakeProgress: (attempt: Int, maxAttempts: Int, detail: String) -> Unit = { _, _, _ -> }
    ): BackendHealthResult = checkHealthInternal(
        baseUrl = baseUrl,
        language = language,
        onWakeProgress = onWakeProgress
    ).result

    private suspend fun checkHealthInternal(
        baseUrl: String,
        language: AppLanguage,
        onWakeProgress: (attempt: Int, maxAttempts: Int, detail: String) -> Unit
    ): HealthProbeOutcome = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeBaseUrl(baseUrl)
            ?: return@withContext HealthProbeOutcome(
                result = BackendHealthResult(
                    reachable = false,
                    message = "Cloud Browser Backend URL is empty or invalid (must start with https:// or http://)."
                ),
                transientFailure = false
            )

        val maxAttempts = wakeBackoffDelaysMs.size + 1
        var lastTransientMessage = "Backend server did not finish waking up in time."

        for (attempt in 0 until maxAttempts) {
            try {
                val request = Request.Builder()
                    .url("$cleanUrl/health")
                    .get()
                    .build()
                val outcome: HealthProbeOutcome? = httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type")

                    if (!response.isSuccessful) {
                        lastVerifiedConnected = false
                        if (response.code in TRANSIENT_WAKE_HTTP_CODES) {
                            lastTransientMessage = "Server waking up (HTTP ${response.code})."
                            null // retry if attempts remain
                        } else {
                            HealthProbeOutcome(
                                result = BackendHealthResult(
                                    reachable = false,
                                    message = "Backend responded with HTTP ${response.code}."
                                ),
                                transientFailure = false
                            )
                        }
                    } else if (isBootingHtmlPage(contentType, bodyStr)) {
                        lastVerifiedConnected = false
                        lastTransientMessage = "Server container is still starting (boot page)."
                        null // retry if attempts remain
                    } else {
                        val json = parseJsonObject(bodyStr)
                        val statusOk = (json["status"] as? String) == "ok"
                        val pwAvail = (json["playwrightAvailable"] as? Boolean) ?: false
                        val sessions = (json["activeSessions"] as? Number)?.toInt() ?: 0
                        lastVerifiedConnected = statusOk
                        HealthProbeOutcome(
                            result = BackendHealthResult(
                                reachable = statusOk,
                                playwrightAvailable = pwAvail,
                                activeSessions = sessions,
                                message = if (statusOk) {
                                    val pwText = if (pwAvail) "Playwright Chromium Ready" else "Playwright runtime missing on server"
                                    "Connected ($pwText • Sessions: $sessions)"
                                } else {
                                    "Unexpected backend health status."
                                }
                            ),
                            transientFailure = false
                        )
                    }
                }
                if (outcome != null) {
                    return@withContext outcome
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastVerifiedConnected = false
                lastTransientMessage = e.localizedMessage ?: e.javaClass.simpleName
            } catch (e: Exception) {
                lastVerifiedConnected = false
                return@withContext HealthProbeOutcome(
                    result = BackendHealthResult(
                        reachable = false,
                        message = "Cannot reach Cloud Browser Backend: ${e.localizedMessage ?: e.javaClass.simpleName}"
                    ),
                    transientFailure = false
                )
            }

            if (attempt < wakeBackoffDelaysMs.size) {
                onWakeProgress(
                    attempt + 1,
                    maxAttempts,
                    wakeStatusMessage(language, attempt + 1, maxAttempts, lastTransientMessage)
                )
                delay(wakeBackoffDelaysMs[attempt])
            }
        }

        lastVerifiedConnected = false
        HealthProbeOutcome(
            result = BackendHealthResult(
                reachable = false,
                message = wakeTimeoutDetail(language, lastTransientMessage)
            ),
            transientFailure = true
        )
    }

    override suspend fun executeTask(
        baseUrl: String,
        request: RemoteBrowserRequest,
        language: AppLanguage
    ): RemoteBrowserTaskResponse = executeTaskWithWakeUp(
        baseUrl = baseUrl,
        request = request,
        language = language
    )

    suspend fun executeTaskWithWakeUp(
        baseUrl: String,
        request: RemoteBrowserRequest,
        language: AppLanguage,
        onWakeProgress: (attempt: Int, maxAttempts: Int, detail: String) -> Unit = { _, _, _ -> }
    ): RemoteBrowserTaskResponse = withContext(Dispatchers.IO) {
        val fallbackTarget = request.url ?: buildFallbackSearchUrl(request)
        val cleanUrl = normalizeBaseUrl(baseUrl)
        if (cleanUrl == null) {
            lastVerifiedConnected = false
            return@withContext RemoteBrowserTaskResponse(
                status = BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
                safeHandoffUrl = fallbackTarget,
                honestNotice = unconfiguredBackendMessage(language)
            )
        }

        val token = idTokenProvider()?.takeIf { it.isNotBlank() }
        if (token == null) {
            return@withContext RemoteBrowserTaskResponse(
                status = BrowserAgentStatus.AUTH_REQUIRED,
                safeHandoffUrl = fallbackTarget,
                honestNotice = authRequiredMessage(language),
                errorDetail = "Firebase Auth ID token missing (Google Sign-In required)"
            )
        }

        // If connection hasn't been verified yet (or dropped on sleep), wake the backend first via /health.
        // Only abort before calling /api/v1/tasks/execute if /health exhausts cold-start transient retries;
        // non-transient responses (e.g. 401/500) fall through to the authenticated task call cleanly.
        if (!lastVerifiedConnected) {
            val probe = checkHealthInternal(
                baseUrl = cleanUrl,
                language = language,
                onWakeProgress = onWakeProgress
            )
            if (probe.transientFailure && !probe.result.reachable) {
                return@withContext RemoteBrowserTaskResponse(
                    status = BrowserAgentStatus.FAILED,
                    safeHandoffUrl = fallbackTarget,
                    honestNotice = failedBackendMessage(language, probe.result.message),
                    errorDetail = probe.result.message
                )
            }
        }

        val payloadMap = linkedMapOf<String, Any?>(
            "action" to request.action.name,
            "command" to request.command,
            "url" to request.url,
            "query" to request.query,
            "controlAction" to request.controlAction,
            "mode" to request.youtubeMode,
            "openFirstVideo" to request.openFirstVideo,
            "tabIndex" to request.tabIndex,
            "text" to request.clickText,
            "wait" to true
        ).apply {
            if (request.fields.isNotEmpty()) {
                this["fields"] = request.fields
            }
        }.filterValues { it != null }

        val jsonBody = encodeJsonValue(payloadMap)
        val maxAttempts = wakeBackoffDelaysMs.size + 1
        var lastTransientError = "Server cold start timed out"

        for (attempt in 0 until maxAttempts) {
            val httpReq = Request.Builder()
                .url("$cleanUrl/api/v1/tasks/execute")
                .header("Authorization", "Bearer $token")
                .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                val parsedOrNull: RemoteBrowserTaskResponse? = httpClient.newCall(httpReq).execute().use { resp ->
                    val rawBody = resp.body?.string().orEmpty()
                    val contentType = resp.header("Content-Type")

                    if (resp.code == 401 || resp.code == 403) {
                        return@use RemoteBrowserTaskResponse(
                            status = BrowserAgentStatus.AUTH_REQUIRED,
                            safeHandoffUrl = fallbackTarget,
                            honestNotice = authRequiredMessage(language),
                            errorDetail = "HTTP ${resp.code}: ${extractErrorMessage(rawBody)}"
                        )
                    }
                    if (!resp.isSuccessful) {
                        if (resp.code in TRANSIENT_WAKE_HTTP_CODES) {
                            lastVerifiedConnected = false
                            lastTransientError = "HTTP ${resp.code}"
                            return@use null // transient cold-start -> retry
                        }
                        return@use RemoteBrowserTaskResponse(
                            status = BrowserAgentStatus.FAILED,
                            safeHandoffUrl = fallbackTarget,
                            honestNotice = failedBackendMessage(language, extractErrorMessage(rawBody)),
                            errorDetail = "HTTP ${resp.code}: ${extractErrorMessage(rawBody)}"
                        )
                    }
                    if (isBootingHtmlPage(contentType, rawBody)) {
                        lastVerifiedConnected = false
                        lastTransientError = "Backend container waking up (HTML response)"
                        return@use null // transient boot page -> retry
                    }
                    lastVerifiedConnected = true
                    parseTaskResponse(rawBody, fallbackTarget, language)
                }
                if (parsedOrNull != null) {
                    return@withContext parsedOrNull
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastVerifiedConnected = false
                lastTransientError = e.localizedMessage ?: "Network error"
            } catch (e: Exception) {
                return@withContext RemoteBrowserTaskResponse(
                    status = BrowserAgentStatus.FAILED,
                    safeHandoffUrl = fallbackTarget,
                    honestNotice = failedBackendMessage(language, e.localizedMessage ?: "Parse error"),
                    errorDetail = e.localizedMessage ?: e.javaClass.simpleName
                )
            }

            if (attempt < wakeBackoffDelaysMs.size) {
                onWakeProgress(
                    attempt + 1,
                    maxAttempts,
                    wakeStatusMessage(language, attempt + 1, maxAttempts, lastTransientError)
                )
                delay(wakeBackoffDelaysMs[attempt])
            }
        }

        lastVerifiedConnected = false
        val timeoutMsg = wakeTimeoutDetail(language, lastTransientError)
        return@withContext RemoteBrowserTaskResponse(
            status = BrowserAgentStatus.FAILED,
            safeHandoffUrl = fallbackTarget,
            honestNotice = failedBackendMessage(language, timeoutMsg),
            errorDetail = timeoutMsg
        )
    }

    override suspend fun pauseBackendTask(baseUrl: String, backendTaskId: String): Result<Unit> =
        postSimpleLifecycle(baseUrl, backendTaskId, "pause")

    override suspend fun resumeBackendTask(baseUrl: String, backendTaskId: String): Result<Unit> =
        postSimpleLifecycle(baseUrl, backendTaskId, "resume")

    override suspend fun cancelBackendTask(baseUrl: String, backendTaskId: String): Result<Unit> =
        postSimpleLifecycle(baseUrl, backendTaskId, "cancel")

    /**
     * Intentionally single-shot (never auto-retried) so confirmed form submissions are never duplicated.
     */
    override suspend fun confirmSubmitForm(
        baseUrl: String,
        backendTaskId: String,
        userConfirmedSubmit: Boolean
    ): RemoteBrowserTaskResponse = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeBaseUrl(baseUrl)
            ?: return@withContext RemoteBrowserTaskResponse(
                status = BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
                errorDetail = "Backend URL missing"
            )
        val token = idTokenProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext RemoteBrowserTaskResponse(
                status = BrowserAgentStatus.AUTH_REQUIRED,
                errorDetail = "Google Sign-In required"
            )
        val body = encodeJsonValue(mapOf("userConfirmedSubmit" to userConfirmedSubmit))
        val req = Request.Builder()
            .url("$cleanUrl/api/v1/tasks/${encodePathSegment(backendTaskId)}/confirm-submit")
            .header("Authorization", "Bearer $token")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext RemoteBrowserTaskResponse(
                        status = BrowserAgentStatus.FAILED,
                        backendTaskId = backendTaskId,
                        errorDetail = extractErrorMessage(raw),
                        honestNotice = extractErrorMessage(raw)
                    )
                }
                parseTaskResponse(raw, cleanUrl, AppLanguage.HINDI)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RemoteBrowserTaskResponse(
                status = BrowserAgentStatus.FAILED,
                backendTaskId = backendTaskId,
                errorDetail = e.localizedMessage ?: "Form confirm request failed"
            )
        }
    }

    override suspend fun searchAndExtract(
        request: BrowserSearchRequest,
        language: AppLanguage
    ): BrowserSearchResult {
        val encoded = URLEncoder.encode(request.query, "UTF-8")
        return BrowserSearchResult(
            status = BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
            query = request.query,
            items = emptyList(),
            safeHandoffUrl = "https://www.google.com/search?q=$encoded",
            honestNotice = unconfiguredBackendMessage(language)
        )
    }

    private suspend fun postSimpleLifecycle(
        baseUrl: String,
        backendTaskId: String,
        action: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeBaseUrl(baseUrl)
            ?: return@withContext Result.failure(IllegalStateException("Backend URL not configured"))
        val token = idTokenProvider()?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.failure(IllegalStateException("Google Sign-In required"))
        try {
            val req = Request.Builder()
                .url("$cleanUrl/api/v1/tasks/${encodePathSegment(backendTaskId)}/$action")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) Result.success(Unit)
                else Result.failure(IllegalStateException("HTTP ${resp.code}: ${extractErrorMessage(resp.body?.string().orEmpty())}"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseTaskResponse(
        rawJson: String,
        fallbackUrl: String,
        language: AppLanguage
    ): RemoteBrowserTaskResponse {
        val root = parseJsonObject(rawJson)
        val rawStatus = (root["status"] as? String).orEmpty().uppercase()
        val taskId = (root["taskId"] as? String).orEmpty()
        val progress = (root["progressPercent"] as? Number)?.toInt()?.coerceIn(0, 100) ?: 0
        val currentStep = (root["currentStep"] as? String).orEmpty()
        val completedSteps = asStringList(root["completedSteps"])
        val pendingSteps = asStringList(root["pendingSteps"])
        val failedSteps = asStringList(root["failedSteps"])
        val sourceUrls = asStringList(root["sourceUrls"])
        val errorStr = (root["error"] as? String)?.takeIf { it.isNotBlank() }
        val resultObj = asObjectMap(root["result"])

        val currentUrl = (resultObj["url"] as? String)
            ?: (resultObj["searchUrl"] as? String)
            ?: (resultObj["afterUrl"] as? String)
            ?: sourceUrls.firstOrNull()
            ?: fallbackUrl
        val pageTitle = (resultObj["title"] as? String)
            ?: (resultObj["afterTitle"] as? String)
            ?: ""
        val headings = asStringList(resultObj["headings"])
        val paragraphs = asStringList(resultObj["paragraphs"]).ifEmpty {
            asStringList(resultObj["afterParagraphs"])
        }
        val screenshotBase64 = (resultObj["screenshotBase64"] as? String).orEmpty()

        val searchItems = (resultObj["results"] as? List<*>)?.mapIndexedNotNull { idx, item ->
            val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val url = m["url"] as? String ?: return@mapIndexedNotNull null
            BrowserResultItem(
                rank = (m["rank"] as? Number)?.toInt() ?: (idx + 1),
                title = (m["title"] as? String).orEmpty(),
                source = (m["source"] as? String).orEmpty(),
                url = url
            )
        }.orEmpty()

        val visitedPages = (resultObj["visitedPages"] as? List<*>)?.mapIndexedNotNull { idx, item ->
            val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val url = m["url"] as? String ?: return@mapIndexedNotNull null
            BrowserResultItem(
                rank = idx + 1,
                title = (m["title"] as? String).orEmpty(),
                source = url.substringAfter("://").substringBefore("/"),
                url = url,
                snippet = (m["excerpt"] as? String).orEmpty()
            )
        }.orEmpty()

        val combinedItems = if (visitedPages.isNotEmpty()) visitedPages else searchItems

        val ytVideos = (resultObj["videos"] as? List<*>)?.mapIndexedNotNull { idx, item ->
            val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val title = (m["title"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val url = (m["url"] as? String).orEmpty()
            YouTubeVideoItem(
                rank = (m["rank"] as? Number)?.toInt() ?: (idx + 1),
                title = title,
                channel = (m["channel"] as? String).orEmpty(),
                description = (m["description"] as? String).orEmpty(),
                url = url
            )
        }.orEmpty()

        val formObj = asObjectMap(resultObj["formPreview"])
        val parsedForm = if (formObj.isNotEmpty()) {
            val filledFields = (formObj["filledFields"] as? List<*>)?.mapNotNull { entry ->
                val fm = entry as? Map<*, *> ?: return@mapNotNull null
                FormFieldPreview(
                    field = (fm["field"] as? String).orEmpty(),
                    valuePreview = (fm["valuePreview"] as? String).orEmpty(),
                    filled = (fm["filled"] as? Boolean) ?: false
                )
            }.orEmpty()
            FormSubmissionPreview(
                backendTaskId = taskId,
                pageUrl = (formObj["pageUrl"] as? String) ?: currentUrl,
                pageTitle = (formObj["pageTitle"] as? String) ?: pageTitle,
                filledFields = filledFields,
                missingRequiredFields = asStringList(formObj["missingRequiredFields"]),
                submitButtons = asStringList(formObj["submitButtons"]),
                warning = (formObj["warning"] as? String).orEmpty()
            )
        } else {
            null
        }

        val mappedStatus = when (rawStatus) {
            "COMPLETED" -> BrowserAgentStatus.SUCCESS
            "AWAITING_CONFIRMATION" -> BrowserAgentStatus.AWAITING_CONFIRMATION
            "NEEDS_USER" -> BrowserAgentStatus.NEEDS_USER
            "CANCELLED" -> BrowserAgentStatus.CANCELLED
            "FAILED" -> BrowserAgentStatus.FAILED
            else -> BrowserAgentStatus.SUCCESS
        }

        val barrierMap = asObjectMap(resultObj["barrier"])
        val barrierReason = (barrierMap["reason"] as? String)?.takeIf { it.isNotBlank() }

        val notice = when (mappedStatus) {
            BrowserAgentStatus.NEEDS_USER -> barrierReason ?: errorStr ?: "Manual user verification required."
            BrowserAgentStatus.AWAITING_CONFIRMATION -> parsedForm?.warning
                ?: "Form filled safely without submitting. Please review and confirm submission."
            BrowserAgentStatus.FAILED -> errorStr ?: failedBackendMessage(language, "Execution failed")
            else -> ""
        }

        return RemoteBrowserTaskResponse(
            status = mappedStatus,
            backendTaskId = taskId,
            backendStatusRaw = rawStatus,
            progressPercent = progress,
            currentStep = currentStep,
            completedSteps = completedSteps,
            pendingSteps = pendingSteps,
            failedSteps = failedSteps,
            currentUrl = currentUrl,
            pageTitle = pageTitle,
            headings = headings,
            paragraphs = paragraphs,
            results = combinedItems,
            youtubeVideos = ytVideos,
            sourceUrls = sourceUrls,
            screenshotBase64 = screenshotBase64.ifBlank { (formObj["screenshotBase64"] as? String).orEmpty() },
            formPreview = parsedForm,
            safeHandoffUrl = currentUrl.ifBlank { fallbackUrl },
            honestNotice = notice,
            errorDetail = errorStr ?: barrierReason
        )
    }

    private fun extractErrorMessage(raw: String): String {
        if (raw.isBlank()) return "Empty error response"
        return runCatching {
            val m = parseJsonObject(raw)
            (m["error"] as? String) ?: raw.take(240)
        }.getOrElse { raw.take(240) }
    }

    private fun buildFallbackSearchUrl(request: RemoteBrowserRequest): String {
        val q = URLEncoder.encode(request.query ?: request.command, "UTF-8")
        return if (request.action == RemoteBrowserAction.YOUTUBE_AUTOMATION) {
            "https://www.youtube.com/results?search_query=$q"
        } else {
            "https://www.google.com/search?q=$q"
        }
    }

    private fun encodePathSegment(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    private fun unconfiguredBackendMessage(language: AppLanguage): String = when (language) {
        AppLanguage.HINDI ->
            "ईमानदार स्थिति: Cloud Browser Backend URL अभी Settings में सेट नहीं है। असली Playwright वेब ऑटोमेशन के लिए Settings में अपना Backend URL डालें, या फ़ोन के ब्राउज़र में खोलने की अनुमति दें।"
        AppLanguage.HINGLISH ->
            "Honest status: Cloud Browser Backend URL abhi Settings mein set nahi hai. Real Playwright automation ke liye Settings mein Backend URL daalein, ya phone browser mein kholein."
        AppLanguage.ENGLISH ->
            "Honest status: Cloud Browser Backend URL is not set in Settings yet. Add your deployed Playwright Backend URL in Settings for cloud automation, or approve opening in your phone browser."
    }

    private fun authRequiredMessage(language: AppLanguage): String = when (language) {
        AppLanguage.HINDI ->
            "सुरक्षा जांच: Cloud Browser Backend और Firestore उपयोग करने के लिए पहले Settings में 'Sign in with Google' करें।"
        AppLanguage.HINGLISH ->
            "Security check: Cloud Browser Backend aur Firestore use karne ke liye pehle Settings mein 'Sign in with Google' karein."
        AppLanguage.ENGLISH ->
            "Security check: Please Sign in with Google in Settings before running authenticated Cloud Browser tasks."
    }

    private fun failedBackendMessage(language: AppLanguage, detail: String): String = when (language) {
        AppLanguage.HINDI -> "Cloud Browser Backend से कनेक्ट नहीं हो सका: $detail"
        AppLanguage.HINGLISH -> "Cloud Browser Backend se connect nahi ho saka: $detail"
        AppLanguage.ENGLISH -> "Could not complete Cloud Browser task: $detail"
    }

    private fun wakeStatusMessage(
        language: AppLanguage,
        attempt: Int,
        maxAttempts: Int,
        reason: String
    ): String = when (language) {
        AppLanguage.HINDI ->
            "Cloud Browser सर्वर जाग रहा है (कोशिश $attempt/$maxAttempts)… कृपया प्रतीक्षा करें ($reason)"
        AppLanguage.HINGLISH ->
            "Cloud Browser server wake up ho raha hai (attempt $attempt/$maxAttempts)… thoda wait karein ($reason)"
        AppLanguage.ENGLISH ->
            "Waking Cloud Browser server (attempt $attempt/$maxAttempts)… $reason"
    }

    private fun wakeTimeoutDetail(language: AppLanguage, detail: String): String = when (language) {
        AppLanguage.HINDI ->
            "Cloud Browser सर्वर अभी भी सो रहा है या शुरू हो रहा है ($detail)। थोड़ी देर बाद फिर कोशिश करें।"
        AppLanguage.HINGLISH ->
            "Cloud Browser server abhi wake up nahi ho paya ($detail). Thodi der baad Retry dabayein."
        AppLanguage.ENGLISH ->
            "Cloud Browser server did not finish waking up ($detail). Please wait a moment and retry."
    }

    private data class HealthProbeOutcome(
        val result: BackendHealthResult,
        val transientFailure: Boolean
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val TRANSIENT_WAKE_HTTP_CODES = setOf(502, 503, 504)
        val DEFAULT_WAKE_BACKOFF_MS = listOf(2_000L, 4_000L, 8_000L, 12_000L)

        fun isBootingHtmlPage(contentType: String?, bodyStr: String): Boolean {
            val trimmed = bodyStr.trimStart().lowercase()
            val ct = contentType?.lowercase().orEmpty()
            if (trimmed.startsWith("<!doctype") || trimmed.startsWith("<html")) return true
            if (ct.contains("text/html") && !trimmed.startsWith("{")) return true
            return false
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(55, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return null
            if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return null
            return trimmed
        }

        fun parseJsonObject(raw: String): Map<String, Any?> =
            GeminiAiBrainProvider.parseJsonObjectForSharedUse(raw)

        private fun asObjectMap(value: Any?): Map<String, Any?> {
            @Suppress("UNCHECKED_CAST")
            return (value as? Map<String, Any?>) ?: emptyMap()
        }

        private fun asStringList(value: Any?): List<String> =
            (value as? List<*>)?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } } ?: emptyList()

        private fun encodeJsonValue(value: Any?): String = when (value) {
            null -> "null"
            is Boolean -> value.toString()
            is Number -> value.toString()
            is String -> buildString {
                append('"')
                for (c in value) {
                    when (c) {
                        '"' -> append("\\\"")
                        '\\' -> append("\\\\")
                        '\b' -> append("\\b")
                        '\u000C' -> append("\\f")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> append(c)
                    }
                }
                append('"')
            }
            is Map<*, *> -> value.entries.joinToString(prefix = "{", postfix = "}") { (k, v) ->
                "${encodeJsonValue(k.toString())}:${encodeJsonValue(v)}"
            }
            is Iterable<*> -> value.joinToString(prefix = "[", postfix = "]") { encodeJsonValue(it) }
            else -> encodeJsonValue(value.toString())
        }
    }
}
