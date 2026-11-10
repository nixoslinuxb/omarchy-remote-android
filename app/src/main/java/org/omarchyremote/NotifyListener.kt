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

    private val pushExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var pushRunning = false
    private var pushAgain = false

    override fun onListenerConnected() {
        NotificationBridge.register(this)
        pushAll()
    }

    override fun onListenerDisconnected() {
        NotificationBridge.unregister(this)
    }

    override fun onDestroy() {
        pushExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        pushAll()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        pushAll()
    }

    /** Sends the currently visible notifications to the computer. */
    fun requestPush() = pushAll()

    private fun pushAll() {
        val items = ArrayList<PhoneNotification>()
        val active = try {
            activeNotifications
        } catch (error: Throwable) {
            emptyArray<StatusBarNotification>()
        }
        for (sbn in active) {
            val content = messagingContent(sbn) ?: continue
            val notification = sbn.notification
            items.add(
                PhoneNotification(
                    key = sbn.key,
                    app = appLabel(sbn),
                    title = content.first,
                    text = content.second,
                    // Only advertise the actions the notification actually has.
                    // The desktop used to draw Reply/Mark read on every card,
                    // including calendar reminders that support neither.
                    canReply = notification != null && replyAction(notification) != null,
                    canRead = notification != null && readAction(notification) != null,
                )
            )
        }
        val target = NotificationBridge.client ?: return

        // Notification bursts (progress cards, group updates) used to start one
        // thread and HTTP request each. Serialize them and coalesce the queue.
        synchronized(this) {
            if (pushRunning) {
                pushAgain = true
                return
            }
            pushRunning = true
        }
        if (pushExecutor.isShutdown) return
        pushExecutor.execute {
            try {
                runCatching { target.pushNotifications(items) }
            } finally {
                val again = synchronized(this) {
                    pushRunning = false
                    pushAgain.also { pushAgain = false }
                }
                if (again) pushAll()
            }
        }
    }

    private fun appLabel(sbn: StatusBarNotification): String {
        val pm = packageManager
        return runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
    }

    /**
     * Anything that reads like a message: a title or body, not our own
     * notification, not an ongoing/media/system-summary card. A reply action is
     * preferred but not required — the reply button simply does nothing when
     * the sending app does not expose one.
     */
    private fun messagingContent(sbn: StatusBarNotification): Pair<String, String>? {
        if (sbn.packageName == packageName) return null
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null

        val flags = notification.flags
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) return null
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return null

        // Only messages belong on the computer. Forwarding every notification
        // with a title/text also sent OTPs, bank alerts, email previews, and
        // password-manager cards over the LAN.
        val messageLike = isMessageLike(notification)
        val smsPackage = isSmsPackage(sbn.packageName)
        if (!messageLike && !smsPackage) return null

        val title = (extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))
            ?.toString().orEmpty().trim()
        val text = (
            extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)
            )?.toString().orEmpty().trim()

        if (title.isBlank() && text.isBlank()) {
            // LineageOS Messaging posts a custom RemoteViews notification with no
            // title/text extras. Android's resource isolation blocks inflating
            // another app's layout, so the body is read from the SMS store when
            // that permission is granted; otherwise a placeholder is forwarded so
            // the message still reaches the computer and can be answered.
            remoteViewText(notification)?.let { return it }
            // Never attach the newest SMS to an unrelated notification. Only
            // the SMS app's own custom-layout card may use this fallback.
            if (smsPackage) latestSmsText()?.let { return it }
            if (messageLike) {
                return appLabel(sbn) to "New message"
            }
            return null
        }
        // Skip the "3 new messages" bundle card; the individual ones carry text.
        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        if (isGroup && text.isBlank()) return null

        return title.ifBlank { appLabel(sbn) } to text
    }

    /** Category "msg", or any notification offering a text reply. */
    private fun isMessageLike(notification: Notification): Boolean {
        if (notification.category == Notification.CATEGORY_MESSAGE) return true
        return replyAction(notification) != null
    }

    /** The default SMS app, or a package name that clearly belongs to SMS/MMS. */
    private fun isSmsPackage(packageName: String): Boolean {
        val default = android.provider.Telephony.Sms.getDefaultSmsPackage(this)
        if (default != null && packageName == default) return true
        val lower = packageName.lowercase(java.util.Locale.ROOT)
        return lower.contains("sms") || lower.contains("mms") || lower.contains("messaging")
    }

    /**
     * Newest inbox message, used for apps whose notification text is hidden in a
     * custom layout. Only valid with READ_SMS; returns null otherwise.
     */
    private fun latestSmsText(): Pair<String, String>? {
        val granted = checkSelfPermission(android.Manifest.permission.READ_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        val projection = arrayOf(
            android.provider.Telephony.Sms.ADDRESS,
            android.provider.Telephony.Sms.BODY,
            android.provider.Telephony.Sms.DATE,
        )
        return try {
            contentResolver.query(
                android.provider.Telephony.Sms.Inbox.CONTENT_URI,
                projection, null, null,
                android.provider.Telephony.Sms.DEFAULT_SORT_ORDER,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val address = cursor.getString(0).orEmpty()
                val body = cursor.getString(1).orEmpty().trim()
                val date = cursor.getLong(2)
                // Ignore an old message that has nothing to do with the event.
                if (body.isEmpty()) return null
                if (System.currentTimeMillis() - date > 5 * 60 * 1000L) return null
                address to body
            }
        } catch (error: Exception) {
            null
        }
    }

    /**
     * Pulls the visible strings out of a custom notification layout.
     *
     * Notifications whose whole content is a RemoteViews leave `android.title`
     * and `android.text` null. Inflating the layout is the only way to see the
     * text; it is applied to a throwaway parent so nothing is ever shown.
     */
    @Suppress("DEPRECATION")   // the only API that exposes custom notification text
    private fun remoteViewText(notification: Notification): Pair<String, String>? {
        val candidates = listOfNotNull(notification.bigContentView, notification.contentView)
        for (view in candidates) {
            val lines = runCatching {
                val parent = android.widget.FrameLayout(this)
                val applied = view.apply(this, parent)
                collectText(applied)
            }.getOrNull().orEmpty()

            val visible = lines.filter { it.isNotBlank() }
            if (visible.isEmpty()) continue
            if (visible.size == 1) continue          // usually just the app name
            // First line is the sender/title, the rest is the message body.
            return visible.first() to visible.drop(1).joinToString(" ")
        }
        return null
    }

    private fun collectText(view: android.view.View): List<String> {
        val out = ArrayList<String>()
        fun walk(node: android.view.View) {
            if (node.visibility != android.view.View.VISIBLE) return
            if (node is android.widget.TextView) {
                node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            }
            if (node is android.view.ViewGroup) {
                for (index in 0 until node.childCount) walk(node.getChildAt(index))
            }
        }
        walk(view)
        return out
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

    /**
     * Marks the conversation read.
     *
     * Dismissing the notification only clears it on this phone; messengers keep
     * their own unread state. Both Android and the apps expose a dedicated
     * action, either with the MARK_AS_READ semantic or a label that says so.
     */
    fun markRead(key: String) {
        val notification = find(key)?.notification
        val chosen = notification?.let { readAction(it) }
        if (chosen != null) {
            val sent = runCatching<Unit> { chosen.actionIntent.send() }.isSuccess
            if (sent) {
                cancelNotification(key)
                return
            }
        }
        runCatching { cancelNotification(key) }
    }

    /** The notification's own Mark-as-read action, if it exposes one. */
    private fun readAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        val semantic = actions.firstOrNull {
            it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ
        }
        if (semantic != null) return semantic
        return actions.firstOrNull { action ->
            val label = action.title?.toString()
                ?.trim()
                ?.trimEnd('.', '…')
                ?.lowercase(java.util.Locale.ROOT)
                .orEmpty()
            // Exact labels only. A substring match on "read" also matched
            // "Unread", "Read aloud", and "Forward", which are not mark-read.
            label == "mark as read" || label == "mark read" ||
                label == "read" || label == "seen" || label == "opened" ||
                label == "okundu" || label == "görüldü" ||
                label.startsWith("mark as read") || label.startsWith("mark read")
        }
    }

    private fun find(key: String): StatusBarNotification? {
        return try {
            activeNotifications.firstOrNull { it.key == key }
        } catch (error: Throwable) {
            null
        }
    }
}
