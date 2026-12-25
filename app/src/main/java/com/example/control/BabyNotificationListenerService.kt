package com.example.control

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificationItem(
    val key: String,
    val appPackage: String,
    val title: String,
    val text: String,
    val postedAt: Long
)

class BabyNotificationListenerService : NotificationListenerService() {
    companion object {
        private var instance: BabyNotificationListenerService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun getActiveSummaries(limit: Int = 8): List<NotificationItem> {
            val svc = instance ?: return emptyList()
            return try {
                svc.activeNotifications
                    ?.sortedByDescending { it.postTime }
                    ?.take(limit)
                    ?.mapNotNull { sbn ->
                        val extras = sbn.notification.extras
                        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                        if (title.isBlank() && text.isBlank()) null
                        else NotificationItem(
                            key = sbn.key,
                            appPackage = sbn.packageName,
                            title = title,
                            text = text,
                            postedAt = sbn.postTime
                        )
                    } ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        instance = null
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {}
    override fun onNotificationRemoved(sbn: StatusBarNotification?) {}
}
