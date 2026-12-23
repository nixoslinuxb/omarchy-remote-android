package org.omarchyremote

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Real Android notifications for files the computer sends to this phone.
 *
 * The in-app notice disappears with the UI; a transfer can finish while the app
 * is in the background or the screen is off, so completion needs a notification
 * in the shade that survives both.
 */
object TransferNotifier {

    private const val CHANNEL = "transfers"
    private const val CHANNEL_NAME = "File transfers"

    private fun manager(context: Context): NotificationManagerCompat? {
        val system = context.getSystemService(NotificationManager::class.java)
            ?: return null
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        return NotificationManagerCompat.from(context)
    }

    @SuppressLint("MissingPermission")   // guarded by areNotificationsEnabled()
    private fun post(context: Context, id: Int, title: String, body: String) {
        val manager = manager(context) ?: return
        // The user may have denied POST_NOTIFICATIONS; notify() would be a no-op
        // or throw on some OEM builds, so skip quietly.
        if (!manager.areNotificationsEnabled()) return

        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_splash_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            manager.notify(id, notification)
        } catch (error: Throwable) {
            // MIUI and some OEM builds throw instead of silently dropping a
            // notification; log it so a missing card is diagnosable.
            android.util.Log.w("TransferNotifier", "cannot post $id", error)
        }
    }

    fun received(context: Context, name: String) {
        post(context, idFor(name), "File received", name)
    }

    fun failed(context: Context, name: String, reason: String) {
        post(context, idFor(name), "File not received", "$name — $reason")
    }

    /** A transfer broke off; the phone keeps the partial file and retries. */
    fun retrying(context: Context, name: String, progress: String) {
        post(context, idFor(name), "File transfer paused — retrying",
            "$name — $progress")
    }

    /** The computer asked to browse this phone's files while access is off. */
    fun filesAsked(context: Context, who: String) {
        post(context, 4300, "Phone files",
            "$who wants to browse this phone's files — open Omarchy Remote to allow")
    }

    /** One stable id per file, so a retry replaces its own card. */
    private fun idFor(name: String): Int =
        (name.hashCode() and 0x0fffffff).coerceAtLeast(1)
}
