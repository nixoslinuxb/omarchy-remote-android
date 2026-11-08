package org.omarchyremote

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Holds the live notification objects so the remote can reply to them, and the
 * client so the listener can forward new ones to the computer.
 *
 * Reply works through the notification's own RemoteInput action, so the app
 * never needs SMS or messaging permissions.
 */
object NotificationBridge {

    @Volatile
    private var listener: NotifyListener? = null

    @Volatile
    var client: RemoteClient? = null

    fun get(): NotifyListener? = listener
    internal fun register(service: NotifyListener) { listener = service }
    internal fun unregister(service: NotifyListener) {
        if (listener === service) listener = null
    }
}

class NotifyListener : NotificationListenerService() {

    override fun onListenerConnected() {
        NotificationBridge.register(this)
        pushAll()
    }

    override fun onListenerDisconnected() {
        NotificationBridge.unregister(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        pushAll()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        pushAll()
    }

    /** Sends the currently visible messaging notifications to the computer. */
    private fun pushAll() {
        val target = NotificationBridge.client ?: return
        val items = ArrayList<PhoneNotification>()
        val active = try {
            activeNotifications
        } catch (error: Throwable) {
            emptyArray<StatusBarNotification>()
        }
        for (sbn in active) {
            val content = messagingContent(sbn) ?: continue
            items.add(
                PhoneNotification(
                    key = sbn.key,
                    app = appLabel(sbn),
                    title = content.first,
                    text = content.second,
                )
            )
        }
        Thread {
            runCatching { target.pushNotifications(items) }
        }.start()
    }

    private fun appLabel(sbn: StatusBarNotification): String {
        val pm = packageManager
        return runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
    }

    /** Only notifications that carry text and offer a text reply are forwarded. */
    private fun messagingContent(sbn: StatusBarNotification): Pair<String, String>? {
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (
            extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            )?.toString().orEmpty()
        if (title.isBlank() || text.isBlank()) return null
        if (replyAction(notification) == null) return null
        return title to text
    }

    private fun replyAction(notification: Notification): Notification.Action? {
        for (action in notification.actions ?: emptyArray()) {
            val hasReply = action.remoteInputs?.any { it.resultKey != null } == true
            if (hasReply) return action
        }
        return null
    }

    /** Sends the typed text through the notification's own reply action. */
    fun reply(key: String, text: String) {
        if (text.isBlank()) return
        val sbn = find(key) ?: return
        val action = replyAction(sbn.notification ?: return) ?: return
        val intent = android.content.Intent()
        val bundle = android.os.Bundle()
        for (input in action.remoteInputs ?: emptyArray()) {
            bundle.putCharSequence(input.resultKey, text)
        }
        android.app.RemoteInput.addResultsToIntent(action.remoteInputs, intent, bundle)
        runCatching { action.actionIntent.send(this, 0, intent) }
        markRead(key)
    }

    fun markRead(key: String) {
        runCatching { cancelNotification(key) }
    }

    private fun find(key: String): StatusBarNotification? {
        return try {
            activeNotifications.firstOrNull { it.key == key }
        } catch (error: Throwable) {
            null
        }
    }
}
