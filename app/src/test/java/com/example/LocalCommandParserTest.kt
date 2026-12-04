package com.example

import com.example.sophia.agent.LocalCommandParser
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandParserTest {

    @Test
    fun `parses Hindi Wi-Fi settings command without requiring external approval`() {
        val parsed = LocalCommandParser.parse(
            rawCommand = "वाई-फाई सेटिंग्स खोलो",
            language = AppLanguage.HINDI,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.OPEN_WIFI_SETTINGS, parsed.actionType)
        assertFalse(parsed.requiresApproval)
        assertEquals(3, parsed.steps.size)
    }

    @Test
    fun `parses Hey Sophia YouTube and Chrome app launch commands`() {
        val youtube = LocalCommandParser.parse(
            rawCommand = "Hey Sophia, YouTube kholo.",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.OPEN_APP, youtube.actionType)
        assertEquals("youtube", youtube.payload)
        assertFalse(youtube.requiresApproval)

        val chrome = LocalCommandParser.parse(
            rawCommand = "Sophia, Google Chrome kholo.",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.OPEN_APP, chrome.actionType)
        assertEquals("chrome", chrome.payload)
        assertFalse(chrome.requiresApproval)
    }

    @Test
    fun `parses YouTube video search and Google web search commands`() {
        val ytSearch = LocalCommandParser.parse(
            rawCommand = "Sophia, YouTube par lo-fi coding video search karo.",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.SEARCH_YOUTUBE, ytSearch.actionType)
        assertTrue(ytSearch.payload.contains("lo-fi coding", ignoreCase = true))

        val googleSearch = LocalCommandParser.parse(
            rawCommand = "Sophia, Google par Kotlin Compose search karo.",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.WEB_SEARCH, googleSearch.actionType)
        assertTrue(googleSearch.payload.contains("Kotlin Compose", ignoreCase = true))
        assertTrue(googleSearch.requiresApproval)
    }

    @Test
    fun `parses weather settings call confirmation and authorized lock screen`() {
        val weather = LocalCommandParser.parse(
            rawCommand = "Sophia, mujhe weather batao.",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.WEB_SEARCH, weather.actionType)
        assertTrue(weather.requiresApproval)

        val settings = LocalCommandParser.parse(
            rawCommand = "Sophia, phone ki settings kholo.",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.OPEN_SETTINGS, settings.actionType)
        assertFalse(settings.requiresApproval)

        val call = LocalCommandParser.parse(
            rawCommand = "Sophia, call 9876543210",
            language = AppLanguage.ENGLISH,
            confirmBeforeExternal = false
        )
        assertEquals(ActionType.OPEN_DIALER, call.actionType)
        assertEquals("9876543210", call.payload)
        assertTrue(call.requiresApproval)

        val lock = LocalCommandParser.parse(
            rawCommand = "Sophia, lock screen",
            language = AppLanguage.ENGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.LOCK_SCREEN, lock.actionType)
        assertTrue(lock.requiresApproval)
    }

    @Test
    fun `parses Hinglish timer command with extracted minutes`() {
        val parsed = LocalCommandParser.parse(
            rawCommand = "3 minute ka timer lagao",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.SET_TIMER, parsed.actionType)
        assertEquals("180", parsed.payload)
    }

    @Test
    fun `routes browser automation workflow honestly to Phase 3 notice and PDF to Phase 4`() {
        val pdfTask = LocalCommandParser.parse(
            rawCommand = "मेरी PDF फाइल एडिट करो",
            language = AppLanguage.HINDI,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.UNSUPPORTED_PHASE_FEATURE, pdfTask.actionType)
        assertTrue(pdfTask.summaryReply.contains("Phase 4"))

        val newsTask = LocalCommandParser.parse(
            rawCommand = "Google kholo aur aaj ki Top 10 news batao",
            language = AppLanguage.HINGLISH,
            confirmBeforeExternal = true
        )
        assertEquals(ActionType.BROWSER_SEARCH_WORKFLOW, newsTask.actionType)
        assertTrue(newsTask.requiresApproval)
        assertTrue(newsTask.approvalReason.contains("Phase 3"))
    }
}
