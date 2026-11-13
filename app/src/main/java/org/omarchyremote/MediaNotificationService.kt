package org.omarchyremote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

/**
 * Keeps the current track in the system media session so the lock screen and the
 * notification shade show transport controls for the computer's player.
 */
class MediaNotificationService : Service() {

    companion object {
        private const val CHANNEL = "now-playing"
        private const val ID = 4101

        @Volatile
        var instance: MediaNotificationService? = null

        @Volatile
        var pending: NowPlaying? = null

        fun update(context: Context, state: NowPlaying?) {
            if (state == null) {
                stop(context)
                return
            }
            pending = state
            // Only start the service once. Calling startForegroundService() on
            // every one-second poll can throw when the app is in the background
            // (screen off), even though the service is already running.
            if (instance == null) {
                val intent = Intent(context, MediaNotificationService::class.java)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                }
            }
            instance?.render(state)
        }

        fun stop(context: Context) {
            pending = null
            context.stopService(Intent(context, MediaNotificationService::class.java))
        }
    }

    private lateinit var session: MediaSession
    private var current: NowPlaying? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        session = MediaSession(this, "omarchy-remote").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = RemoteActions.playPause(true)
                override fun onPause() = RemoteActions.playPause(false)
                override fun onSkipToNext() = RemoteActions.next()
                override fun onSkipToPrevious() = RemoteActions.previous()
                // The lock screen and the shade draw a seek bar from this.
                override fun onSeekTo(pos: Long) = RemoteActions.seekTo(pos)
            })
            // Which screen the system opens when the media control is tapped
            // (HyperOS "dynamic island" pill, lock screen, shade, Bluetooth
            // headset UI). Without this the system had no target and launched
            // an unrelated app such as the browser.
            setSessionActivity(openApp())
            isActive = true
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Now playing", NotificationManager.IMPORTANCE_LOW)
        )
        current = pending
        startForeground(ID, build(current))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = current
        if (state == null) {
            // A system restart after process death has no track to show; do not
            // leave a permanent "Omarchy Remote" foreground notification.
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(ID, build(state))
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        session.isActive = false
        session.release()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun render(state: NowPlaying) {
        current = state
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, state.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, state.artist)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, state.artwork)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, state.lengthMs)
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        // Without this the system shows no scrubber at all.
                        PlaybackState.ACTION_SEEK_TO
                )
                .setBufferedPosition(state.lengthMs)
                .setState(
                    if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    state.positionMs,
                    1f
                )
                .build()
        )
        getSystemService(NotificationManager::class.java).notify(ID, build(state))
    }

    private fun build(state: NowPlaying?): Notification {
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(state?.title?.takeIf { it.isNotBlank() } ?: "Omarchy Remote")
            .setContentText(state?.artist.orEmpty())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openApp())
            .addAction(
                notificationAction(
                    android.R.drawable.ic_media_previous, "Previous",
                    RemoteActionReceiver.PREVIOUS
                )
            )
            .addAction(
                notificationAction(
                    if (state?.isPlaying == true) android.R.drawable.ic_media_pause
                    else android.R.drawable.ic_media_play,
                    if (state?.isPlaying == true) "Pause" else "Play",
                    RemoteActionReceiver.PLAY_PAUSE
                )
            )
            .addAction(
                notificationAction(
                    android.R.drawable.ic_media_next, "Next",
                    RemoteActionReceiver.NEXT
                )
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        state?.artwork?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    /** Tapping the media card returns to this app, never a browser. */
    private fun openApp(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun notificationAction(icon: Int, title: String, command: String): Notification.Action {
        return Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(this, icon),
            title,
            action(command),
        ).build()
    }

    private fun action(command: String): PendingIntent {
        val intent = Intent(this, RemoteActionReceiver::class.java).setAction(command)
        return PendingIntent.getBroadcast(
            this,
            command.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}

/** Bridge the service uses to drive the computer without holding a client. */
object RemoteActions {
    @Volatile var client: RemoteClient? = null

    fun playPause(play: Boolean) = send { it.media("playpause") }
    fun toggle() = send { it.media("playpause") }
    fun next() = send { it.media("next") }
    fun previous() = send { it.media("previous") }
    fun seekTo(positionMs: Long) = send { it.seekTo(positionMs) }

    private fun send(block: (RemoteClient) -> Unit) {
        val target = client ?: return
        Thread { runCatching { block(target) } }.start()
    }
}

class RemoteActionReceiver : android.content.BroadcastReceiver() {
    companion object {
        const val PREVIOUS = "org.omarchyremote.PREVIOUS"
        const val PLAY_PAUSE = "org.omarchyremote.PLAY_PAUSE"
        const val NEXT = "org.omarchyremote.NEXT"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            PREVIOUS -> RemoteActions.previous()
            NEXT -> RemoteActions.next()
            PLAY_PAUSE -> RemoteActions.toggle()
        }
    }
}

data class NowPlaying(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val lengthMs: Long,
    val artwork: Bitmap?,
)
