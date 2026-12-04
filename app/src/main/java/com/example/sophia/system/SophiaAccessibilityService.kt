package com.example.sophia.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Optional, explicit-consent AccessibilityService helper (OFF by default).
 * Only reads visible non-password screen text or performs safe navigation actions (BACK/HOME/RECENTS)
 * when explicitly requested by the user and enabled in Android Settings.
 */
class SophiaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive only — no background scraping or logging.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun readVisibleScreenSummary(maxItems: Int = 22): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val collected = ArrayList<String>(maxItems)
        try {
            collectVisibleText(root, collected, maxItems)
        } finally {
            @Suppress("DEPRECATION")
            runCatching { root.recycle() }
        }
        return collected.distinct()
    }

    fun performSafeGlobalAction(action: String): Boolean {
        val globalId = when (action.trim().uppercase()) {
            "BACK" -> GLOBAL_ACTION_BACK
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> return false
        }
        return performGlobalAction(globalId)
    }

    private fun collectVisibleText(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        maxItems: Int
    ) {
        if (node == null || out.size >= maxItems) return
        // STRICT PRIVACY: Never read password or invisible nodes.
        if (node.isPassword || !node.isVisibleToUser) return

        val label = node.text?.toString()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }

        if (!label.isNullOrBlank()) {
            out.add(label.take(120))
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxItems) break
            val child = node.getChild(i)
            collectVisibleText(child, out, maxItems)
            @Suppress("DEPRECATION")
            runCatching { child?.recycle() }
        }
    }

    companion object {
        @Volatile
        var instance: SophiaAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = ComponentName(context, SophiaAccessibilityService::class.java).flattenToString()
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun openAccessibilitySettingsIntent(): Intent =
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
