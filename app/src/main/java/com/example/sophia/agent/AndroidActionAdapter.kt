package com.example.sophia.agent

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.example.sophia.model.ActionType
import com.example.sophia.model.AppLanguage
import com.example.sophia.system.SophiaAccessibilityService
import com.example.sophia.system.SophiaNotificationListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActionExecutionResult(
    val verified: Boolean,
    val message: String,
    val evidence: String,
    val error: String? = null
)

/**
 * Executes verified official Android Intents and reads real device telemetry without hidden APIs.
 */
class AndroidActionAdapter(private val context: Context) {

    fun execute(
        actionType: ActionType,
        payload: String,
        language: AppLanguage
    ): ActionExecutionResult {
        return when (actionType) {
            ActionType.OPEN_APP -> launchInstalledApp(payload, language)

            ActionType.SEARCH_YOUTUBE -> searchYouTube(payload, language)

            ActionType.SEARCH_MAPS -> searchMaps(payload, language)

            ActionType.OPEN_PLAY_STORE -> openPlayStore(payload, language)

            ActionType.OPEN_GALLERY -> openGallery(language)

            ActionType.PICK_LOCAL_PHOTO -> ActionExecutionResult(
                verified = true,
                message = localize(
                    language,
                    "जी Sir, सुरक्षित Android Photo Picker खोल रही हूँ ताकि आप फ़ोटो चुन सकें।",
                    "Ji Sir, secure Android Photo Picker khol rahi hoon taaki aap photo choose kar sakein.",
                    "Opening the zero-permission Android Photo Picker so you can select photos safely, Sir."
                ),
                evidence = "Launched ActivityResultContracts.PickVisualMedia"
            )

            ActionType.READ_NOTIFICATIONS -> readRecentNotifications(language)

            ActionType.ACCESSIBILITY_ACTION -> executeAccessibilityAction(payload, language)

            ActionType.LOCK_SCREEN -> launchIntent(
                Intent(Settings.ACTION_SECURITY_SETTINGS),
                label = "Security & Lock Screen Settings",
                language = language
            )

            ActionType.OPEN_SETTINGS -> launchIntent(
                Intent(Settings.ACTION_SETTINGS),
                label = "Android Settings",
                language = language
            )

            ActionType.OPEN_WIFI_SETTINGS -> launchIntent(
                Intent(Settings.ACTION_WIFI_SETTINGS),
                label = "Wi-Fi Settings",
                language = language
            )

            ActionType.OPEN_BLUETOOTH_SETTINGS -> launchIntent(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                label = "Bluetooth Settings",
                language = language
            )

            ActionType.OPEN_DISPLAY_SETTINGS -> launchIntent(
                Intent(Settings.ACTION_DISPLAY_SETTINGS),
                label = "Display Settings",
                language = language
            )

            ActionType.OPEN_SOUND_SETTINGS -> launchIntent(
                Intent(Settings.ACTION_SOUND_SETTINGS),
                label = "Sound Settings",
                language = language
            )

            ActionType.OPEN_BATTERY_SETTINGS -> launchIntent(
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
                label = "Battery Settings",
                language = language
            )

            ActionType.OPEN_APP_SETTINGS -> launchIntent(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ),
                label = "Sophia AI App Settings",
                language = language
            )

            ActionType.OPEN_DIALER -> {
                val uri = if (payload.isNotBlank()) Uri.parse("tel:$payload") else Uri.parse("tel:")
                launchIntent(
                    Intent(Intent.ACTION_DIAL, uri),
                    label = "Phone Dialer",
                    language = language
                )
            }

            ActionType.OPEN_CAMERA -> launchIntent(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                label = "Camera",
                language = language
            )

            ActionType.OPEN_ALARMS -> launchIntent(
                Intent(AlarmClock.ACTION_SHOW_ALARMS),
                label = "Alarms",
                language = language
            )

            ActionType.SET_TIMER -> {
                val seconds = payload.toIntOrNull()?.coerceIn(5, 86400) ?: 60
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "Sophia AI Timer")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                launchIntent(intent, label = "Clock Timer (${seconds}s)", language = language)
            }

            ActionType.OPEN_CALENDAR -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_CALENDAR)
                }
                launchIntent(intent, label = "Calendar", language = language)
            }

            ActionType.OPEN_BROWSER_URL -> {
                val uri = Uri.parse(payload)
                if (uri.scheme != "https" && uri.scheme != "http") {
                    ActionExecutionResult(
                        verified = false,
                        message = localize(
                            language,
                            "असुरक्षित या अमान्य URL को ब्लॉक किया गया।",
                            "Unsafe ya invalid URL ko block kiya gaya.",
                            "Blocked unsafe or invalid URL."
                        ),
                        evidence = "URL scheme rejected",
                        error = "Only http/https URLs are allowed"
                    )
                } else {
                    launchIntent(Intent(Intent.ACTION_VIEW, uri), label = "Browser ($payload)", language = language)
                }
            }

            ActionType.WEB_SEARCH -> {
                val encoded = Uri.encode(payload)
                val searchUri = Uri.parse("https://www.google.com/search?q=$encoded")
                launchIntent(Intent(Intent.ACTION_VIEW, searchUri), label = "Google Search", language = language)
            }

            ActionType.SHARE_TEXT -> {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, payload)
                }
                val chooser = Intent.createChooser(sendIntent, "Sophia AI Share")
                launchIntent(chooser, label = "Android Share Sheet", language = language)
            }

            ActionType.READ_TIME_DATE -> readLocalTimeDate(language)

            ActionType.READ_DEVICE_STATUS -> readDeviceTelemetry(language)

            ActionType.SWITCH_LANGUAGE -> ActionExecutionResult(
                verified = true,
                message = "",
                evidence = "Local language preference updated to $payload"
            )

            ActionType.SHOW_HELP,
            ActionType.AI_CONVERSATION,
            ActionType.AI_TASK_PLAN,
            ActionType.GOODBYE_ACTION,
            ActionType.VOICE_STANDBY,
            ActionType.VOICE_WAKE -> ActionExecutionResult(
                verified = true,
                message = "",
                evidence = "Delivered conversational/voice response"
            )

            ActionType.BROWSER_SEARCH_WORKFLOW,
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
            ActionType.STOP_ACTIVE_TASK -> ActionExecutionResult(
                verified = true,
                message = "",
                evidence = "Handled by Built-in / Cloud Browser Automation Engine"
            )

            ActionType.GMAIL_SEARCH_OTP,
            ActionType.GMAIL_CONNECT -> ActionExecutionResult(
                verified = true,
                message = "",
                evidence = "Handled by Gmail Read-Only OAuth Engine"
            )

            ActionType.UNSUPPORTED_PHASE_FEATURE -> ActionExecutionResult(
                verified = false,
                message = "",
                evidence = "Stopped safely — feature belongs to upcoming phase"
            )
        }
    }

    private fun searchMaps(query: String, language: AppLanguage): ActionExecutionResult {
        val clean = query.trim()
        val geoUri = if (clean.isBlank()) {
            Uri.parse("geo:0,0")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode(clean)}")
        }
        val mapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (mapsIntent.resolveActivity(context.packageManager) != null) {
            return launchIntent(mapsIntent, label = "Google Maps", language = language)
        }
        val genericGeoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (genericGeoIntent.resolveActivity(context.packageManager) != null) {
            return launchIntent(genericGeoIntent, label = "Maps", language = language)
        }
        val webUri = if (clean.isBlank()) {
            Uri.parse("https://maps.google.com")
        } else {
            Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(clean)}")
        }
        return launchIntent(Intent(Intent.ACTION_VIEW, webUri), label = "Google Maps (Web)", language = language)
    }

    private fun openPlayStore(query: String, language: AppLanguage): ActionExecutionResult {
        val clean = query.trim()
        if (clean.isBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage("com.android.vending")
            if (launch != null) {
                return launchIntent(launch, label = "Google Play Store", language = language)
            }
        }
        val marketUri = if (clean.isBlank()) {
            Uri.parse("market://details?id=${context.packageName}")
        } else {
            Uri.parse("market://search?q=${Uri.encode(clean)}&c=apps")
        }
        val marketIntent = Intent(Intent.ACTION_VIEW, marketUri).apply {
            setPackage("com.android.vending")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (marketIntent.resolveActivity(context.packageManager) != null) {
            return launchIntent(marketIntent, label = "Play Store", language = language)
        }
        val webUrl = if (clean.isBlank()) {
            "https://play.google.com/store"
        } else {
            "https://play.google.com/store/search?q=${Uri.encode(clean)}&c=apps"
        }
        return launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)), label = "Play Store (Web)", language = language)
    }

    private fun openGallery(language: AppLanguage): ActionExecutionResult {
        val photosLaunch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
        if (photosLaunch != null) {
            return launchIntent(photosLaunch, label = "Photos / Gallery", language = language)
        }
        val galleryCat = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_GALLERY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (galleryCat.resolveActivity(context.packageManager) != null) {
            return launchIntent(galleryCat, label = "Gallery", language = language)
        }
        val fallback = Intent(Intent.ACTION_VIEW).apply {
            type = "image/*"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(fallback, label = "Gallery", language = language)
    }

    private fun readRecentNotifications(language: AppLanguage): ActionExecutionResult {
        val enabled = SophiaNotificationListenerService.isEnabled(context)
        val svc = SophiaNotificationListenerService.instance
        if (!enabled || svc == null) {
            return ActionExecutionResult(
                verified = false,
                message = localize(
                    language,
                    "नोटिफिकेशन पढ़ने के लिए Settings > Optional Android Helpers में Notification Access चालू करें (यह डिफ़ॉल्ट रूप से बंद है)।",
                    "Notifications padhne ke liye Settings > Optional Android Helpers mein Notification Access enable karein (yeh default band hai).",
                    "To read notifications, please enable Notification Access in Settings > Optional Android Helpers (off by default)."
                ),
                evidence = "NotificationListenerService disabled or unconnected",
                error = "NotificationAccessDisabled"
            )
        }
        val items = svc.readRecentNotifications(maxCount = 6)
        if (items.isEmpty()) {
            return ActionExecutionResult(
                verified = true,
                message = localize(
                    language,
                    "अभी कोई नया नोटिफिकेशन नहीं है Sir।",
                    "Abhi koi naya notification nahi hai Sir.",
                    "There are no active notifications right now, Sir."
                ),
                evidence = "Read 0 active notifications"
            )
        }
        val lines = items.joinToString("\n") { n ->
            "• [${n.appName}] ${n.title}: ${n.body}".trim()
        }
        return ActionExecutionResult(
            verified = true,
            message = localize(
                language,
                "आपके ताज़ा ${items.size} नोटिफिकेशन:\n$lines",
                "Aapke recent ${items.size} notifications:\n$lines",
                "Here are your ${items.size} recent notifications, Sir:\n$lines"
            ),
            evidence = "Read ${items.size} notifications via NotificationListenerService"
        )
    }

    private fun executeAccessibilityAction(payload: String, language: AppLanguage): ActionExecutionResult {
        val enabled = SophiaAccessibilityService.isEnabled(context)
        val svc = SophiaAccessibilityService.instance
        if (!enabled || svc == null) {
            return ActionExecutionResult(
                verified = false,
                message = localize(
                    language,
                    "स्क्रीन पढ़ने या नेविगेशन सहायक के लिए Settings > Accessibility में 'Sophia AI Screen Helper' चालू करें।",
                    "Screen read ya navigation helper ke liye Settings > Accessibility mein 'Sophia AI Screen Helper' on karein.",
                    "To use the optional screen helper, enable 'Sophia AI Screen Helper' in Android Accessibility Settings."
                ),
                evidence = "SophiaAccessibilityService disabled or unconnected",
                error = "AccessibilityServiceDisabled"
            )
        }
        val cmd = payload.trim().uppercase().ifBlank { "READ_SCREEN" }
        if (cmd == "READ_SCREEN") {
            val labels = svc.readVisibleScreenSummary()
            return if (labels.isEmpty()) {
                ActionExecutionResult(
                    verified = true,
                    message = localize(
                        language,
                        "इस स्क्रीन पर पढ़ने योग्य कोई टेक्स्ट नहीं मिला Sir।",
                        "Is screen par readable text nahi mila Sir.",
                        "No readable public text found on the current screen, Sir."
                    ),
                    evidence = "Accessibility read 0 visible nodes"
                )
            } else {
                val joined = labels.take(12).joinToString(" • ")
                ActionExecutionResult(
                    verified = true,
                    message = localize(
                        language,
                        "स्क्रीन पर दिख रही मुख्य जानकारी:\n$joined",
                        "Screen par dikh rahi main details:\n$joined",
                        "Visible screen summary:\n$joined"
                    ),
                    evidence = "Accessibility read ${labels.size} safe visible nodes"
                )
            }
        }
        val ok = svc.performSafeGlobalAction(cmd)
        return ActionExecutionResult(
            verified = ok,
            message = if (ok) {
                localize(language, "स्क्रीन एक्शन ($cmd) पूरा हुआ Sir।", "Screen action ($cmd) complete hua Sir.", "Executed accessibility action: $cmd.")
            } else {
                localize(language, "यह स्क्रीन एक्शन ($cmd) अभी संभव नहीं हो सका।", "Yeh screen action ($cmd) execute nahi ho saka.", "Could not execute accessibility action: $cmd.")
            },
            evidence = "Accessibility performGlobalAction($cmd)=$ok",
            error = if (ok) null else "GlobalActionFailed"
        )
    }

    private fun launchInstalledApp(appKey: String, language: AppLanguage): ActionExecutionResult {
        val key = appKey.trim().lowercase()
        val packageName = KNOWN_APP_PACKAGES[key]
        val niceName = key.replaceFirstChar { it.uppercase() }.ifBlank { "App" }

        if (packageName != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                return launchIntent(launchIntent, label = niceName, language = language)
            }
        }

        // Official web fallback for YouTube/Chrome/Maps/Gmail when native package is unavailable (e.g. emulator)
        val webFallback = when (key) {
            "youtube" -> "https://m.youtube.com"
            "chrome" -> "https://www.google.com"
            "maps" -> "https://maps.google.com"
            "gmail" -> "https://mail.google.com"
            else -> null
        }
        if (webFallback != null) {
            return launchIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse(webFallback)),
                label = "$niceName (Web)",
                language = language
            )
        }

        return ActionExecutionResult(
            verified = false,
            message = localize(
                language,
                "इस डिवाइस पर $niceName ऐप इंस्टॉल नहीं मिला।",
                "Is device par $niceName app install nahi mila.",
                "$niceName is not installed on this device."
            ),
            evidence = "Package ${packageName ?: key} not installed",
            error = "PackageNotInstalled"
        )
    }

    private fun searchYouTube(query: String, language: AppLanguage): ActionExecutionResult {
        val cleanQuery = query.trim().ifBlank { "trending videos" }
        val ytPackage = "com.google.android.youtube"
        val appSearchIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage(ytPackage)
            putExtra("query", cleanQuery)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (appSearchIntent.resolveActivity(context.packageManager) != null) {
            return launchIntent(appSearchIntent, label = "YouTube Search ($cleanQuery)", language = language)
        }
        val encoded = Uri.encode(cleanQuery)
        val ytWebUri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        return launchIntent(
            Intent(Intent.ACTION_VIEW, ytWebUri),
            label = "YouTube Search ($cleanQuery)",
            language = language
        )
    }

    private fun launchIntent(
        intent: Intent,
        label: String,
        language: AppLanguage
    ): ActionExecutionResult {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved == null) {
                ActionExecutionResult(
                    verified = false,
                    message = localize(
                        language,
                        "इस डिवाइस पर $label खोलने के लिए कोई समर्थित ऐप नहीं मिला।",
                        "Is device par $label kholne ke liye koi supported app nahi mila.",
                        "No supported app found on this device to handle $label."
                    ),
                    evidence = "No Activity resolved for ${intent.action}",
                    error = "ActivityNotFound ($label)"
                )
            } else {
                context.startActivity(intent)
                ActionExecutionResult(
                    verified = true,
                    message = localize(
                        language,
                        "$label सफलतापूर्वक खोला गया।",
                        "$label successfully khol diya gaya.",
                        "$label launched successfully."
                    ),
                    evidence = "Verified Intent ${intent.action} -> ${resolved.packageName}"
                )
            }
        } catch (e: ActivityNotFoundException) {
            ActionExecutionResult(
                verified = false,
                message = localize(
                    language,
                    "$label इस डिवाइस पर उपलब्ध नहीं है।",
                    "$label is device par available nahi hai.",
                    "$label is not available on this device."
                ),
                evidence = "Intent launch failed",
                error = e.localizedMessage ?: "ActivityNotFoundException"
            )
        } catch (e: SecurityException) {
            ActionExecutionResult(
                verified = false,
                message = localize(
                    language,
                    "$label खोलने की सिस्टम अनुमति नहीं मिली।",
                    "$label kholne ki system permission nahi mili.",
                    "System security blocked launching $label."
                ),
                evidence = "SecurityException during Intent launch",
                error = e.localizedMessage ?: "SecurityException"
            )
        }
    }

    private fun readLocalTimeDate(language: AppLanguage): ActionExecutionResult {
        val now = Date()
        val locale = if (language == AppLanguage.HINDI) Locale.forLanguageTag("hi-IN") else Locale.getDefault()
        val timeStr = SimpleDateFormat("hh:mm a", locale).format(now)
        val dateStr = SimpleDateFormat("EEEE, dd MMM yyyy", locale).format(now)
        val msg = localize(
            language,
            "अभी समय है $timeStr और आज की तारीख है $dateStr।",
            "Abhi time hai $timeStr aur aaj ki date hai $dateStr.",
            "Current time is $timeStr and today's date is $dateStr."
        )
        return ActionExecutionResult(
            verified = true,
            message = msg,
            evidence = "Read from Android system clock: $timeStr | $dateStr"
        )
    }

    private fun readDeviceTelemetry(language: AppLanguage): ActionExecutionResult {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
        val isCharging = batteryManager?.isCharging == true
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val androidRelease = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val batteryText = if (batteryPct != null) "$batteryPct%" else "N/A"
        val chargingText = if (isCharging) {
            localize(language, "चार्ज हो रहा है", "Charging", "Charging")
        } else {
            localize(language, "बैटरी पर", "On battery", "On battery")
        }
        val msg = localize(
            language,
            "डिवाइस: $model\nओएस: $androidRelease\nबैटरी: $batteryText ($chargingText)",
            "Device: $model\nOS: $androidRelease\nBattery: $batteryText ($chargingText)",
            "Device: $model\nOS: $androidRelease\nBattery: $batteryText ($chargingText)"
        )
        return ActionExecutionResult(
            verified = true,
            message = msg,
            evidence = "BatteryManager=$batteryText, SDK=${Build.VERSION.SDK_INT}"
        )
    }

    fun readDeviceSummary(): DeviceSummary {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
        return DeviceSummary(
            modelName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            batteryPercent = batteryPct
        )
    }

    private fun localize(language: AppLanguage, hi: String, hiEn: String, en: String): String =
        when (language) {
            AppLanguage.HINDI -> hi
            AppLanguage.HINGLISH -> hiEn
            AppLanguage.ENGLISH -> en
        }

    companion object {
        private val KNOWN_APP_PACKAGES = mapOf(
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "whatsapp" to "com.whatsapp",
            "maps" to "com.google.android.apps.maps",
            "gmail" to "com.google.android.gm",
            "spotify" to "com.spotify.music",
            "instagram" to "com.instagram.android",
            "calculator" to "com.google.android.calculator",
            "files" to "com.google.android.apps.nbu.files",
            "playstore" to "com.android.vending",
            "photos" to "com.google.android.apps.photos"
        )
    }
}

data class DeviceSummary(
    val modelName: String,
    val androidVersion: String,
    val batteryPercent: Int?
)
