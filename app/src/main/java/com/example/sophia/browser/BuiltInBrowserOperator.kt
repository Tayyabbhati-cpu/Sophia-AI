package com.example.sophia.browser

import com.example.sophia.ai.AiBrainResult
import com.example.sophia.ai.SophiaAiProvider
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.BrowserResultItem
import com.example.sophia.model.FormSubmissionPreview
import com.example.sophia.model.InspectedPageContext
import com.example.sophia.model.SophiaSettings
import com.example.sophia.model.TaskStatus
import java.net.URLEncoder
import kotlinx.coroutines.delay

data class LocalBrowserOutcome(
    val resultStatus: TaskStatus,
    val replyMessage: String,
    val currentUrl: String = "",
    val pageTitle: String = "",
    val headings: List<String> = emptyList(),
    val results: List<BrowserResultItem> = emptyList(),
    val formPreview: FormSubmissionPreview? = null,
    val barrierDetected: Boolean = false,
    val evidence: String = "Executed in Built-in WebView Browser"
)

/**
 * ₹0 AI Browser Operator driving the live local Android WebView via BuiltInBrowserManager
 * and synthesizing page content with Gemini AI (Firebase AI Logic).
 */
class BuiltInBrowserOperator(
    private val browserManager: BuiltInBrowserManager,
    private val aiProvider: SophiaAiProvider
) {

    suspend fun execute(
        actionType: ActionType,
        payload: String,
        userGoal: String,
        settings: SophiaSettings,
        language: AppLanguage,
        extraClickText: String? = null
    ): LocalBrowserOutcome {
        return when (actionType) {
            ActionType.BROWSER_OPEN_WEBSITE -> {
                val safeUrl = browserManager.openUrlInActiveTab(payload)
                if (safeUrl == null) {
                    return LocalBrowserOutcome(
                        resultStatus = TaskStatus.FAILED,
                        replyMessage = localize(
                            language,
                            "यह URL असुरक्षित या अमान्य है, इसलिए इसे खोला नहीं गया।",
                            "Yeh URL unsafe ya invalid hai, isliye block kiya gaya.",
                            "Blocked unsafe or invalid URL scheme."
                        ),
                        evidence = "Unsafe URL scheme rejected"
                    )
                }
                delay(1_100L)
                val inspected = browserManager.inspectActiveTab()
                val tab = browserManager.activeTab
                val title = inspected?.title?.ifBlank { tab.title } ?: tab.title
                val summary = if (inspected != null && inspected.summaryText.isNotBlank()) {
                    localize(
                        language,
                        "Built-in Browser में \"$title\" खोल दिया है। आप कह सकते हैं: 'इस पेज का सारांश बताओ' या 'नीचे स्क्रॉल करो'।",
                        "Built-in Browser mein \"$title\" khol diya hai. Aap bol sakte hain: 'Is page ka summary batao' ya 'Scroll down'.",
                        "Opened \"$title\" in Built-in Browser! You can ask me to summarize this page or scroll."
                    )
                } else {
                    localize(
                        language,
                        "Built-in Browser में $safeUrl लोड हो रहा है।",
                        "Built-in Browser mein $safeUrl load ho raha hai.",
                        "Loading $safeUrl in Built-in Browser."
                    )
                }
                LocalBrowserOutcome(
                    resultStatus = if (inspected?.hasLevel3Barrier == true) TaskStatus.NEEDS_USER else TaskStatus.COMPLETED,
                    replyMessage = if (inspected?.hasLevel3Barrier == true) {
                        appendBarrierNote(summary, language)
                    } else summary,
                    currentUrl = tab.url,
                    pageTitle = title,
                    headings = inspected?.headings.orEmpty(),
                    barrierDetected = inspected?.hasLevel3Barrier == true,
                    evidence = "Opened in Built-in WebView: $safeUrl"
                )
            }

            ActionType.BROWSER_CONTROL -> executeControl(payload, extraClickText, language)

            ActionType.BROWSER_SWITCH_TAB -> {
                val switched = browserManager.switchTabByQuery(payload)
                val tab = browserManager.activeTab
                LocalBrowserOutcome(
                    resultStatus = if (switched) TaskStatus.COMPLETED else TaskStatus.NEEDS_USER,
                    replyMessage = if (switched) {
                        localize(
                            language,
                            "टैब बदलकर \"${tab.title}\" पर आ गई हूँ।",
                            "Tab switch karke \"${tab.title}\" par aa gayi hoon.",
                            "Switched to tab \"${tab.title}\"."
                        )
                    } else {
                        localize(
                            language,
                            "\"$payload\" नाम का कोई खुला टैब नहीं मिला। अभी ${browserManager.tabs.value.size} टैब खुले हैं।",
                            "\"$payload\" naam ka koi open tab nahi mila. Abhi ${browserManager.tabs.value.size} tabs khule hain.",
                            "Couldn't find an open tab matching \"$payload\"."
                        )
                    },
                    currentUrl = tab.url,
                    pageTitle = tab.title,
                    evidence = "Tab switch attempt ($payload) -> $switched"
                )
            }

            ActionType.BROWSER_TOGGLE_PRIVATE -> {
                val tab = browserManager.togglePrivateOnActiveTab()
                LocalBrowserOutcome(
                    resultStatus = TaskStatus.COMPLETED,
                    replyMessage = localize(
                        language,
                        "नया प्राइवेट टैब खोल दिया है — इस टैब की ब्राउज़िंग हिस्ट्री और कुकीज़ सेव नहीं होंगी।",
                        "Naya Private Tab khol diya hai — is tab ki history aur cookies save nahi hongi.",
                        "Opened a new Private Tab — history and cookies will not be saved."
                    ),
                    currentUrl = tab.url,
                    pageTitle = tab.title,
                    evidence = "Private tab opened (${tab.id})"
                )
            }

            ActionType.BROWSER_TOGGLE_DESKTOP -> {
                val isDesktop = browserManager.toggleDesktopMode()
                val tab = browserManager.activeTab
                LocalBrowserOutcome(
                    resultStatus = TaskStatus.COMPLETED,
                    replyMessage = localize(
                        language,
                        if (isDesktop) "डेस्कटॉप साइट व्यू चालू कर दिया गया।" else "मोबाइल साइट व्यू चालू कर दिया गया।",
                        if (isDesktop) "Desktop Site view on kar diya gaya." else "Mobile Site view on kar diya gaya.",
                        if (isDesktop) "Desktop Site mode enabled." else "Switched back to Mobile Site view."
                    ),
                    currentUrl = tab.url,
                    pageTitle = tab.title,
                    evidence = "Desktop mode=$isDesktop"
                )
            }

            ActionType.BROWSER_CLICK_ELEMENT -> {
                val outcome = browserManager.clickElementInActiveTab(payload)
                val tab = browserManager.activeTab
                when {
                    outcome.startsWith("BLOCKED_SENSITIVE:") -> {
                        val lbl = outcome.removePrefix("BLOCKED_SENSITIVE:")
                        LocalBrowserOutcome(
                            resultStatus = TaskStatus.NEEDS_USER,
                            replyMessage = localize(
                                language,
                                "सुरक्षा नियम: \"$lbl\" एक संवेदनशील/पेमेंट या सबमिट बटन है, इसलिए कृपया इसे स्वयं टैप करें।",
                                "Safety rule: \"$lbl\" ek sensitive/payment ya submit button hai, isliye kripya khud tap karein.",
                                "Safety check: \"$lbl\" looks like a payment or submit action, so please tap it yourself."
                            ),
                            currentUrl = tab.url,
                            pageTitle = tab.title,
                            barrierDetected = true,
                            evidence = "Blocked auto-click on sensitive control: $lbl"
                        )
                    }
                    outcome.startsWith("CLICKED:") -> {
                        val lbl = outcome.removePrefix("CLICKED:")
                        LocalBrowserOutcome(
                            resultStatus = TaskStatus.COMPLETED,
                            replyMessage = localize(
                                language,
                                "ब्राउज़र में \"$lbl\" पर क्लिक कर दिया है।",
                                "Browser mein \"$lbl\" par click kar diya hai.",
                                "Clicked \"$lbl\" on the page."
                            ),
                            currentUrl = tab.url,
                            pageTitle = tab.title,
                            evidence = "Clicked safe DOM element: $lbl"
                        )
                    }
                    else -> LocalBrowserOutcome(
                        resultStatus = TaskStatus.NEEDS_USER,
                        replyMessage = localize(
                            language,
                            "इस पेज पर \"$payload\" बटन या लिंक नहीं मिला। आप सीधे पेज पर टैप कर सकते हैं।",
                            "Is page par \"$payload\" button ya link nahi mila. Aap directly page par tap kar sakte hain.",
                            "Couldn't find a visible link or button matching \"$payload\" on this page."
                        ),
                        currentUrl = tab.url,
                        pageTitle = tab.title,
                        evidence = "DOM element not found: $payload"
                    )
                }
            }

            ActionType.BROWSER_READ_PAGE,
            ActionType.BROWSER_SUMMARIZE_PAGE -> {
                if (payload.startsWith("http")) {
                    browserManager.openUrlInActiveTab(payload)
                    delay(1_200L)
                }
                val inspected = browserManager.inspectActiveTab()
                val tab = browserManager.activeTab
                if (inspected == null || (inspected.summaryText.isBlank() && inspected.headings.isEmpty())) {
                    return LocalBrowserOutcome(
                        resultStatus = TaskStatus.NEEDS_USER,
                        replyMessage = localize(
                            language,
                            "इस पेज की टेक्स्ट सामग्री अभी लोड हो रही है या पढ़ी नहीं जा सकी (${tab.url})। कृपया पेज पूरा लोड होने दें।",
                            "Is page ka text abhi load ho raha hai ya read nahi ho saka (${tab.url}).",
                            "Could not extract readable text from ${tab.url} yet. Make sure the page finished loading."
                        ),
                        currentUrl = tab.url,
                        pageTitle = tab.title,
                        evidence = "Empty DOM inspection on ${tab.url}"
                    )
                }

                val summary = if (actionType == ActionType.BROWSER_SUMMARIZE_PAGE && settings.aiBrainEnabled) {
                    val block = buildString {
                        appendLine("Title: ${inspected.title}")
                        appendLine("URL: ${inspected.url}")
                        if (inspected.headings.isNotEmpty()) {
                            appendLine("Headings: ${inspected.headings.joinToString(" | ")}")
                        }
                        appendLine("Content: ${inspected.summaryText}")
                    }
                    aiProvider.summarizeBrowserContent(
                        topic = userGoal,
                        extractedSourceBlocks = listOf(block),
                        compareMode = false,
                        preferredLanguage = language,
                        modelId = settings.selectedModelId
                    ).getOrElse { "" }
                } else ""

                val deterministic = buildReadableSummary(inspected, language)
                val finalMsg = summary.ifBlank { deterministic }.let { msg ->
                    if (inspected.hasLevel3Barrier) appendBarrierNote(msg, language) else msg
                }

                LocalBrowserOutcome(
                    resultStatus = TaskStatus.COMPLETED,
                    replyMessage = finalMsg,
                    currentUrl = inspected.url.ifBlank { tab.url },
                    pageTitle = inspected.title.ifBlank { tab.title },
                    headings = inspected.headings,
                    barrierDetected = inspected.hasLevel3Barrier,
                    evidence = "Inspected Built-in WebView page (${inspected.headings.size} headings)"
                )
            }

            ActionType.BROWSER_RESEARCH,
            ActionType.BROWSER_COMPARE_PAGES,
            ActionType.BROWSER_YOUTUBE_AUTOMATION -> {
                val query = payload.ifBlank { userGoal }
                val targetUrl = if (actionType == ActionType.BROWSER_YOUTUBE_AUTOMATION) {
                    "https://m.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}"
                } else {
                    "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
                }
                browserManager.openUrlInActiveTab(targetUrl)
                delay(1_400L)
                val inspected = browserManager.inspectActiveTab()
                val tab = browserManager.activeTab

                val sourceBlock = buildString {
                    appendLine("Query: $query")
                    appendLine("Live Page URL: ${inspected?.url?.ifBlank { targetUrl } ?: targetUrl}")
                    if (!inspected?.title.isNullOrBlank()) appendLine("Title: ${inspected?.title}")
                    if (!inspected?.headings.isNullOrEmpty()) {
                        appendLine("Headings: ${inspected?.headings?.joinToString(" | ")}")
                    }
                    if (!inspected?.summaryText.isNullOrBlank()) {
                        appendLine("Visible Page Excerpt: ${inspected?.summaryText?.take(1800)}")
                    }
                }

                var finalReply = ""
                if (settings.aiBrainEnabled) {
                    val aiSum = aiProvider.summarizeBrowserContent(
                        topic = query,
                        extractedSourceBlocks = listOf(sourceBlock),
                        compareMode = actionType == ActionType.BROWSER_COMPARE_PAGES,
                        preferredLanguage = language,
                        modelId = settings.selectedModelId
                    )
                    finalReply = aiSum.getOrElse { "" }
                    if (finalReply.isBlank()) {
                        val fallbackRes = aiProvider.processCommand(
                            userMessage = userGoal,
                            recentHistory = emptyList(),
                            preferredLanguage = language,
                            modelId = settings.selectedModelId,
                            browserContext = inspected
                        )
                        if (fallbackRes is AiBrainResult.Success) {
                            finalReply = fallbackRes.response.replyText
                        }
                    }
                }
                if (finalReply.isBlank()) {
                    finalReply = localize(
                        language,
                        "Built-in Browser में \"$query\" खोल दिया है! ऊपर के ब्राउज़र में लाइव परिणाम देख सकते हैं।",
                        "Built-in Browser mein \"$query\" khol diya hai! Upar browser mein live results dekh sakte hain.",
                        "Opened \"$query\" inside the Built-in Browser! You can inspect the live results directly in the Browser tab."
                    )
                }
                LocalBrowserOutcome(
                    resultStatus = TaskStatus.COMPLETED,
                    replyMessage = finalReply,
                    currentUrl = tab.url,
                    pageTitle = inspected?.title?.ifBlank { tab.title } ?: tab.title,
                    headings = inspected?.headings.orEmpty(),
                    results = inspected?.interactiveItems
                        ?.filter { it.href.startsWith("http") }
                        ?.take(5)
                        ?.mapIndexed { idx, el ->
                            BrowserResultItem(
                                rank = idx + 1,
                                title = el.text,
                                source = "WebView",
                                url = el.href
                            )
                        }.orEmpty(),
                    barrierDetected = inspected?.hasLevel3Barrier == true,
                    evidence = "Live WebView research + Gemini synthesis on $targetUrl"
                )
            }

            ActionType.BROWSER_FORM_FILL_PREVIEW,
            ActionType.BROWSER_FILL_FORM_WEBVIEW -> {
                if (payload.startsWith("http")) {
                    browserManager.openUrlInActiveTab(payload)
                    delay(1_200L)
                }
                val inspected = browserManager.inspectActiveTab()
                val tab = browserManager.activeTab
                if (inspected?.hasLevel3Barrier == true) {
                    return LocalBrowserOutcome(
                        resultStatus = TaskStatus.NEEDS_USER,
                        replyMessage = localize(
                            language,
                            "सुरक्षा चेतावनी (Level 3): इस पेज पर पासवर्ड, OTP, CAPTCHA या पेमेंट फ़ील्ड मौजूद है। आपकी सुरक्षा के लिए सोफ़िया इसे ऑटो-फ़िल नहीं करेगी — कृपया इसे स्वयं भरें।",
                            "Security alert (Level 3): Is page par password, OTP, CAPTCHA ya payment field hai. Sophia isko auto-fill nahi karegi — kripya khud fill karein.",
                            "Security notice (Level 3): Password, OTP, CAPTCHA, or payment fields detected. Please complete sensitive fields manually."
                        ),
                        currentUrl = tab.url,
                        pageTitle = tab.title,
                        barrierDetected = true,
                        evidence = "Level 3 sensitive form barrier stopped auto-fill"
                    )
                }
                val safeFields = inspected?.formFields?.filter { !it.isSensitive }.orEmpty()
                val preview = FormSubmissionPreview(
                    backendTaskId = "webview_local_${tab.id}",
                    pageUrl = tab.url,
                    pageTitle = tab.title,
                    filledFields = safeFields.map {
                        com.example.sophia.model.FormFieldPreview(
                            field = it.label.ifBlank { it.name },
                            valuePreview = it.valuePreview.ifBlank { "(ready to edit)" },
                            filled = it.valuePreview.isNotBlank()
                        )
                    },
                    missingRequiredFields = safeFields.filter { it.required && it.valuePreview.isBlank() }
                        .map { it.label.ifBlank { it.name } },
                    submitButtons = listOf("Manual Tap in Browser Recommended"),
                    warning = localize(
                        language,
                        "गैर-संवेदनशील फॉर्म फ़ील्ड्स का प्रीव्यू तैयार है। बिना आपकी अनुमति के कोई फॉर्म सबमिट नहीं होगा।",
                        "Non-sensitive form fields ka preview ready hai. Aapki permission ke bina submit nahi hoga.",
                        "Non-sensitive form preview ready. Nothing is submitted automatically."
                    )
                )
                LocalBrowserOutcome(
                    resultStatus = TaskStatus.AWAITING_APPROVAL,
                    replyMessage = preview.warning,
                    currentUrl = tab.url,
                    pageTitle = tab.title,
                    formPreview = preview,
                    evidence = "Inspected ${safeFields.size} safe form fields in Built-in WebView"
                )
            }

            else -> LocalBrowserOutcome(
                resultStatus = TaskStatus.COMPLETED,
                replyMessage = "",
                currentUrl = browserManager.activeTab.url,
                pageTitle = browserManager.activeTab.title
            )
        }
    }

    private suspend fun executeControl(
        controlAction: String,
        extraClickText: String?,
        language: AppLanguage
    ): LocalBrowserOutcome {
        val cmd = controlAction.trim().uppercase()
        val tab = browserManager.activeTab
        val msg = when (cmd) {
            "BACK" -> {
                val ok = browserManager.goBack()
                if (ok) localize(language, "पिछले पेज पर वापस आ गई हूँ।", "Pichle page par wapas aa gayi hoon.", "Navigated back.")
                else localize(language, "पीछे जाने के लिए कोई पिछला पेज नहीं है।", "Piche jaane ke liye koi history nahi hai.", "Already at the first page in this tab.")
            }
            "FORWARD" -> {
                val ok = browserManager.goForward()
                if (ok) localize(language, "अगले पेज पर जा रही हूँ।", "Agle page par ja rahi hoon.", "Navigated forward.")
                else localize(language, "आगे जाने के लिए कोई पेज नहीं है।", "Aage jaane ke liye koi page nahi hai.", "No forward history in this tab.")
            }
            "REFRESH" -> {
                browserManager.refresh()
                localize(language, "पेज रिफ्रेश कर रही हूँ।", "Page refresh kar rahi hoon.", "Refreshing page.")
            }
            "SCROLL_DOWN" -> {
                browserManager.scrollDown()
                localize(language, "पेज नीचे स्क्रॉल किया।", "Page neeche scroll kiya.", "Scrolled down.")
            }
            "SCROLL_UP" -> {
                browserManager.scrollUp()
                localize(language, "पेज ऊपर स्क्रॉल किया।", "Page upar scroll kiya.", "Scrolled up.")
            }
            "NEW_TAB" -> {
                val created = browserManager.newTab()
                return LocalBrowserOutcome(
                    resultStatus = TaskStatus.COMPLETED,
                    replyMessage = localize(language, "नया ब्राउज़र टैब खोल दिया है।", "Naya browser tab khol diya hai.", "Opened a new browser tab."),
                    currentUrl = created.url,
                    pageTitle = created.title,
                    evidence = "Opened new tab ${created.id}"
                )
            }
            "CLOSE_TAB" -> {
                browserManager.closeTab(tab.id)
                val nowTab = browserManager.activeTab
                return LocalBrowserOutcome(
                    resultStatus = TaskStatus.COMPLETED,
                    replyMessage = localize(language, "टैब बंद कर दिया है।", "Tab band kar diya hai.", "Closed current tab."),
                    currentUrl = nowTab.url,
                    pageTitle = nowTab.title,
                    evidence = "Closed tab ${tab.id}"
                )
            }
            "CLICK_TEXT" -> {
                return execute(
                    actionType = ActionType.BROWSER_CLICK_ELEMENT,
                    payload = extraClickText.orEmpty(),
                    userGoal = "Click $extraClickText",
                    settings = SophiaSettings(),
                    language = language
                )
            }
            else -> {
                browserManager.refresh()
                localize(language, "ब्राउज़र अपडेट किया गया।", "Browser update kiya gaya.", "Updated browser view.")
            }
        }
        return LocalBrowserOutcome(
            resultStatus = TaskStatus.COMPLETED,
            replyMessage = msg,
            currentUrl = browserManager.activeTab.url,
            pageTitle = browserManager.activeTab.title,
            evidence = "Built-in Browser control $cmd executed"
        )
    }

    private fun buildReadableSummary(ctx: InspectedPageContext, language: AppLanguage): String {
        val h = ctx.headings.take(4).joinToString("\n• ")
        val excerpt = ctx.summaryText.take(360)
        return buildString {
            if (ctx.title.isNotBlank()) appendLine(ctx.title)
            if (h.isNotBlank()) {
                appendLine(
                    when (language) {
                        AppLanguage.HINDI -> "मुख्य शीर्षक:\n• $h"
                        AppLanguage.HINGLISH -> "Main headings:\n• $h"
                        AppLanguage.ENGLISH -> "Key headings:\n• $h"
                    }
                )
            }
            if (excerpt.isNotBlank()) {
                append(excerpt)
                if (ctx.summaryText.length > 360) append("…")
            }
        }.trim()
    }

    private fun appendBarrierNote(base: String, language: AppLanguage): String {
        val note = localize(
            language,
            "\n\n⚠️ सुरक्षा नोट: इस पेज पर लॉगिन, पासवर्ड, OTP या पेमेंट सेक्शन दिख रहा है — इन्हें आप स्वयं पूरा करें।",
            "\n\n⚠️ Safety Note: Is page par Login, Password, OTP ya Payment section hai — kripya ise khud complete karein.",
            "\n\n⚠️ Safety Note: This page contains Login, Password, OTP, or Payment elements — please handle those yourself."
        )
        return base + note
    }

    private fun localize(language: AppLanguage, hi: String, hiEn: String, en: String): String =
        when (language) {
            AppLanguage.HINDI -> hi
            AppLanguage.HINGLISH -> hiEn
            AppLanguage.ENGLISH -> en
        }
}
