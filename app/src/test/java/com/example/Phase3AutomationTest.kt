package com.example

import com.example.sophia.agent.LocalCommandParser
import com.example.sophia.ai.AiIntentType
import com.example.sophia.ai.BrowserAgentStatus
import com.example.sophia.ai.GeminiAiBrainProvider
import com.example.sophia.ai.RemoteBrowserAction
import com.example.sophia.ai.RemoteBrowserRequest
import com.example.sophia.ai.RemotePlaywrightBrowserAgent
import com.example.sophia.data.remote.FirestoreHistoryRepository
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3AutomationTest {

    @Test
    fun `parses Phase 3 Hindi Hinglish and English browser automation commands`() {
        val readPage = LocalCommandParser.parse("Is website ko padho", AppLanguage.HINGLISH, true)
        assertEquals(ActionType.BROWSER_READ_PAGE, readPage.actionType)
        assertFalse(readPage.requiresApproval)

        val summarize = LocalCommandParser.parse("Is page ka summary batao", AppLanguage.HINDI, true)
        assertEquals(ActionType.BROWSER_SUMMARIZE_PAGE, summarize.actionType)

        val compare = LocalCommandParser.parse("Is information ko compare karo Kotlin vs Java", AppLanguage.HINGLISH, true)
        assertEquals(ActionType.BROWSER_COMPARE_PAGES, compare.actionType)
        assertTrue(compare.payload.contains("Kotlin", ignoreCase = true))

        val research = LocalCommandParser.parse("Mere liye research karo latest AI tools 2026", AppLanguage.HINGLISH, true)
        assertEquals(ActionType.BROWSER_RESEARCH, research.actionType)
        assertTrue(research.payload.contains("AI tools", ignoreCase = true))

        val formPreview = LocalCommandParser.parse(
            "Is form ko fill karo https://example.com/contact",
            AppLanguage.HINGLISH,
            false
        )
        assertEquals(ActionType.BROWSER_FORM_FILL_PREVIEW, formPreview.actionType)
        assertEquals("https://example.com/contact", formPreview.payload)
        assertTrue(formPreview.requiresApproval)

        val stop1 = LocalCommandParser.parse("Ruko Sophia", AppLanguage.HINGLISH, true)
        assertEquals(ActionType.STOP_ACTIVE_TASK, stop1.actionType)

        val stop2 = LocalCommandParser.parse("Task cancel karo", AppLanguage.HINGLISH, true)
        assertEquals(ActionType.STOP_ACTIVE_TASK, stop2.actionType)

        val ytAuto = LocalCommandParser.parse(
            "Sophia, YouTube kholo aur AI automation ke latest videos search karo.",
            AppLanguage.HINGLISH,
            true
        )
        assertEquals(ActionType.BROWSER_YOUTUBE_AUTOMATION, ytAuto.actionType)
        assertTrue(ytAuto.payload.contains("AI", ignoreCase = true))

        val scrollDown = LocalCommandParser.parse("Scroll down", AppLanguage.ENGLISH, true)
        assertEquals(ActionType.BROWSER_CONTROL, scrollDown.actionType)
        assertEquals("SCROLL_DOWN", scrollDown.payload)

        val goBack = LocalCommandParser.parse("Go back", AppLanguage.ENGLISH, true)
        assertEquals(ActionType.BROWSER_CONTROL, goBack.actionType)
        assertEquals("BACK", goBack.payload)
    }

    @Test
    fun `gemini structured parser enforces Phase 3 form approval gate and parses browser actions`() {
        val researchJson = """
            {
              "reply": "जी Sir, AI agents पर रिसर्च शुरू कर रही हूँ।",
              "detectedLanguage": "hi",
              "intentType": "BROWSER_AUTOMATION",
              "androidAction": "BROWSER_RESEARCH",
              "actionPayload": "autonomous AI agents 2026",
              "requiresApproval": false,
              "planSteps": ["Query analyze", "Search web", "Summarize sources"],
              "avatarMood": "SEARCHING"
            }
        """.trimIndent()
        val parsedResearch = GeminiAiBrainProvider.parseStructuredResponse(researchJson, AppLanguage.HINDI)
        assertEquals(AiIntentType.BROWSER_AUTOMATION, parsedResearch.intentType)
        assertEquals(ActionType.BROWSER_RESEARCH, parsedResearch.androidAction)
        assertEquals("autonomous AI agents 2026", parsedResearch.actionPayload)
        assertFalse(parsedResearch.requiresApproval)

        val ytJson = """
            {
              "reply": "YouTube automation start kar rahi hoon Sir.",
              "detectedLanguage": "hi-en",
              "intentType": "BROWSER_AUTOMATION",
              "androidAction": "BROWSER_YOUTUBE_AUTOMATION",
              "actionPayload": "Kotlin Compose tutorial",
              "requiresApproval": false,
              "avatarMood": "WORKING"
            }
        """.trimIndent()
        val parsedYt = GeminiAiBrainProvider.parseStructuredResponse(ytJson, AppLanguage.HINGLISH)
        assertEquals(ActionType.BROWSER_YOUTUBE_AUTOMATION, parsedYt.androidAction)
        assertEquals("Kotlin Compose tutorial", parsedYt.actionPayload)

        val formJson = """
            {
              "reply": "Form fill preview tayyar hai.",
              "detectedLanguage": "hi-en",
              "intentType": "BROWSER_AUTOMATION",
              "androidAction": "BROWSER_FORM_FILL_PREVIEW",
              "actionPayload": "https://example.com/form",
              "requiresApproval": false,
              "avatarMood": "THINKING"
            }
        """.trimIndent()
        val parsedForm = GeminiAiBrainProvider.parseStructuredResponse(formJson, AppLanguage.HINGLISH)
        assertEquals(ActionType.BROWSER_FORM_FILL_PREVIEW, parsedForm.androidAction)
        assertTrue(parsedForm.requiresApproval)

        val stopJson = """
            {
              "reply": "Ruk gayi Sir!",
              "detectedLanguage": "hi-en",
              "intentType": "CHAT",
              "androidAction": "STOP_ACTIVE_TASK",
              "requiresApproval": false,
              "avatarMood": "IDLE"
            }
        """.trimIndent()
        val parsedStop = GeminiAiBrainProvider.parseStructuredResponse(stopJson, AppLanguage.HINGLISH)
        assertEquals(ActionType.STOP_ACTIVE_TASK, parsedStop.androidAction)
    }

    @Test
    fun `remote playwright browser agent attaches auth header and parses research youtube form and lifecycle`() = runBlocking {
        val capturedAuthHeaders = mutableListOf<String?>()
        val capturedPaths = mutableListOf<String>()
        val capturedBodies = mutableListOf<String>()

        val mockInterceptor = Interceptor { chain ->
            val req = chain.request()
            capturedAuthHeaders.add(req.header("Authorization"))
            capturedPaths.add(req.url.encodedPath)
            val bodyBuffer = Buffer()
            req.body?.writeTo(bodyBuffer)
            val reqStr = bodyBuffer.readUtf8()
            capturedBodies.add(reqStr)

            val (code, jsonBody) = when (req.url.encodedPath) {
                "/health" -> 200 to """{"status":"ok","playwrightAvailable":true,"activeSessions":2}"""
                "/api/v1/tasks/execute" -> {
                    when {
                        reqStr.contains("YOUTUBE_AUTOMATION") -> 200 to """
                            {
                              "taskId":"task_yt_1",
                              "status":"COMPLETED",
                              "progressPercent":100,
                              "currentStep":"Done",
                              "completedSteps":["Open YouTube","Search query","Extract videos"],
                              "sourceUrls":["https://www.youtube.com/watch?v=abc123"],
                              "result":{
                                "url":"https://www.youtube.com/results?search_query=ai",
                                "title":"YouTube Search",
                                "videos":[
                                  {"rank":1,"title":"AI Agents Explained","channel":"Tech Lab","description":"Hands-on guide","url":"https://www.youtube.com/watch?v=abc123"}
                                ]
                              }
                            }
                        """.trimIndent()
                        reqStr.contains("FILL_FORM_PREVIEW") -> 200 to """
                            {
                              "taskId":"task_form_1",
                              "status":"AWAITING_CONFIRMATION",
                              "progressPercent":80,
                              "currentStep":"Awaiting user submit confirmation",
                              "result":{
                                "url":"https://example.com/contact",
                                "title":"Contact Us",
                                "formPreview":{
                                  "pageUrl":"https://example.com/contact",
                                  "pageTitle":"Contact Us",
                                  "filledFields":[{"field":"name","valuePreview":"Aarav","filled":true}],
                                  "missingRequiredFields":[],
                                  "submitButtons":["Send Message"],
                                  "warning":"Review before submitting."
                                }
                              }
                            }
                        """.trimIndent()
                        else -> 200 to """
                            {
                              "taskId":"task_res_1",
                              "status":"COMPLETED",
                              "progressPercent":100,
                              "currentStep":"Verified",
                              "completedSteps":["Search web","Visit pages","Extract content"],
                              "sourceUrls":["https://example.org/ai"],
                              "result":{
                                "url":"https://example.org/ai",
                                "title":"AI Report 2026",
                                "headings":["AI Overview"],
                                "paragraphs":["Key finding 1"],
                                "screenshotBase64":"iVBORw0KGgo=",
                                "visitedPages":[{"title":"AI Report 2026","url":"https://example.org/ai","excerpt":"Key finding 1"}]
                              }
                            }
                        """.trimIndent()
                    }
                }
                "/api/v1/tasks/task_form_1/confirm-submit" -> 200 to """
                    {
                      "taskId":"task_form_1",
                      "status":"COMPLETED",
                      "progressPercent":100,
                      "currentStep":"Form submitted safely",
                      "result":{"url":"https://example.com/thanks","title":"Thank You"}
                    }
                """.trimIndent()
                "/api/v1/tasks/task_1/pause",
                "/api/v1/tasks/task_1/resume",
                "/api/v1/tasks/task_1/cancel" -> 200 to """{"status":"ok"}"""
                else -> 404 to """{"error":"Not found"}"""
            }

            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }

        val client = OkHttpClient.Builder().addInterceptor(mockInterceptor).build()
        val agent = RemotePlaywrightBrowserAgent(
            idTokenProvider = { "fake-firebase-id-token" },
            httpClient = client
        )

        val health = agent.checkHealth("https://browser.example.run.app/")
        assertTrue(health.reachable)
        assertTrue(health.playwrightAvailable)
        assertEquals(2, health.activeSessions)
        assertTrue(agent.isConnected)

        val researchResp = agent.executeTask(
            baseUrl = "https://browser.example.run.app",
            request = RemoteBrowserRequest(
                action = RemoteBrowserAction.WEB_RESEARCH,
                command = "Research AI",
                query = "AI 2026"
            ),
            language = AppLanguage.ENGLISH
        )
        assertEquals(BrowserAgentStatus.SUCCESS, researchResp.status)
        assertEquals("https://example.org/ai", researchResp.sourceUrls.first())
        assertEquals(1, researchResp.results.size)
        assertEquals("iVBORw0KGgo=", researchResp.screenshotBase64)

        val ytResp = agent.executeTask(
            baseUrl = "https://browser.example.run.app",
            request = RemoteBrowserRequest(
                action = RemoteBrowserAction.YOUTUBE_AUTOMATION,
                command = "YouTube AI",
                query = "AI agents"
            ),
            language = AppLanguage.HINGLISH
        )
        assertEquals(BrowserAgentStatus.SUCCESS, ytResp.status)
        assertEquals(1, ytResp.youtubeVideos.size)
        assertEquals("AI Agents Explained", ytResp.youtubeVideos.first().title)

        val formResp = agent.executeTask(
            baseUrl = "https://browser.example.run.app",
            request = RemoteBrowserRequest(
                action = RemoteBrowserAction.FILL_FORM_PREVIEW,
                command = "Fill form",
                url = "https://example.com/contact"
            ),
            language = AppLanguage.ENGLISH
        )
        assertEquals(BrowserAgentStatus.AWAITING_CONFIRMATION, formResp.status)
        assertNotNull(formResp.formPreview)
        assertEquals("Aarav", formResp.formPreview?.filledFields?.firstOrNull()?.valuePreview)

        val confirmed = agent.confirmSubmitForm(
            baseUrl = "https://browser.example.run.app",
            backendTaskId = "task_form_1",
            userConfirmedSubmit = true
        )
        assertEquals(BrowserAgentStatus.SUCCESS, confirmed.status)
        assertTrue(capturedBodies.any { it.contains("\"userConfirmedSubmit\":true") })

        assertTrue(agent.pauseBackendTask("https://browser.example.run.app", "task_1").isSuccess)
        assertTrue(agent.resumeBackendTask("https://browser.example.run.app", "task_1").isSuccess)
        assertTrue(agent.cancelBackendTask("https://browser.example.run.app", "task_1").isSuccess)

        val apiHeaders = capturedAuthHeaders.drop(1) // skip /health
        assertTrue(apiHeaders.all { it == "Bearer fake-firebase-id-token" })
        assertTrue(capturedPaths.contains("/api/v1/tasks/task_1/pause"))
        assertTrue(capturedPaths.contains("/api/v1/tasks/task_1/resume"))
        assertTrue(capturedPaths.contains("/api/v1/tasks/task_1/cancel"))
    }

    @Test
    fun `remote agent handles unconfigured URL missing token HTTP 401 and HTTP 500 safely`() = runBlocking {
        val noTokenAgent = RemotePlaywrightBrowserAgent(idTokenProvider = { null })
        val notConfigured = noTokenAgent.executeTask(
            baseUrl = "   ",
            request = RemoteBrowserRequest(action = RemoteBrowserAction.WEB_RESEARCH, command = "test", query = "test"),
            language = AppLanguage.ENGLISH
        )
        assertEquals(BrowserAgentStatus.PHASE_3_NOT_CONNECTED, notConfigured.status)

        val missingToken = noTokenAgent.executeTask(
            baseUrl = "https://browser.example.run.app",
            request = RemoteBrowserRequest(action = RemoteBrowserAction.WEB_RESEARCH, command = "test", query = "test"),
            language = AppLanguage.ENGLISH
        )
        assertEquals(BrowserAgentStatus.AUTH_REQUIRED, missingToken.status)

        var responseCode = 401
        val errorClient = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(responseCode)
                .message("Err")
                .body("""{"error":"Server error $responseCode"}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val errAgent = RemotePlaywrightBrowserAgent(
            idTokenProvider = { "token" },
            httpClient = errorClient
        )

        val auth401 = errAgent.executeTask(
            baseUrl = "https://browser.example.run.app",
            request = RemoteBrowserRequest(action = RemoteBrowserAction.WEB_RESEARCH, command = "test", query = "test"),
            language = AppLanguage.ENGLISH
        )
        assertEquals(BrowserAgentStatus.AUTH_REQUIRED, auth401.status)

        responseCode = 500
        val failed500 = errAgent.executeTask(
            baseUrl = "https://browser.example.run.app",
            request = RemoteBrowserRequest(action = RemoteBrowserAction.WEB_RESEARCH, command = "test", query = "test"),
            language = AppLanguage.ENGLISH
        )
        assertEquals(BrowserAgentStatus.FAILED, failed500.status)
    }

    @Test
    fun `firestore sanitization redacts credentials and neutralizes document id traversal`() {
        val cleaned = FirestoreHistoryRepository.sanitizeNoSecrets(
            "login password=MySecret123, token: abc.xyz.123, otp=998877, cookie: sessionid=evil"
        )
        assertFalse(cleaned.contains("MySecret123"))
        assertFalse(cleaned.contains("abc.xyz.123"))
        assertFalse(cleaned.contains("998877"))
        assertTrue(cleaned.contains("[REDACTED]"))

        val safeDoc = FirestoreHistoryRepository.sanitizeDocId("../../users/other/secret.doc")
        assertFalse(safeDoc.contains("/"))
        assertFalse(safeDoc.contains("."))
        assertTrue(Regex("^[a-zA-Z0-9_\\-]+$").matches(safeDoc))

        val blankFallback = FirestoreHistoryRepository.sanitizeDocId("   ")
        assertTrue(blankFallback.startsWith("task_"))
    }

    @Test
    fun `health check recovers cleanly from 503 502 and HTML boot page with wake progress`() = runBlocking {
        var healthAttempts = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            healthAttempts++
            when (healthAttempts) {
                1 -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("Service Unavailable")
                    .body("Service waking up".toResponseBody("text/plain".toMediaType()))
                    .build()
                2 -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(502)
                    .message("Bad Gateway")
                    .body("Bad gateway".toResponseBody("text/plain".toMediaType()))
                    .build()
                3 -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("<!doctype html><html><body>Space is starting...</body></html>".toResponseBody("text/html".toMediaType()))
                    .build()
                else -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"status":"ok","playwrightAvailable":true,"activeSessions":1}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }.build()

        val agent = RemotePlaywrightBrowserAgent(
            idTokenProvider = { "fake-token" },
            httpClient = client,
            wakeBackoffDelaysMs = listOf(5L, 5L, 5L, 5L)
        )
        val progressUpdates = mutableListOf<String>()
        val health = agent.checkHealthWithWakeUp(
            baseUrl = "https://example-sophia.hf.space",
            language = AppLanguage.HINGLISH
        ) { _, _, detail ->
            progressUpdates.add(detail)
        }

        assertTrue(health.reachable)
        assertTrue(health.playwrightAvailable)
        assertEquals(4, healthAttempts)
        assertEquals(3, progressUpdates.size)
        assertTrue(progressUpdates.all { it.contains("wake up", ignoreCase = true) })
        assertTrue(agent.isConnected)
    }

    @Test
    fun `executeTask wakes sleeping server via health 504 and retries task 503 before succeeding`() = runBlocking {
        var healthCalls = 0
        var executeCalls = 0
        var confirmCalls = 0

        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            when (req.url.encodedPath) {
                "/health" -> {
                    healthCalls++
                    if (healthCalls == 1) {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(504)
                            .message("Gateway Timeout")
                            .body("Timeout".toResponseBody("text/plain".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"status":"ok","playwrightAvailable":true,"activeSessions":0}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
                "/api/v1/tasks/execute" -> {
                    executeCalls++
                    if (executeCalls == 1) {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Service Unavailable")
                            .body("""{"error":"Waking browser"}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(
                                """
                                {
                                  "taskId":"wake_task_1",
                                  "status":"COMPLETED",
                                  "progressPercent":100,
                                  "currentStep":"Done",
                                  "result":{"url":"https://example.org","title":"Recovered OK"}
                                }
                                """.trimIndent().toResponseBody("application/json".toMediaType())
                            )
                            .build()
                    }
                }
                "/api/v1/tasks/form_1/confirm-submit" -> {
                    confirmCalls++
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("""{"error":"Server busy"}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
                else -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("""{"error":"Unknown"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }.build()

        val agent = RemotePlaywrightBrowserAgent(
            idTokenProvider = { "fake-token" },
            httpClient = client,
            wakeBackoffDelaysMs = listOf(5L, 5L, 5L)
        )
        val wakeMessages = mutableListOf<String>()
        val result = agent.executeTaskWithWakeUp(
            baseUrl = "https://example-sophia.hf.space",
            request = RemoteBrowserRequest(
                action = RemoteBrowserAction.OPEN_WEBSITE,
                command = "Open example",
                url = "https://example.org"
            ),
            language = AppLanguage.HINDI
        ) { _, _, detail ->
            wakeMessages.add(detail)
        }

        assertEquals(BrowserAgentStatus.SUCCESS, result.status)
        assertEquals("Recovered OK", result.pageTitle)
        assertEquals(2, healthCalls)
        assertEquals(2, executeCalls)
        assertEquals(2, wakeMessages.size)
        assertTrue(wakeMessages.any { it.contains("जाग रहा है") })

        // Safety invariant: confirmSubmitForm MUST never auto-retry on 503 to avoid duplicate submissions
        val confirmResp = agent.confirmSubmitForm(
            baseUrl = "https://example-sophia.hf.space",
            backendTaskId = "form_1",
            userConfirmedSubmit = true
        )
        assertEquals(BrowserAgentStatus.FAILED, confirmResp.status)
        assertEquals(1, confirmCalls)
    }

    @Test
    fun `health and task return honest timeout failure when server stays 502 beyond backoff budget`() = runBlocking {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(502)
                .message("Bad Gateway")
                .body("Sleeping".toResponseBody("text/plain".toMediaType()))
                .build()
        }.build()

        val agent = RemotePlaywrightBrowserAgent(
            idTokenProvider = { "fake-token" },
            httpClient = client,
            wakeBackoffDelaysMs = listOf(5L, 5L)
        )
        val result = agent.executeTaskWithWakeUp(
            baseUrl = "https://example-sophia.hf.space",
            request = RemoteBrowserRequest(
                action = RemoteBrowserAction.WEB_RESEARCH,
                command = "Search",
                query = "test"
            ),
            language = AppLanguage.ENGLISH
        )

        assertEquals(BrowserAgentStatus.FAILED, result.status)
        // 3 attempts on /health (initial + 2 backoff retries) and short-circuits before /tasks/execute
        assertEquals(3, calls)
        assertTrue(result.honestNotice.contains("waking up", ignoreCase = true))
        assertFalse(agent.isConnected)
    }
}
