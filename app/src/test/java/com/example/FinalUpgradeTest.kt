package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.sophia.agent.LocalCommandParser
import com.example.sophia.ai.GeminiAiBrainProvider
import com.example.sophia.ai.SophiaPersonality
import com.example.sophia.browser.SophiaWebViewJsBridge
import com.example.sophia.data.SophiaRepository
import com.example.sophia.data.local.SettingsDataStore
import com.example.sophia.data.local.SophiaDatabase
import com.example.sophia.data.local.TaskEntity
import com.example.sophia.gmail.SophiaGmailClient
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.InspectedPageContext
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.PermissionLevel
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.TaskStatus
import com.example.sophia.voice.SophiaVoiceManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinalUpgradeTest {

    @Test
    fun `sanitizeBrowserUrlOrSearch blocks dangerous schemes and resolves domains and searches`() {
        assertNull(SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("javascript:alert(1)"))
        assertNull(SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("file:///etc/passwd"))
        assertNull(SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("content://media/external"))
        assertNull(SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("data:text/html,<script>"))

        assertEquals("https://wikipedia.org", SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("wikipedia.org"))
        assertEquals("https://developer.android.com/guide", SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("https://developer.android.com/guide"))
        assertEquals(
            "https://www.google.com/search?q=android%2016%20features",
            SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch("android 16 features")
        )
    }

    @Test
    fun `parseInspectedPageJson extracts headings interactive elements and Level 3 barriers`() {
        val rawJson = """
            "{\"url\":\"https://example.com/login\",\"title\":\"Sign In Checkout\",\"headings\":[\"Account Login\"],\"summaryText\":\"Please enter your password and OTP code.\",\"interactiveItems\":[{\"index\":1,\"tag\":\"button\",\"text\":\"Continue\",\"href\":\"\",\"isSensitiveSubmit\":false}],\"formFields\":[{\"name\":\"password\",\"inputType\":\"password\",\"label\":\"Password\",\"valuePreview\":\"\",\"required\":true,\"isSensitive\":true}],\"hasPasswordField\":true,\"hasOtpField\":true,\"hasCaptcha\":false,\"hasPaymentKeyword\":false}"
        """.trimIndent()

        val parsed = SophiaWebViewJsBridge.parseInspectedPageJson("tab_1", rawJson)
        assertNotNull(parsed)
        assertEquals("https://example.com/login", parsed?.url)
        assertEquals(listOf("Account Login"), parsed?.headings)
        assertEquals(1, parsed?.interactiveItems?.size)
        assertEquals("Continue", parsed?.interactiveItems?.first()?.text)
        assertTrue(parsed?.hasPasswordField == true)
        assertTrue(parsed?.hasOtpField == true)
        assertTrue(parsed?.hasLevel3Barrier == true)
    }

    @Test
    fun `extractOtpFromText extracts verification codes safely and ignores non-OTP emails`() {
        assertEquals("482913", SophiaGmailClient.extractOtpFromText("Your Google verification code is 482913"))
        assertEquals("739201", SophiaGmailClient.extractOtpFromText("739201 is your one-time security code for login"))
        assertEquals("9182", SophiaGmailClient.extractOtpFromText("आपका ओटीपी कोड 9182 है।"))
        assertNull(SophiaGmailClient.extractOtpFromText("Monthly newsletter: 25 tips for Kotlin developers in 2026."))
    }

    @Test
    fun `LocalCommandParser routes Dual Operator Phone Browser Gmail and Voice states cleanly`() {
        val wake = LocalCommandParser.parse("Hey Sophia", AppLanguage.HINDI, confirmBeforeExternal = true)
        assertEquals(ActionType.VOICE_WAKE, wake.actionType)

        val standby = LocalCommandParser.parse("Sophia, chup raho standby", AppLanguage.HINGLISH, confirmBeforeExternal = true)
        assertEquals(ActionType.VOICE_STANDBY, standby.actionType)

        val maps = LocalCommandParser.parse("Maps mein India Gate search karo", AppLanguage.HINGLISH, confirmBeforeExternal = false, operatingMode = OperatingMode.PHONE)
        assertEquals(ActionType.SEARCH_MAPS, maps.actionType)
        assertEquals(OperatingMode.PHONE, maps.operatingMode)

        val play = LocalCommandParser.parse("Open Play Store for Spotify", AppLanguage.ENGLISH, confirmBeforeExternal = false)
        assertEquals(ActionType.OPEN_PLAY_STORE, play.actionType)

        val photo = LocalCommandParser.parse("Photo pick karo", AppLanguage.HINGLISH, confirmBeforeExternal = false)
        assertEquals(ActionType.PICK_LOCAL_PHOTO, photo.actionType)

        val notif = LocalCommandParser.parse("Read my notifications", AppLanguage.ENGLISH, confirmBeforeExternal = false)
        assertEquals(ActionType.READ_NOTIFICATIONS, notif.actionType)

        val otp = LocalCommandParser.parse("Check my Gmail OTP", AppLanguage.ENGLISH, confirmBeforeExternal = false)
        assertEquals(ActionType.GMAIL_SEARCH_OTP, otp.actionType)

        val bookmark = LocalCommandParser.parse("Is page ko bookmark karo", AppLanguage.HINGLISH, confirmBeforeExternal = false, operatingMode = OperatingMode.BROWSER)
        assertEquals(ActionType.BROWSER_BOOKMARK_PAGE, bookmark.actionType)
        assertEquals(OperatingMode.BROWSER, bookmark.operatingMode)

        val switchTab = LocalCommandParser.parse("Switch tab to 2", AppLanguage.ENGLISH, confirmBeforeExternal = false)
        assertEquals(ActionType.BROWSER_SWITCH_TAB, switchTab.actionType)

        val clickEl = LocalCommandParser.parse("Click button Login", AppLanguage.ENGLISH, confirmBeforeExternal = false)
        assertEquals(ActionType.BROWSER_CLICK_ELEMENT, clickEl.actionType)
    }

    @Test
    fun `SophiaVoiceManager strips markdown URLs and splits natural speech chunks cleanly`() {
        val cleaned = SophiaVoiceManager.sanitizeForSpeech(
            "जी सर! **यहाँ जानकारी है**: https://example.com/long/url • पहला पॉइंट।"
        )
        assertFalse(cleaned.contains("https://"))
        assertFalse(cleaned.contains("**"))
        assertTrue(cleaned.contains("पहला पॉइंट।"))

        val longText = "नमस्ते सर, आज मौसम बहुत सुहावना है। मैं अभी आपके लिए सभी जरूरी समाचार और वेबसाइट के मुख्य बिंदु निकाल रही हूँ। " +
            "यह प्रक्रिया पूरी तरह सुरक्षित है और आपकी अनुमति के बिना कोई भी फॉर्म सबमिट नहीं होगा।"
        val chunks = SophiaVoiceManager.splitIntoNaturalSpeechChunks(longText)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.isNotBlank() })
    }

    @Test
    fun `SophiaPersonality and GeminiAiBrainProvider enforce operating mode and Level 3 safety`() {
        val prompt = SophiaPersonality.buildSystemPrompt(
            preferredLanguage = AppLanguage.HINDI,
            operatingMode = OperatingMode.BROWSER,
            browserContext = InspectedPageContext(
                tabId = "tab_1",
                url = "https://example.com/pay",
                title = "Payment Page",
                hasPaymentKeyword = true
            ),
            gmailConnected = true
        )
        assertTrue(prompt.contains("Hindi"))
        assertTrue(prompt.contains("BROWSER OPERATOR"))
        assertTrue(prompt.contains("PAYMENT_CHECKOUT"))

        val aiJson = """
            {
              "replyText": "यह पेमेंट पेज है Sir, कृपया कार्ड विवरण स्वयं भरें।",
              "detectedLanguage": "hi",
              "intentType": "BROWSER_AUTOMATION",
              "operatingMode": "BROWSER",
              "permissionLevel": "LEVEL_3_USER_PARTICIPATION",
              "androidAction": "BROWSER_READ_PAGE",
              "actionPayload": "CURRENT",
              "requiresApproval": false,
              "approvalReason": "Payment screen requires user takeover",
              "planSteps": ["Inspect webpage", "Hand over to user"],
              "avatarMood": "THINKING"
            }
        """.trimIndent()

        val parsed = GeminiAiBrainProvider.parseStructuredResponse(aiJson, AppLanguage.HINDI)
        assertEquals(OperatingMode.BROWSER, parsed.operatingMode)
        assertEquals(PermissionLevel.LEVEL_3_USER_PARTICIPATION, parsed.permissionLevel)
        assertTrue(parsed.requiresApproval) // Level 3 MUST force requiresApproval = true even if model sent false
    }

    @Test
    fun `Room v3 persists browser bookmarks history downloads and recovers interrupted tasks to PAUSED`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SophiaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = SophiaRepository(
                chatDao = db.chatMessageDao(),
                taskDao = db.taskDao(),
                settingsDataStore = SettingsDataStore(context),
                bookmarkDao = db.bookmarkDao(),
                historyDao = db.historyDao(),
                downloadDao = db.downloadDao()
            )

            repo.addBookmark("Kotlin Docs", "https://kotlinlang.org")
            repo.addHistoryEntry("Android Developers", "https://developer.android.com")
            repo.recordDownload("guide.pdf", "https://example.com/guide.pdf", "application/pdf", "Started")

            assertEquals(1, db.bookmarkDao().observeBookmarks().first().size)
            assertEquals(1, db.historyDao().observeHistory().first().size)
            assertEquals(1, db.downloadDao().observeDownloads().first().size)

            val interruptedId = db.taskDao().insertTask(
                TaskEntity.fromDomain(
                    SophiaTask(
                        userGoal = "Interrupted task",
                        status = TaskStatus.RUNNING,
                        operatingMode = OperatingMode.BROWSER
                    )
                )
            )
            val recoveredCount = repo.recoverInterruptedTasks()
            assertEquals(1, recoveredCount)

            val restored = repo.getTask(interruptedId)
            assertEquals(TaskStatus.PAUSED, restored?.status)
            assertTrue(restored?.recoveredFromInterruption == true)
        } finally {
            db.close()
        }
    }
}
