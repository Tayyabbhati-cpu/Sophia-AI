package com.example.sophia.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

data class SafeNotificationSummary(
    val appName: String,
    val title: String,
    val body: String,
    val postTimeMs: Long
)

/**
 * Optional, explicit-consent NotificationListenerService (OFF by default).
 * Reads active non-ongoing notifications in memory ONLY when explicitly asked by the user.
 * Never persists notification content or sends codes automatically.
 */
class SophiaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) {
            instance = null
        }
        super.onListenerDisconnected()
    }

    fun readRecentNotifications(maxCount: Int = 8): List<SafeNotificationSummary> {
        val active: Array<StatusBarNotification> = runCatching { activeNotifications }.getOrNull()
            ?: return emptyList()
        val pm = applicationContext.packageManager
        return active
            .filter { sbn ->
                val notif = sbn.notification
                val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0
                val isSecret = notif.visibility == Notification.VISIBILITY_SECRET
                !isOngoing && !isSecret && sbn.packageName != applicationContext.packageName
            }
            .sortedByDescending { it.postTime }
            .take(maxCount)
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null
                val appLabel = runCatching {
                    val ai = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(sbn.packageName.substringAfterLast('.'))

                SafeNotificationSummary(
                    appName = appLabel,
                    title = title.take(80),
                    body = text.take(180),
                    postTimeMs = sbn.postTime
                )
            }
    }

    companion object {
        @Volatile
        var instance: SophiaNotificationListenerService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabledPkgs = NotificationManagerCompat.getEnabledListenerPackages(context)
            return enabledPkgs.contains(context.packageName) || isListenerRegisteredInSettings(context)
        }

        private fun isListenerRegisteredInSettings(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, SophiaNotificationListenerService::class.java).flattenToString()
            return flat.split(':').any { it.equals(target, ignoreCase = true) }
        }

        fun openNotificationListenerSettingsIntent(): Intent =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
