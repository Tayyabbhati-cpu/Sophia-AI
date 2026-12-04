package com.example

import com.example.sophia.ai.AiIntentType
import com.example.sophia.ai.GeminiAiBrainProvider
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.AvatarAnimationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiAiBrainParserTest {

    @Test
    fun `parses structured Hindi YouTube open action accurately`() {
        val rawJson = """
            {
              "reply": "जी Sir, अभी YouTube खोल रही हूँ!",
              "detectedLanguage": "hi",
              "intentType": "ANDROID_ACTION",
              "androidAction": "OPEN_APP",
              "actionPayload": "youtube",
              "requiresApproval": false,
              "planSteps": ["Request samjhein", "YouTube app launch karein"],
              "avatarMood": "WORKING"
            }
        """.trimIndent()

        val parsed = GeminiAiBrainProvider.parseStructuredResponse(rawJson, AppLanguage.HINDI)
        assertEquals(AppLanguage.HINDI, parsed.detectedLanguage)
        assertEquals(AiIntentType.ANDROID_ACTION, parsed.intentType)
        assertEquals(ActionType.OPEN_APP, parsed.androidAction)
        assertEquals("youtube", parsed.actionPayload)
        assertEquals(AvatarAnimationState.WORKING, parsed.avatarMood)
        assertEquals(2, parsed.planSteps.size)
    }

    @Test
    fun `rejects non-allowlisted android actions and enforces policy approval gate`() {
        val rawJson = """
            {
              "reply": "Number dial karne se pehle confirm karein.",
              "detectedLanguage": "hi-en",
              "intentType": "ANDROID_ACTION",
              "androidAction": "OPEN_DIALER",
              "actionPayload": "+919876543210",
              "requiresApproval": false,
              "avatarMood": "THINKING"
            }
        """.trimIndent()

        val dialParsed = GeminiAiBrainProvider.parseStructuredResponse(rawJson, AppLanguage.HINDI)
        assertEquals(ActionType.OPEN_DIALER, dialParsed.androidAction)
        assertTrue(dialParsed.requiresApproval)

        val unknownActionJson = """
            {
              "reply": "Hello Sir!",
              "detectedLanguage": "en",
              "intentType": "CHAT",
              "androidAction": "DANGEROUS_SYSTEM_WIPE",
              "requiresApproval": false
            }
        """.trimIndent()

        val blocked = GeminiAiBrainProvider.parseStructuredResponse(unknownActionJson, AppLanguage.ENGLISH)
        assertNull(blocked.androidAction)
        assertEquals(AppLanguage.ENGLISH, blocked.detectedLanguage)
    }
}
