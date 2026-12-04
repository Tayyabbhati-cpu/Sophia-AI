package com.example.sophia.agent

import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.PermissionLevel
import com.example.sophia.model.TaskStep

data class ParsedCommand(
    val actionType: ActionType,
    val payload: String = "",
    val requiresApproval: Boolean = false,
    val approvalReason: String = "",
    val steps: List<TaskStep>,
    val summaryReply: String,
    val isDirectDeviceCommand: Boolean = true,
    val operatingMode: OperatingMode = OperatingMode.AUTO,
    val permissionLevel: PermissionLevel = if (requiresApproval) {
        PermissionLevel.LEVEL_2_CONFIRMATION
    } else {
        PermissionLevel.LEVEL_1_NORMAL
    }
)

/**
 * Local rules-based command parser supporting Phase 1, Phase 2, Phase 3, and Dual Operator (Phone + Built-in Browser).
 * Supports Hindi (default), English, and Hinglish commands including Wake/Standby, Maps, Play Store, Gallery/Photo Picker,
 * Notifications, Accessibility, Gmail OTP read-only lookup, and Built-in WebView Browser actions.
 */
object LocalCommandParser {

    fun parse(
        rawCommand: String,
        language: AppLanguage,
        confirmBeforeExternal: Boolean,
        operatingMode: OperatingMode = OperatingMode.AUTO
    ): ParsedCommand {
        val rawTrimmed = rawCommand.trim()
        val rawLower = rawTrimmed.lowercase()

        // 0a. Standalone Wake / Activation Phrase (no extra task after wake word)
        if (rawLower in setOf(
                "hey sophia", "hi sophia", "ok sophia", "hello sophia",
                "sophia listen", "sophia wake up", "sophia start working",
                "हे सोफ़िया", "हे सोफिया", "सोफ़िया सुनो", "सोफिया सुनो"
            )
        ) {
            return ParsedCommand(
                actionType = ActionType.VOICE_WAKE,
                steps = buildLocalSteps(
                    stepTitle(language, "सोफ़िया सक्रिय हुईं", "Sophia active hui", "Sophia activated"),
                    "sophia_voice_controller"
                ),
                summaryReply = reply(
                    language,
                    "हाँ जी! बताइए, क्या काम करना है? मैं सुन रही हूँ।",
                    "Haan ji! Bataiye, kya kaam karna hai? Main sun rahi hoon.",
                    "Yes! I'm right here listening—what would you like to do?"
                ),
                operatingMode = operatingMode
            )
        }

        // Strip polite wake prefixes like "Hey Sophia,", "Sophia,", "सोफ़िया" when followed by an actual command
        val cleaned = rawTrimmed
            .replace(Regex("^(hey\\s+sophia|hi\\s+sophia|ok\\s+sophia|hello\\s+sophia|sophia|हे\\s+सोफ़िया|हे\\s+सोफिया|सोफ़िया|सोफिया)[,\\s:!-]*", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { rawTrimmed }
        val lower = cleaned.lowercase()

        // 0b. Standby / Pause Listening commands
        if (containsAny(
                lower,
                listOf(
                    "be quiet", "standby", "stand by", "go to sleep", "sleep mode",
                    "chup raho", "shant raho", "abhi chup", "शांत रहो", "चुप रहो", "स्टैंडबाय"
                )
            )
        ) {
            return ParsedCommand(
                actionType = ActionType.VOICE_STANDBY,
                steps = buildLocalSteps(
                    stepTitle(language, "वॉइस स्टैंडबाय चालू करें", "Voice standby mode chalu karein", "Enter voice standby mode"),
                    "sophia_voice_controller"
                ),
                summaryReply = reply(
                    language,
                    "ठीक है, मैं स्टैंडबाय पर जा रही हूँ। जब भी ज़रूरत हो बस 'Hey Sophia' कहिएगा या माइक टैप कीजिएगा।",
                    "Theek hai, main standby par ja rahi hoon. Jab zaroorat ho 'Hey Sophia' boliyega ya mic tap kijiyega.",
                    "Got it, going on standby. Just say 'Hey Sophia' or tap the mic whenever you need me!"
                ),
                operatingMode = operatingMode
            )
        }

        // 1. Language switch commands
        if (containsAny(lower, listOf("english mein", "switch to english", "speak english", "अंग्रेजी में", "इंग्लिश में"))) {
            return ParsedCommand(
                actionType = ActionType.SWITCH_LANGUAGE,
                payload = AppLanguage.ENGLISH.code,
                steps = buildLocalSteps("Switch assistant language to English", "local_settings"),
                summaryReply = "Language switched to English, Sir! I will now listen and respond in English.",
                operatingMode = operatingMode
            )
        }
        if (containsAny(lower, listOf("hinglish mein", "switch to hinglish", "हिंग्लिश में"))) {
            return ParsedCommand(
                actionType = ActionType.SWITCH_LANGUAGE,
                payload = AppLanguage.HINGLISH.code,
                steps = buildLocalSteps("Switch assistant language to Hinglish", "local_settings"),
                summaryReply = "Bilkul Sir! Ab main Hinglish mein baat karungi.",
                operatingMode = operatingMode
            )
        }
        if (containsAny(lower, listOf("hindi mein", "switch to hindi", "speak hindi", "हिंदी में", "हिन्दी में"))) {
            return ParsedCommand(
                actionType = ActionType.SWITCH_LANGUAGE,
                payload = AppLanguage.HINDI.code,
                steps = buildLocalSteps("भाषा को हिन्दी में बदलें", "local_settings"),
                summaryReply = "जी! भाषा हिन्दी पर सेट हो गई है। अब मैं हिन्दी में ही सुनूँगी और बात करूँगी।",
                operatingMode = operatingMode
            )
        }

        // 2. Goodbye detection
        if (containsAny(lower, listOf("goodbye", "bye sophia", "bye", "alvida", "अलविदा", "गुड नाइट", "good night", "मिलते हैं"))) {
            return ParsedCommand(
                actionType = ActionType.GOODBYE_ACTION,
                steps = buildLocalSteps(
                    stepTitle(language, "अलविदा संदेश और एनिमेशन", "Goodbye message aur animation", "Farewell animation"),
                    "sophia_personality"
                ),
                summaryReply = reply(
                    language,
                    "अलविदा! अपना ख्याल रखिएगा, जब भी ज़रूरत हो बस आवाज़ दे दीजिएगा।",
                    "Alvida! Apna khayal rakhiyega, jab bhi zaroorat ho bas bula lijiyega.",
                    "Goodbye! Take care, and just call me whenever you need help."
                ),
                operatingMode = operatingMode
            )
        }

        // 2b. Stop / Cancel Active Task voice commands
        if (containsAny(
                lower,
                listOf(
                    "ruko sophia",
                    "sophia ruko",
                    "stop sophia",
                    "stop working",
                    "cancel task",
                    "task cancel",
                    "task roko",
                    "रोको सोफ़िया",
                    "सोफ़िया रोको",
                    "टास्क बंद",
                    "काम रोको"
                )
            ) || lower == "ruko" || lower == "रोको"
        ) {
            return ParsedCommand(
                actionType = ActionType.STOP_ACTIVE_TASK,
                requiresApproval = false,
                steps = buildLocalSteps(
                    stepTitle(language, "सक्रिय टास्क रोकें", "Active task rokein", "Stop active task"),
                    "sophia_task_controller"
                ),
                summaryReply = reply(
                    language,
                    "ठीक है, मैंने चल रहा काम तुरंत रोक दिया है।",
                    "Theek hai, maine chal raha kaam turant rok diya hai.",
                    "Stopped all active tasks right away."
                ),
                operatingMode = operatingMode
            )
        }

        // 2c. Optional Read-Only Gmail Verification / OTP Check (Ephemeral UI-only)
        if ((containsAny(lower, listOf("gmail", "email", "जीमेल", "ईमेल")) &&
                containsAny(lower, listOf("otp", "verification", "ओटीपी", "सत्यापन"))) ||
            containsAny(
                lower,
                listOf(
                    "gmail otp", "check otp", "find otp", "email otp", "verification code",
                    "check gmail", "gmail verification", "ईमेल कोड", "जीमेल ओटीपी", "ओटीपी चेक", "ओटीपी देखो"
                )
            )
        ) {
            val emailQuery = cleaned.ifBlank { "OTP OR verification OR code" }
            return ParsedCommand(
                actionType = ActionType.GMAIL_SEARCH_OTP,
                payload = emailQuery,
                requiresApproval = false,
                steps = buildLocalSteps(
                    stepTitle(language, "जीमेल से सत्यापन कोड खोजना (केवल रीड-ओनली)", "Gmail se verification code check karna", "Check Gmail read-only for verification notice"),
                    "gmail_readonly_oauth"
                ),
                summaryReply = reply(
                    language,
                    "अभी आपके जीमेल इनबॉक्स में हाल का सत्यापन कोड देख रही हूँ।",
                    "Abhi aapke Gmail inbox mein recent verification code dekh rahi hoon.",
                    "Checking your Gmail read-only inbox for recent verification notices."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 2d. Built-in Browser Tab Switch / Bookmark / Private / Desktop / Click controls
        if (containsAny(lower, listOf("switch tab", "open tab ", "tab badlo", "टैब बदलो", "दूसरा टैब"))) {
            val query = cleaned.replace(Regex("(switch\\s*tab|open\\s*tab|tab\\s*badlo|टैब\\s*बदलो)", RegexOption.IGNORE_CASE), "").trim()
            return ParsedCommand(
                actionType = ActionType.BROWSER_SWITCH_TAB,
                payload = query,
                steps = buildLocalSteps(
                    stepTitle(language, "ब्राउज़र टैब बदलना", "Browser tab switch karna", "Switch Built-in Browser tab"),
                    "built_in_browser"
                ),
                summaryReply = reply(language, "ब्राउज़र टैब बदल रही हूँ।", "Browser tab switch kar rahi hoon.", "Switching browser tab."),
                operatingMode = OperatingMode.BROWSER
            )
        }
        if (containsAny(lower, listOf("bookmark this", "bookmark page", "bookmark karo", "add bookmark", "बुकमार्क"))) {
            return ParsedCommand(
                actionType = ActionType.BROWSER_BOOKMARK_PAGE,
                steps = buildLocalSteps(
                    stepTitle(language, "वर्तमान पेज बुकमार्क करना", "Current page bookmark karna", "Bookmark active browser page"),
                    "built_in_browser"
                ),
                summaryReply = reply(language, "इस पेज को बुकमार्क में सेव कर रही हूँ!", "Is page ko bookmark mein save kar rahi hoon!", "Saving this page to your bookmarks!"),
                operatingMode = OperatingMode.BROWSER
            )
        }
        if (containsAny(lower, listOf("private tab", "private mode", "incognito", "प्राइवेट मोड", "प्राइवेट टैब"))) {
            return ParsedCommand(
                actionType = ActionType.BROWSER_TOGGLE_PRIVATE,
                steps = buildLocalSteps(
                    stepTitle(language, "प्राइवेट ब्राउज़र टैब खोलना", "Private browser tab kholna", "Open Private Browser tab"),
                    "built_in_browser"
                ),
                summaryReply = reply(language, "नया प्राइवेट टैब खोल रही हूँ — इसकी हिस्ट्री सेव नहीं होगी।", "Naya private tab khol rahi hoon — iski history save nahi hogi.", "Opening a private tab with no history saved."),
                operatingMode = OperatingMode.BROWSER
            )
        }
        if (containsAny(lower, listOf("desktop mode", "desktop site", "डेस्कटॉप साइट", "डेस्कटॉप मोड"))) {
            return ParsedCommand(
                actionType = ActionType.BROWSER_TOGGLE_DESKTOP,
                steps = buildLocalSteps(
                    stepTitle(language, "डेस्कटॉप/मोबाइल व्यू बदलना", "Desktop mode toggle karna", "Toggle Desktop Site view"),
                    "built_in_browser"
                ),
                summaryReply = reply(language, "ब्राउज़र का डेस्कटॉप/मोबाइल व्यू बदल रही हूँ।", "Browser ka desktop/mobile view toggle kar rahi hoon.", "Toggling Desktop Site mode."),
                operatingMode = OperatingMode.BROWSER
            )
        }
        if (lower.startsWith("click ") || lower.startsWith("click on ") || lower.startsWith("tap on ") || containsAny(lower, listOf("पर क्लिक", "पर टैप"))) {
            val target = cleaned
                .replace(Regex("^(click\\s*on|click|tap\\s*on)|पर\\s*(क्लिक|टैप)\\s*(करो|करें)?", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { cleaned }
            return ParsedCommand(
                actionType = ActionType.BROWSER_CLICK_ELEMENT,
                payload = target,
                steps = buildLocalSteps(
                    stepTitle(language, "वेबपेज पर \"$target\" क्लिक करना", "Webpage par \"$target\" click karna", "Click \"$target\" in Built-in Browser"),
                    "built_in_browser_dom"
                ),
                summaryReply = reply(language, "ब्राउज़र में \"$target\" पर क्लिक कर रही हूँ।", "Browser mein \"$target\" par click kar rahi hoon.", "Clicking \"$target\" in the browser."),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 2e. Phone Operator: Google Maps Navigation / Search
        if (containsAny(lower, listOf("maps par", "maps mein", "maps pe", "in maps", "on maps", "google maps", "directions to", "navigate to", "मैप्स पर", "मैप्स में", "रास्ता दिखाओ", "नक्शा"))) {
            val mapQuery = cleaned
                .replace(Regex("(google\\s*maps|maps\\s*(par|pe|mein|on|in)?|directions\\s*to|navigate\\s*to|search|khojo|karo|खोजो|मैप्स\\s*(पर|में)|रास्ता\\s*दिखाओ)", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            return ParsedCommand(
                actionType = ActionType.SEARCH_MAPS,
                payload = mapQuery,
                steps = buildLocalSteps(
                    stepTitle(language, "Google Maps खोलना", "Google Maps kholna", "Search on Google Maps"),
                    "android_intent_maps"
                ),
                summaryReply = reply(
                    language,
                    if (mapQuery.isBlank()) "जी, Google Maps खोल रही हूँ।" else "जी, Google Maps पर \"$mapQuery\" दिखा रही हूँ!",
                    if (mapQuery.isBlank()) "Ji, Google Maps khol rahi hoon." else "Ji, Google Maps par \"$mapQuery\" dikha rahi hoon!",
                    if (mapQuery.isBlank()) "Opening Google Maps now!" else "Showing \"$mapQuery\" on Google Maps!"
                ),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 2f. Phone Operator: Play Store Search / Launch
        if (containsAny(lower, listOf("play store", "playstore", "प्ले स्टोर"))) {
            val storeQuery = cleaned
                .replace(Regex("(google\\s*)?(play\\s*store|playstore|प्ले\\s*स्टोर)\\s*(par|pe|mein|on|kholo|open|search|करो|खोलो)?", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            return ParsedCommand(
                actionType = ActionType.OPEN_PLAY_STORE,
                payload = storeQuery,
                steps = buildLocalSteps(
                    stepTitle(language, "Play Store खोलना", "Play Store kholna", "Open Play Store"),
                    "android_intent_playstore"
                ),
                summaryReply = reply(
                    language,
                    if (storeQuery.isBlank()) "जी, Play Store खोल रही हूँ!" else "जी, Play Store पर \"$storeQuery\" खोज रही हूँ!",
                    if (storeQuery.isBlank()) "Ji, Play Store khol rahi hoon!" else "Ji, Play Store par \"$storeQuery\" search kar rahi hoon!",
                    if (storeQuery.isBlank()) "Opening Google Play Store!" else "Searching Play Store for \"$storeQuery\"!"
                ),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 2g. Phone Operator: Zero-Permission Android Photo Picker & Gallery
        if (containsAny(lower, listOf("pick photo", "photo pick", "choose photo", "photo choose", "select photo", "photo select", "photo picker", "photo chuno", "फ़ोटो चुनो", "फोटो चुनो"))) {
            return ParsedCommand(
                actionType = ActionType.PICK_LOCAL_PHOTO,
                payload = cleaned,
                steps = buildLocalSteps(
                    stepTitle(language, "सुरक्षित Photo Picker खोलना", "Safe Photo Picker kholna", "Open Zero-Permission Photo Picker"),
                    "android_photo_picker"
                ),
                summaryReply = reply(
                    language,
                    "जी, बिना किसी स्टोरेज परमिशन के सुरक्षित Photo Picker खोल रही हूँ।",
                    "Ji, bina extra storage permission ke safe Photo Picker khol rahi hoon.",
                    "Opening the privacy-safe Android Photo Picker for you."
                ),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("open gallery", "gallery kholo", "open photos", "photos kholo", "गैलरी खोलो", "फ़ोटो ऐप"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_GALLERY,
                steps = buildLocalSteps(
                    stepTitle(language, "गैलरी / Photos खोलना", "Gallery / Photos kholna", "Open Gallery / Photos"),
                    "android_intent_gallery"
                ),
                summaryReply = reply(language, "जी, आपकी गैलरी खोल रही हूँ।", "Ji, aapki gallery khol rahi hoon.", "Opening your Gallery / Photos app!"),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 2h. Optional Notification Summary & Accessibility Screen Read
        if ((containsAny(lower, listOf("notification", "notifications", "नोटिफिकेशन")) &&
                containsAny(lower, listOf("read", "check", "show", "tell", "padho", "batao", "sunao", "पढ़", "बता", "सुना"))) ||
            containsAny(lower, listOf("read notification", "check notification", "notifications padho", "नोटिफिकेशन पढ़ो", "नोटिफिकेशन बताओ"))
        ) {
            return ParsedCommand(
                actionType = ActionType.READ_NOTIFICATIONS,
                steps = buildLocalSteps(
                    stepTitle(language, "ताज़ा नोटिफिकेशन जांचना", "Recent notifications check karna", "Read recent notifications"),
                    "android_notification_listener"
                ),
                summaryReply = "",
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("read screen", "screen padho", "what is on screen", "स्क्रीन पढ़ो", "स्क्रीन पर क्या"))) {
            return ParsedCommand(
                actionType = ActionType.ACCESSIBILITY_ACTION,
                payload = "READ_SCREEN",
                steps = buildLocalSteps(
                    stepTitle(language, "स्क्रीन सामग्री जांचना", "Screen summary read karna", "Read visible screen summary"),
                    "android_accessibility_helper"
                ),
                summaryReply = "",
                operatingMode = OperatingMode.PHONE
            )
        }

        // 3a. Cloud / Automated YouTube Summarization & Research
        if (containsAny(lower, listOf("youtube", "यूट्यूब")) &&
            containsAny(
                lower,
                listOf(
                    "automate",
                    "automation",
                    "latest videos",
                    "channel search",
                    "summarize",
                    "summary",
                    "karke batao",
                    "padh",
                    "ऑटोमेशन",
                    "चैनल",
                    "सारांश",
                    "लेटेस्ट वीडियो",
                    "पढ़कर बताओ"
                )
            )
        ) {
            val ytQuery = extractYouTubeQuery(cleaned)
            return ParsedCommand(
                actionType = ActionType.BROWSER_YOUTUBE_AUTOMATION,
                payload = ytQuery,
                requiresApproval = false,
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "ब्राउज़र में YouTube पर \"$ytQuery\" खोजना व पढ़ना",
                    execHiEn = "Browser mein YouTube par \"$ytQuery\" search aur read karna",
                    execEn = "Search & extract YouTube results for \"$ytQuery\""
                ),
                summaryReply = reply(
                    language,
                    "जी, ब्राउज़र में YouTube पर \"$ytQuery\" के वीडियो खोजकर जानकारी ला रही हूँ।",
                    "Ji, browser mein YouTube par \"$ytQuery\" ke videos search karke details la rahi hoon.",
                    "Sure, searching YouTube for \"$ytQuery\" in the browser and reading the results."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 3b. YouTube Search (In Mode B -> Built-in Browser; in Auto/Phone -> YouTube app intent)
        if (containsAny(lower, listOf("youtube", "यूट्यूब")) &&
            containsAny(lower, listOf("search", "खोज", "ढूंढ", "ढूँढ", "chalao", "play", "video", "वीडियो", "सर्च"))
        ) {
            val ytQuery = extractYouTubeQuery(cleaned)
            if (ytQuery.isNotBlank()) {
                if (operatingMode == OperatingMode.BROWSER) {
                    val ytUrl = "https://m.youtube.com/results?search_query=${java.net.URLEncoder.encode(ytQuery, "UTF-8")}"
                    return ParsedCommand(
                        actionType = ActionType.BROWSER_OPEN_WEBSITE,
                        payload = ytUrl,
                        requiresApproval = false,
                        steps = buildCloudBrowserSteps(
                            language = language,
                            execHi = "Built-in Browser में YouTube पर \"$ytQuery\" खोलना",
                            execHiEn = "Built-in Browser mein YouTube par \"$ytQuery\" kholna",
                            execEn = "Search \"$ytQuery\" on YouTube in Built-in Browser"
                        ),
                        summaryReply = reply(
                            language,
                            "Built-in Browser में YouTube पर \"$ytQuery\" खोल रही हूँ!",
                            "Built-in Browser mein YouTube par \"$ytQuery\" search kar rahi hoon!",
                            "Opening YouTube search for \"$ytQuery\" inside Built-in Browser!"
                        ),
                        operatingMode = OperatingMode.BROWSER
                    )
                }
                return ParsedCommand(
                    actionType = ActionType.SEARCH_YOUTUBE,
                    payload = ytQuery,
                    requiresApproval = false,
                    steps = buildLocalSteps(
                        stepTitle(language, "YouTube पर \"$ytQuery\" सर्च करें", "YouTube par \"$ytQuery\" search karein", "Search \"$ytQuery\" on YouTube"),
                        "android_intent_youtube_search"
                    ),
                    summaryReply = reply(
                        language,
                        "जी, YouTube पर \"$ytQuery\" सर्च कर रही हूँ!",
                        "Ji, YouTube par \"$ytQuery\" search kar rahi hoon!",
                        "Right away, searching YouTube for \"$ytQuery\"!"
                    ),
                    operatingMode = OperatingMode.PHONE
                )
            }
        }

        // 4. Open YouTube App (respecting Mode B Built-in Browser if explicitly selected)
        if (containsAny(lower, listOf("youtube", "यूट्यूब")) &&
            containsAny(lower, listOf("open", "khol", "start", "launch", "खोल", "चलाओ"))
        ) {
            if (operatingMode == OperatingMode.BROWSER) {
                return ParsedCommand(
                    actionType = ActionType.BROWSER_OPEN_WEBSITE,
                    payload = "https://m.youtube.com",
                    requiresApproval = false,
                    steps = buildCloudBrowserSteps(
                        language = language,
                        execHi = "Built-in Browser में YouTube खोलना",
                        execHiEn = "Built-in Browser mein YouTube open karna",
                        execEn = "Open YouTube in Built-in Browser"
                    ),
                    summaryReply = reply(
                        language,
                        "जी, Built-in Browser में YouTube खोल रही हूँ!",
                        "Ji, Built-in Browser mein YouTube khol rahi hoon!",
                        "Opening YouTube in the Built-in Browser!"
                    ),
                    operatingMode = OperatingMode.BROWSER
                )
            }
            return ParsedCommand(
                actionType = ActionType.OPEN_APP,
                payload = "youtube",
                steps = buildLocalSteps(
                    stepTitle(language, "YouTube ऐप खोलें", "YouTube app kholein", "Launch YouTube App"),
                    "android_intent_app_launch"
                ),
                summaryReply = reply(
                    language,
                    "जी, अभी YouTube खोल रही हूँ!",
                    "Ji, abhi YouTube khol rahi hoon!",
                    "Sure, opening YouTube now!"
                ),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 5. Open Google Chrome or other common installed apps
        val detectedApp = detectOpenAppTarget(lower)
        if (detectedApp != null) {
            val niceName = detectedApp.replaceFirstChar { it.uppercase() }
            return ParsedCommand(
                actionType = ActionType.OPEN_APP,
                payload = detectedApp,
                steps = buildLocalSteps(
                    stepTitle(language, "$niceName ऐप खोलें", "$niceName app kholein", "Launch $niceName App"),
                    "android_intent_app_launch"
                ),
                summaryReply = reply(
                    language,
                    "जी, $niceName खोल रही हूँ!",
                    "Ji, $niceName khol rahi hoon!",
                    "Opening $niceName for you!"
                ),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 5b. Browser Navigation Controls (Back, Forward, Refresh, Scroll, Tab)
        val browserControlToken = detectBrowserControlToken(lower)
        if (browserControlToken != null) {
            return ParsedCommand(
                actionType = ActionType.BROWSER_CONTROL,
                payload = browserControlToken,
                requiresApproval = false,
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "ब्राउज़र कमांड ($browserControlToken) चलाना",
                    execHiEn = "Browser control ($browserControlToken) execute karna",
                    execEn = "Execute Browser action ($browserControlToken)"
                ),
                summaryReply = reply(
                    language,
                    "जी, ब्राउज़र में $browserControlToken कर रही हूँ।",
                    "Ji, browser mein $browserControlToken kar rahi hoon.",
                    "Executing browser control: $browserControlToken."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 5c. Website Form Interaction (Level 2/3 — ALWAYS requires explicit confirmation before submission)
        if (containsAny(lower, listOf("is form ko fill", "form fill", "fill this form", "fill form", "फॉर्म भरो", "फॉर्म भर"))) {
            val targetUrl = extractUrlFromText(cleaned) ?: "CURRENT"
            return ParsedCommand(
                actionType = ActionType.BROWSER_FORM_FILL_PREVIEW,
                payload = targetUrl,
                requiresApproval = true,
                approvalReason = reply(
                    language,
                    "सुरक्षा नियम: फॉर्म भरने और पूर्वावलोकन (Preview) के लिए अनुमति दें। बिना आपकी अंतिम पुष्टि के फॉर्म कभी सबमिट नहीं होगा।",
                    "Safety rule: Form fill aur preview ke liye permission dein. Aapki final confirmation ke bina form kabhi submit nahi hoga.",
                    "Safety rule: Approve opening & filling form preview. Forms are NEVER submitted automatically without your explicit confirmation."
                ),
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "वेबसाइट फॉर्म जांचना व प्रीव्यू तैयार करना",
                    execHiEn = "Website form inspect aur preview tayyar karna",
                    execEn = "Inspect form fields & prepare safe preview"
                ),
                summaryReply = reply(
                    language,
                    "फॉर्म प्रीव्यू की अनुमति प्रतीक्षित है।",
                    "Form preview ki permission pending hai.",
                    "Awaiting permission to preview form fields."
                ),
                operatingMode = OperatingMode.BROWSER,
                permissionLevel = PermissionLevel.LEVEL_2_CONFIRMATION
            )
        }

        // 5d. Compare Information Across Sources
        if (containsAny(lower, listOf("information ko compare", "compare karo", "compare sources", "compare pages", "तुलना करो", "कंपेयर"))) {
            val query = cleaned
                .replace(Regex("(is\\s*information\\s*ko|compare\\s*karo|compare|तुलना\\s*करो|कंपेयर\\s*करो)", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "latest topic comparison" }
            return ParsedCommand(
                actionType = ActionType.BROWSER_COMPARE_PAGES,
                payload = query,
                requiresApproval = false,
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "कई वेबसाइट्स से \"$query\" की तुलना करना",
                    execHiEn = "Multiple websites se \"$query\" compare karna",
                    execEn = "Compare \"$query\" across multiple web sources"
                ),
                summaryReply = reply(
                    language,
                    "जी, मैं कई स्रोतों से जानकारी इकट्ठा करके तुलना कर रही हूँ।",
                    "Ji, main multiple sources se data nikaalkar compare kar rahi hoon.",
                    "Comparing information across web sources for you."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 5e. Summarize Webpage
        if (containsAny(lower, listOf("page ka summary", "website ka summary", "summary batao", "summarize this page", "summarize page", "summarize website", "सारांश बताओ", "समरी बताओ"))) {
            val targetUrl = extractUrlFromText(cleaned) ?: "CURRENT"
            return ParsedCommand(
                actionType = ActionType.BROWSER_SUMMARIZE_PAGE,
                payload = targetUrl,
                requiresApproval = false,
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "वेबपेज सामग्री पढ़कर सारांश बनाना",
                    execHiEn = "Webpage content padhkar summary banana",
                    execEn = "Extract webpage content & summarize with Gemini"
                ),
                summaryReply = reply(
                    language,
                    "जी, पेज की सामग्री पढ़कर संक्षिप्त सारांश बना रही हूँ।",
                    "Ji, page padhkar short summary bana rahi hoon.",
                    "Reading the page and preparing a concise summary."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 5f. Read Website / Page Content
        if (containsAny(lower, listOf("is website ko padho", "website padho", "page padho", "read this website", "read this page", "read website", "वेबसाइट पढ़ो", "पेज पढ़ो"))) {
            val targetUrl = extractUrlFromText(cleaned) ?: "CURRENT"
            return ParsedCommand(
                actionType = ActionType.BROWSER_READ_PAGE,
                payload = targetUrl,
                requiresApproval = false,
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "वेबसाइट के शीर्षक व मुख्य जानकारी पढ़ना",
                    execHiEn = "Website headings aur main info read karna",
                    execEn = "Read visible headings, paragraphs & links"
                ),
                summaryReply = reply(
                    language,
                    "जी, मैं अभी वेबसाइट की मुख्य जानकारी पढ़ रही हूँ।",
                    "Ji, main abhi website ki main information padh rahi hoon.",
                    "Reading the webpage headings and key content now."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 5g. Intelligent Multi-Page Web Research
        if (containsAny(lower, listOf("mere liye research", "research karo", "web research", "research on ", "research about ", "रिसर्च करो"))) {
            val researchQuery = cleaned
                .replace(Regex("(mere\\s*liye|research\\s*karo|web\\s*research|research\\s*(on|about)?|रिसर्च\\s*करो)", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { cleaned }
            return ParsedCommand(
                actionType = ActionType.BROWSER_RESEARCH,
                payload = researchQuery,
                requiresApproval = false,
                steps = buildCloudBrowserSteps(
                    language = language,
                    execHi = "\"$researchQuery\" पर लाइव वेब रिसर्च व स्रोत संग्रह",
                    execHiEn = "\"$researchQuery\" par live web research aur sources",
                    execEn = "Run web research for \"$researchQuery\""
                ),
                summaryReply = reply(
                    language,
                    "जी, \"$researchQuery\" पर रिसर्च शुरू कर रही हूँ।",
                    "Ji, \"$researchQuery\" par web research shuru kar rahi hoon.",
                    "Starting web research for \"$researchQuery\"."
                ),
                operatingMode = OperatingMode.BROWSER
            )
        }

        // 6. Top 10 News / Automated Browser Search Workflow
        if (containsAny(lower, listOf("top 10 news", "top news", "आज की न्यूज़", "आज के समाचार", "aaj ki news", "news khoj", "automate", "playwright"))) {
            val newsQuery = cleaned
                .replace(Regex("(google\\s*kholo\\s*(aur|and)?|गूगल\\s*खोलो\\s*(और)?)", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "today top 10 news India" }
            return ParsedCommand(
                actionType = ActionType.BROWSER_SEARCH_WORKFLOW,
                payload = newsQuery,
                requiresApproval = true,
                approvalReason = reply(
                    language,
                    "Phase 3 Cloud Browser उपलब्ध न होने पर Built-in Browser में \"$newsQuery\" खोलूँ?",
                    "Phase 3 Cloud Browser connect na hone par Built-in Browser mein \"$newsQuery\" kholoon?",
                    "Phase 3 Cloud Browser fallback: approve opening \"$newsQuery\" directly in Built-in Browser if remote backend is unconfigured?"
                ),
                steps = listOf(
                    TaskStep(0, stepTitle(language, "कमांड समझना", "Command samajhna", "Interpret search goal"), "sophia_router"),
                    TaskStep(1, stepTitle(language, "ब्राउज़र खोज शुरू", "Browser workspace start", "Start Built-in / Cloud Browser"), "browser_agent_interface"),
                    TaskStep(2, stepTitle(language, "परिणाम जांच व रिपोर्ट", "Results verify karna", "Verify & deliver results"), "policy_verifier")
                ),
                summaryReply = reply(
                    language,
                    "बिल्कुल, अभी देखती हूँ!",
                    "Bilkul, abhi dekhti hoon!",
                    "Right away, let me check!"
                ),
                operatingMode = OperatingMode.BROWSER,
                permissionLevel = PermissionLevel.LEVEL_2_CONFIRMATION
            )
        }

        // 7. Weather
        if (containsAny(lower, listOf("weather", "mausam", "मौसम", "तापमान", "temperature"))) {
            val weatherQuery = if (cleaned.length > 4) cleaned else "today weather near me"
            return ParsedCommand(
                actionType = ActionType.WEB_SEARCH,
                payload = weatherQuery,
                requiresApproval = confirmBeforeExternal,
                approvalReason = reply(
                    language,
                    "लाइव मौसम देखने के लिए ब्राउज़र में \"$weatherQuery\" सर्च खोलने की अनुमति दें।",
                    "Live weather dekhne ke liye browser mein \"$weatherQuery\" search kholne ki permission dein.",
                    "Approve opening live weather search for \"$weatherQuery\" in browser."
                ),
                steps = buildLocalSteps(
                    stepTitle(language, "लाइव मौसम सर्च खोलें", "Live weather search kholein", "Open Live Weather Search"),
                    "android_intent_browser"
                ),
                summaryReply = reply(
                    language,
                    "जी, लाइव मौसम की ताज़ा जानकारी दिखा रही हूँ।",
                    "Ji, live weather ki taaza jankari dikha rahi hoon.",
                    "Sure, opening live weather details in browser."
                ),
                operatingMode = operatingMode
            )
        }

        // 8. Lock Screen (authorized Android mechanism only)
        if (containsAny(lower, listOf("lock screen", "screen lock", "phone lock", "स्क्रीन लॉक", "फ़ोन लॉक", "फोन लॉक"))) {
            return ParsedCommand(
                actionType = ActionType.LOCK_SCREEN,
                requiresApproval = confirmBeforeExternal,
                approvalReason = reply(
                    language,
                    "Android 16 सुरक्षा नियम के अनुसार स्क्रीन लॉक सेटिंग्स खोलने की अनुमति दें?",
                    "Android 16 security rule ke mutabik Security Settings kholne ki permission dein?",
                    "Android 16 requires explicit security authorization to lock the screen. Open Security & Lock Screen settings?"
                ),
                steps = buildLocalSteps(
                    stepTitle(language, "अधिकृत स्क्रीन लॉक सेटिंग्स जांचें", "Official lock screen settings check", "Open Authorized Security Settings"),
                    "android_device_security"
                ),
                summaryReply = reply(
                    language,
                    "Android 16 बिना अधिकृत अनुमति के किसी ऐप को सीधे स्क्रीन लॉक नहीं करने देता — इसलिए मैं सुरक्षित Security & Lock Screen सेटिंग्स खोल रही हूँ।",
                    "Android 16 bina authorized permission ke direct screen lock allow nahi karta — isliye main safely Security Settings khol rahi hoon.",
                    "Android 16 only allows locking the screen via authorized system security permissions — opening Security & Lock Screen settings safely."
                ),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 9. Specific Android Settings screens
        if (containsAny(lower, listOf("wifi", "wi-fi", "वाईफाई", "वाई-फाई"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_WIFI_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "Wi-Fi सेटिंग्स खोलें", "Wi-Fi settings kholein", "Open Wi-Fi Settings"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "जी, वाई-फ़ाई सेटिंग्स खोल रही हूँ।", "Ji, Wi-Fi settings khol rahi hoon.", "Opening Wi-Fi settings."),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("bluetooth", "ब्लूटूथ"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_BLUETOOTH_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "Bluetooth सेटिंग्स खोलें", "Bluetooth settings kholein", "Open Bluetooth Settings"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "जी, ब्लूटूथ सेटिंग्स खोल रही हूँ।", "Ji, Bluetooth settings khol rahi hoon.", "Opening Bluetooth settings."),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("display", "brightness", "डिस्प्ले", "ब्राइटनेस"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_DISPLAY_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "डिस्प्ले सेटिंग्स खोलें", "Display settings kholein", "Open Display Settings"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "डिस्प्ले सेटिंग्स खोल रही हूँ।", "Display settings khol rahi hoon.", "Opening display settings."),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("sound", "volume", "ringtone", "साउंड", "वॉल्यूम"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_SOUND_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "साउंड सेटिंग्स खोलें", "Sound settings kholein", "Open Sound Settings"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "साउंड सेटिंग्स खोल रही हूँ।", "Sound settings khol rahi hoon.", "Opening sound settings."),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("battery settings", "बैटरी सेटिंग", "power saving", "battery saver"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_BATTERY_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "बैटरी सेटिंग्स खोलें", "Battery settings kholein", "Open Battery Settings"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "बैटरी सेटिंग्स खोल रही हूँ।", "Battery settings khol rahi hoon.", "Opening battery settings."),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("app permission", "app settings", "ऐप सेटिंग", "परमिशन सेटिंग"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_APP_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "Sophia AI ऐप सेटिंग्स खोलें", "Sophia AI app settings kholein", "Open Sophia AI App Info"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "Sophia AI की ऐप सेटिंग्स खोल रही हूँ।", "Sophia AI ki app settings khol rahi hoon.", "Opening Sophia AI app settings."),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("settings", "सेटिंग", "सेटिंग्स"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_SETTINGS,
                steps = buildLocalSteps(
                    stepTitle(language, "फ़ोन सेटिंग्स खोलें", "Phone settings kholein", "Open Android Settings"),
                    "android_intent_settings"
                ),
                summaryReply = reply(language, "जी, फ़ोन की सेटिंग्स खोल रही हूँ।", "Ji, phone ki settings khol rahi hoon.", "Opening Android settings."),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 10. Camera
        if (containsAny(lower, listOf("camera", "कैमरा")) && containsAny(lower, listOf("open", "khol", "खोल", "start", "launch", "photo", "फ़ोटो"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_CAMERA,
                steps = buildLocalSteps(
                    stepTitle(language, "कैमरा खोलें", "Camera kholein", "Launch Camera via Intent"),
                    "android_intent_camera"
                ),
                summaryReply = reply(language, "जी, कैमरा खोल रही हूँ!", "Ji, camera khol rahi hoon!", "Opening the camera!"),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 11. Dialer / Call (Level 2 — ALWAYS requires confirmation when initiating with a number)
        if (containsAny(lower, listOf("dial", "call", "डायलर", "कॉल", "फ़ोन मिलाओ", "नंबर मिलाओ"))) {
            val extractedDigits = Regex("[+]?[0-9][0-9\\s-]{5,15}").find(cleaned)?.value
                ?.replace(Regex("[\\s-]"), "")
                .orEmpty()
            val needsApproval = extractedDigits.isNotEmpty() || confirmBeforeExternal
            return ParsedCommand(
                actionType = ActionType.OPEN_DIALER,
                payload = extractedDigits,
                requiresApproval = needsApproval,
                approvalReason = if (extractedDigits.isNotEmpty()) {
                    reply(
                        language,
                        "नंबर $extractedDigits के साथ फ़ोन डायलर खोलने की पुष्टि करें। (कॉल आपके टैप के बिना नहीं लगेगा)",
                        "Number $extractedDigits par dialer kholne ki confirmation dein. (Call aapke tap ke bina nahi lagega)",
                        "Please confirm opening the Phone Dialer for $extractedDigits (it will not auto-place the call)."
                    )
                } else {
                    reply(
                        language,
                        "क्या मैं फ़ोन डायलर खोलूँ?",
                        "Kya main phone dialer kholoon?",
                        "Approve opening the Phone Dialer?"
                    )
                },
                steps = buildLocalSteps(
                    stepTitle(language, "फ़ोन डायलर खोलें", "Phone dialer kholein", "Open Phone Dialer"),
                    "android_intent_dialer"
                ),
                summaryReply = reply(language, "जी, फ़ोन डायलर तैयार है।", "Ji, phone dialer ready hai.", "Phone dialer is ready."),
                operatingMode = OperatingMode.PHONE,
                permissionLevel = PermissionLevel.LEVEL_2_CONFIRMATION
            )
        }

        // 12. Timer & Alarms
        if (containsAny(lower, listOf("timer", "टाइमर"))) {
            val seconds = extractTimerSeconds(lower) ?: 60
            return ParsedCommand(
                actionType = ActionType.SET_TIMER,
                payload = seconds.toString(),
                steps = buildLocalSteps(
                    stepTitle(language, "$seconds सेकंड का टाइमर सेट करें", "$seconds second ka timer set karein", "Set ${seconds}s Timer"),
                    "android_intent_alarm"
                ),
                summaryReply = reply(
                    language,
                    "जी, $seconds सेकंड का टाइमर सेट कर रही हूँ।",
                    "Ji, $seconds second ka timer set kar rahi hoon.",
                    "Setting a $seconds second timer."
                ),
                operatingMode = OperatingMode.PHONE
            )
        }
        if (containsAny(lower, listOf("alarm", "अलार्म"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_ALARMS,
                steps = buildLocalSteps(
                    stepTitle(language, "अलार्म स्क्रीन खोलें", "Alarm screen kholein", "Open Alarms Screen"),
                    "android_intent_alarm"
                ),
                summaryReply = reply(language, "अलार्म स्क्रीन खोल रही हूँ।", "Alarm screen khol rahi hoon.", "Opening alarms."),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 13. Calendar
        if (containsAny(lower, listOf("calendar", "कैलेंडर"))) {
            return ParsedCommand(
                actionType = ActionType.OPEN_CALENDAR,
                steps = buildLocalSteps(
                    stepTitle(language, "कैलेंडर खोलें", "Calendar kholein", "Open Calendar App"),
                    "android_intent_calendar"
                ),
                summaryReply = reply(language, "कैलेंडर खोल रही हूँ।", "Calendar khol rahi hoon.", "Opening Calendar."),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 14. Share Text
        if (containsAny(lower, listOf("share ", "शेयर"))) {
            val contentToShare = cleaned
                .replace(Regex("^(share|शेयर करें|शेयर करो|शेयर)\\s*", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { cleaned }
            return ParsedCommand(
                actionType = ActionType.SHARE_TEXT,
                payload = contentToShare,
                requiresApproval = confirmBeforeExternal,
                approvalReason = reply(
                    language,
                    "क्या आप यह टेक्स्ट Android Share Sheet से शेयर करना चाहते हैं?\n\"$contentToShare\"",
                    "Kya aap yeh text Android Share Sheet se share karna chahte hain?\n\"$contentToShare\"",
                    "Approve opening Android Share Sheet with:\n\"$contentToShare\""
                ),
                steps = buildLocalSteps(
                    stepTitle(language, "Android Share Sheet खोलें", "Android Share Sheet kholein", "Launch Android Share Sheet"),
                    "android_intent_share"
                ),
                summaryReply = reply(language, "Android Share Sheet तैयार है।", "Android Share Sheet ready hai.", "Android Share Sheet is ready."),
                operatingMode = OperatingMode.PHONE
            )
        }

        // 15. Explicit Website URL or Google Web Search
        val detectedUrl = extractUrlFromText(cleaned)
        if (detectedUrl != null) {
            if (operatingMode == OperatingMode.BROWSER ||
                containsAny(lower, listOf("cloud", "automate", "playwright", "padh", "read", "extract", "built-in", "browser"))
            ) {
                return ParsedCommand(
                    actionType = ActionType.BROWSER_OPEN_WEBSITE,
                    payload = detectedUrl,
                    requiresApproval = false,
                    steps = buildCloudBrowserSteps(
                        language = language,
                        execHi = "ब्राउज़र में $detectedUrl खोलना व पढ़ना",
                        execHiEn = "Browser mein $detectedUrl open aur read karna",
                        execEn = "Open & read $detectedUrl in Browser"
                    ),
                    summaryReply = reply(
                        language,
                        "जी, ब्राउज़र में $detectedUrl खोल रही हूँ।",
                        "Ji, browser mein $detectedUrl khol rahi hoon.",
                        "Opening $detectedUrl in Browser."
                    ),
                    operatingMode = OperatingMode.BROWSER
                )
            }
            return ParsedCommand(
                actionType = ActionType.OPEN_BROWSER_URL,
                payload = detectedUrl,
                requiresApproval = confirmBeforeExternal,
                approvalReason = reply(
                    language,
                    "ब्राउज़र में वेबसाइट खोलने की अनुमति दें: $detectedUrl",
                    "Browser mein website kholne ki permission dein: $detectedUrl",
                    "Approve opening external URL: $detectedUrl"
                ),
                steps = buildLocalSteps(
                    stepTitle(language, "ब्राउज़र में URL खोलें", "Browser mein URL kholein", "Open URL in Browser"),
                    "android_intent_browser"
                ),
                summaryReply = reply(language, "$detectedUrl खोल रही हूँ।", "$detectedUrl khol rahi hoon.", "Opening $detectedUrl."),
                operatingMode = operatingMode
            )
        }

        if (containsAny(lower, listOf("google par", "google search", "search ", "सर्च", "खोजो", "ढूंढो", "ढूँढो"))) {
            val query = extractGoogleSearchQuery(cleaned)
            if (operatingMode == OperatingMode.BROWSER) {
                val searchUrl = "https://www.google.com/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}"
                return ParsedCommand(
                    actionType = ActionType.BROWSER_OPEN_WEBSITE,
                    payload = searchUrl,
                    requiresApproval = false,
                    steps = buildCloudBrowserSteps(
                        language = language,
                        execHi = "Built-in Browser में \"$query\" खोजना",
                        execHiEn = "Built-in Browser mein \"$query\" search karna",
                        execEn = "Search \"$query\" in Built-in Browser"
                    ),
                    summaryReply = reply(
                        language,
                        "जी, Built-in Browser में Google पर \"$query\" खोज रही हूँ!",
                        "Ji, Built-in Browser mein Google par \"$query\" search kar rahi hoon!",
                        "Searching \"$query\" in the Built-in Browser!"
                    ),
                    operatingMode = OperatingMode.BROWSER
                )
            }
            return ParsedCommand(
                actionType = ActionType.WEB_SEARCH,
                payload = query,
                requiresApproval = confirmBeforeExternal,
                approvalReason = reply(
                    language,
                    "क्या मैं Google में \"$query\" सर्च करूँ?",
                    "Kya main Google mein \"$query\" search karoon?",
                    "Approve searching Google for \"$query\"?"
                ),
                steps = buildLocalSteps(
                    stepTitle(language, "Google सर्च खोलें", "Google search kholein", "Open Google Search"),
                    "android_intent_browser"
                ),
                summaryReply = reply(language, "जी, Google पर \"$query\" सर्च कर रही हूँ।", "Ji, Google par \"$query\" search kar rahi hoon.", "Searching Google for \"$query\"."),
                operatingMode = operatingMode
            )
        }

        // 16. Device Status & Time/Date
        if (containsAny(lower, listOf("battery", "device status", "phone info", "बैटरी", "डिवाइस स्टेटस"))) {
            return ParsedCommand(
                actionType = ActionType.READ_DEVICE_STATUS,
                steps = buildLocalSteps(
                    stepTitle(language, "बैटरी और डिवाइस जानकारी पढ़ें", "Battery aur device info padhein", "Read Device & Battery Telemetry"),
                    "android_device_telemetry"
                ),
                summaryReply = "",
                operatingMode = OperatingMode.PHONE
            )
        }

        if (containsAny(lower, listOf("time", "date", "samay", "tarikh", "समय", "टाइम", "तारीख", "कितने बजे"))) {
            return ParsedCommand(
                actionType = ActionType.READ_TIME_DATE,
                steps = buildLocalSteps(
                    stepTitle(language, "समय और तारीख जांचें", "Time aur date check karein", "Check Local Date & Time"),
                    "android_system_clock"
                ),
                summaryReply = "",
                operatingMode = OperatingMode.PHONE
            )
        }

        // 17. PDF/DOCX File tasks -> Phase 4 honest boundary
        if (containsAny(lower, listOf("pdf", "docx", "xlsx", "csv", "पीडीएफ", "फ़ाइल एडिट"))) {
            return ParsedCommand(
                actionType = ActionType.UNSUPPORTED_PHASE_FEATURE,
                payload = cleaned,
                isDirectDeviceCommand = false,
                steps = listOf(
                    TaskStep(0, "Analyze command", "local_command_parser"),
                    TaskStep(1, "Verify capability boundary", "policy_boundary_check")
                ),
                summaryReply = reply(
                    language,
                    "ईमानदार स्थिति: PDF, DOCX या CSV फ़ाइलें पढ़ना और एडिट करना Phase 4 (File Agent) में जुड़ेगा।",
                    "Honest status: PDF, DOCX ya CSV files read/edit karna Phase 4 (File Agent) mein judega.",
                    "Honest status: Reading and editing PDF, DOCX, or CSV files is scheduled for Phase 4 (File Agent)."
                ),
                operatingMode = operatingMode
            )
        }

        // 18. Non-device conversational query -> route to Gemini AI Brain when online, or offline fallback
        return ParsedCommand(
            actionType = ActionType.AI_CONVERSATION,
            payload = cleaned,
            isDirectDeviceCommand = false,
            steps = listOf(
                TaskStep(0, stepTitle(language, "संदेश समझना", "Message samajhna", "Understand request"), "local_command_parser"),
                TaskStep(1, stepTitle(language, "ऑफ़लाइन लोकल गाइड", "Offline local guide", "Offline fallback reply"), "local_fallback")
            ),
            summaryReply = reply(
                language,
                "अभी इंटरनेट ऑफ़लाइन है (या Gemini AI Brain बंद है), इसलिए लोकल मोड काम कर रहा है। आप अभी बोल सकते हैं: 'YouTube kholo', 'Maps par India Gate dikhao', 'Play Store kholo', 'Wi-Fi खोलो', 'कैमरा खोलो' या 'बैटरी बताओ'!",
                "Abhi internet offline hai (ya Gemini AI Brain off hai), isliye local mode active hai. Aap abhi bol sakte hain: 'YouTube kholo', 'Maps par India Gate dikhao', 'Play Store kholo', 'Wi-Fi kholo' ya 'Battery status'!",
                "Internet is offline (or Gemini AI Brain is turned off), so Local Mode is active. You can still say: 'Open YouTube', 'Search Maps', 'Open Play Store', 'Open Wi-Fi', or 'Battery status'."
            ),
            operatingMode = operatingMode
        )
    }

    private fun detectOpenAppTarget(lower: String): String? {
        val hasOpenIntent = containsAny(lower, listOf("open", "khol", "launch", "start", "खोल", "चलाओ"))
        if (!hasOpenIntent) return null
        return when {
            containsAny(lower, listOf("chrome", "क्रोम")) -> "chrome"
            containsAny(lower, listOf("whatsapp", "व्हाट्सएप", "वाट्सएप")) -> "whatsapp"
            containsAny(lower, listOf("maps", "google maps", "मैप्स")) -> "maps"
            containsAny(lower, listOf("gmail", "जीमेल")) -> "gmail"
            containsAny(lower, listOf("spotify", "स्पॉटिफाई")) -> "spotify"
            containsAny(lower, listOf("instagram", "इंस्टाग्राम")) -> "instagram"
            containsAny(lower, listOf("calculator", "कैलकुलेटर")) -> "calculator"
            containsAny(lower, listOf("files", "file manager", "फ़ाइल मैनेजर")) -> "files"
            containsAny(lower, listOf("play store", "playstore", "प्ले स्टोर")) -> "playstore"
            containsAny(lower, listOf("photos", "google photos")) -> "photos"
            else -> null
        }
    }

    private fun detectBrowserControlToken(lower: String): String? = when {
        containsAny(lower, listOf("go back", "browser back", "piche jao", "पीछे जाओ", "पिछला पेज")) -> "BACK"
        containsAny(lower, listOf("go forward", "browser forward", "aage jao", "आगे जाओ", "अगला पेज")) -> "FORWARD"
        containsAny(lower, listOf("refresh page", "reload page", "पेज रिफ्रेश", "रीलोड करो")) -> "REFRESH"
        containsAny(lower, listOf("scroll down", "neeche scroll", "नीचे स्क्रॉल")) -> "SCROLL_DOWN"
        containsAny(lower, listOf("scroll up", "upar scroll", "ऊपर स्क्रॉल")) -> "SCROLL_UP"
        containsAny(lower, listOf("new tab", "नया टैब")) -> "NEW_TAB"
        containsAny(lower, listOf("close tab", "टैब बंद")) -> "CLOSE_TAB"
        else -> null
    }

    private fun extractUrlFromText(text: String): String? {
        val detectedUrl = Regex("(https?://[^\\s]+|(?:www\\.)?[a-zA-Z0-9-]+\\.(?:com|in|org|net|gov\\.in|edu|io|dev)(?:/[^\\s]*)?)")
            .find(text)?.value ?: return null
        return if (detectedUrl.startsWith("http://") || detectedUrl.startsWith("https://")) {
            detectedUrl
        } else {
            "https://$detectedUrl"
        }
    }

    private fun extractYouTubeQuery(text: String): String {
        return text
            .replace(Regex("(youtube\\s*(par|pe|mein|me|on|automation)?|यूट्यूब\\s*(पर|में|ऑटोमेशन)?|on\\s+youtube)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(video\\s*search\\s*karo|videos?\\s*search\\s*karo|ke\\s*latest\\s*videos|latest\\s*videos|karke\\s*batao|aur|summarize|summary|search\\s*karo|search\\s*karein|search\\s*for|search|खोजो|सर्च\\s*करो|सर्च\\s*करें|सर्च|वीडियो|चलाओ|play|पढ़कर\\s*बताओ)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "trending videos" }
    }

    private fun extractGoogleSearchQuery(text: String): String {
        return text
            .replace(Regex("(google\\s*(par|pe|mein|me)?|गूगल\\s*(पर|में)?)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(search\\s*karo|search\\s*karein|search\\s*for|search|सर्च\\s*करो|सर्च\\s*करें|सर्च|खोजो|ढूंढो|ढूँढो)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { text }
    }

    private fun extractTimerSeconds(lower: String): Int? {
        val minuteMatch = Regex("(\\d+)\\s*(min|minute|minutes|मिनट)").find(lower)
        if (minuteMatch != null) {
            val mins = minuteMatch.groupValues[1].toIntOrNull() ?: return null
            return (mins * 60).coerceIn(5, 86400)
        }
        val secondMatch = Regex("(\\d+)\\s*(sec|second|seconds|सेकंड)").find(lower)
        if (secondMatch != null) {
            val secs = secondMatch.groupValues[1].toIntOrNull() ?: return null
            return secs.coerceIn(5, 86400)
        }
        return null
    }

    private fun buildLocalSteps(executeTitle: String, toolName: String): List<TaskStep> = listOf(
        TaskStep(stepIndex = 0, title = "Parse command & validate safety", toolName = "local_command_parser"),
        TaskStep(stepIndex = 1, title = executeTitle, toolName = toolName),
        TaskStep(stepIndex = 2, title = "Verify result & log evidence", toolName = "result_verifier")
    )

    private fun buildCloudBrowserSteps(
        language: AppLanguage,
        execHi: String,
        execHiEn: String,
        execEn: String
    ): List<TaskStep> = listOf(
        TaskStep(0, stepTitle(language, "1. अनुरोध समझना व योजना बनाना", "1. Request samajhna aur plan banana", "1. Understand & plan steps"), "sophia_planner"),
        TaskStep(1, stepTitle(language, "2. अनुमति व सुरक्षा जांच", "2. Permission aur safety check", "2. Permission & safety verification"), "policy_verifier"),
        TaskStep(2, stepTitle(language, "3. $execHi", "3. $execHiEn", "3. $execEn"), "built_in_or_cloud_browser"),
        TaskStep(3, stepTitle(language, "4. परिणाम सत्यापित कर रिपोर्ट देना", "4. Result verify karke report dena", "4. Verify result & summarize report"), "gemini_ai_synthesizer")
    )

    private fun containsAny(text: String, keywords: List<String>): Boolean =
        keywords.any { text.contains(it) }

    private fun stepTitle(language: AppLanguage, hi: String, hiEn: String, en: String): String =
        when (language) {
            AppLanguage.HINDI -> hi
            AppLanguage.HINGLISH -> hiEn
            AppLanguage.ENGLISH -> en
        }

    private fun reply(language: AppLanguage, hi: String, hiEn: String, en: String): String =
        when (language) {
            AppLanguage.HINDI -> hi
            AppLanguage.HINGLISH -> hiEn
            AppLanguage.ENGLISH -> en
        }
}
