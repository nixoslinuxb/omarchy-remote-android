package org.omarchyremote

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat

/**
 * Rings and vibrates when the computer asks to find this phone. Plays the
 * alarm/ringtone in a loop and shows a notification with a Stop action; stops
 * on its own after a minute and tells the computer the ring ended.
 */
class RingService : Service() {

    companion object {
        private const val CHANNEL = "ring"
        private const val NOTIF_ID = 4201
        private const val RING_MS = 60_000L
        private const val ACTION_RING = "org.omarchyremote.ring.RING"
        private const val ACTION_STOP = "org.omarchyremote.ring.STOP"
        private const val EXTRA_ID = "ringId"

        @Volatile
        var ringing = false

        fun start(context: Context, ringId: String) {
            val intent = Intent(context, RingService::class.java)
                .setAction(ACTION_RING)
                .putExtra(EXTRA_ID, ringId)
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RingService::class.java))
        }
    }

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var ringId: String = ""
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { finish() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                finish()
                return START_NOT_STICKY
            }
            else -> {
                val id = intent?.getStringExtra(EXTRA_ID).orEmpty()
                if (id.isNotEmpty()) ringId = id
                if (!ringing) {
                    ringing = true
                    startForeground(NOTIF_ID, buildNotification())
                    play()
                    vibrate()
                    handler.postDelayed(timeout, RING_MS)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun channel(): String {
        val system = getSystemService(NotificationManager::class.java)
        system?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Find phone", NotificationManager.IMPORTANCE_HIGH)
        )
        return CHANNEL
    }

    private fun buildNotification(): android.app.Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, RingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, channel())
            .setSmallIcon(R.drawable.ic_splash_logo)
            .setContentTitle("Phone ringing")
            .setContentText("Your computer is finding this phone")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .addAction(0, "Stop", stop)
            .build()
    }

    private fun play() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: return
        runCatching {
            val media = MediaPlayer()
            media.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            media.setDataSource(this, uri)
            media.isLooping = true
            media.prepare()
            media.start()
            player = media
        }
    }

    private fun vibrate() {
        runCatching {
            val device = getSystemService(Vibrator::class.java) ?: return
            vibrator = device
            val pattern = longArrayOf(0, 800, 500, 800, 500)
            device.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun finish() {
        if (!ringing && ringId.isEmpty() && player == null) {
            stopSelf()
            return
        }
        ringing = false
        handler.removeCallbacks(timeout)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        val id = ringId
        ringId = ""
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
        if (id.isNotEmpty()) {
            Thread {
                val pairing = PairingStore.load(applicationContext) ?: return@Thread
                runCatching { RemoteClient(pairing).stopRing(id) }
            }.start()
        }
    }

    override fun onDestroy() {
        ringing = false
        handler.removeCallbacks(timeout)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
