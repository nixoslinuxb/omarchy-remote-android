package org.omarchyremote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.provider.Settings
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import android.view.WindowManager
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okio.BufferedSink
import okio.BufferedSource
import org.json.JSONObject

/**
 * The phone half of the mirror window.
 *
 * Captures this screen with MediaProjection, encodes it to H.264 with a
 * MediaCodec surface and streams the elementary stream to the paired computer
 * over the existing pinned TLS connection. Input events come back on a second
 * long-lived request and are typed by [MirrorInput].
 *
 * This replaces adb and scrcpy entirely: nothing here needs a cable, a debug
 * bridge, or a second daemon. The only thing the user grants is the system's
 * own screen-capture consent, once per session, and (for control) the
 * accessibility service.
 */
class MirrorService : Service() {

    companion object {
        const val TAG = "OmarchyMirror"
        const val ACTION_START = "org.omarchyremote.MIRROR_START"
        const val ACTION_STOP = "org.omarchyremote.MIRROR_STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_FPS = "fps"
        const val EXTRA_BITRATE = "bitrate"
        const val EXTRA_CODEC = "codec"
        // Defaults when the computer does not ask for anything specific.
        // 60 fps matches what the panel can actually show; the bitrate is high
        // enough that H.265 at 60 fps does not turn into mush on motion.
        const val DEFAULT_FPS = 60
        const val DEFAULT_BITRATE = 12_000_000
        private const val CHANNEL = "mirror"
        private const val NOTIFICATION_ID = 42
        private const val NOTIFICATION_CONTROL = 43

        @Volatile
        var streaming: Boolean = false
            private set

        /** True while screen-capture consent from an earlier start is usable. */
        @Volatile
        var hasProjection: Boolean = false
            private set

        /** Which source is actually being mirrored right now: screen/camera. */
        @Volatile
        var streamingSource: String = ""
            private set

        @Volatile
        var lastError: String? = null
            private set

        fun start(
            context: Context,
            resultCode: Int,
            data: Intent,
            fps: Int = DEFAULT_FPS,
            bitrate: Int = DEFAULT_BITRATE,
            codec: String = "auto",
        ) {
            val intent = Intent(context, MirrorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_SOURCE, "screen")
                putExtra(EXTRA_FPS, fps)
                putExtra(EXTRA_BITRATE, bitrate)
                putExtra(EXTRA_CODEC, codec)
            }
            runCatching { context.startForegroundService(intent) }
        }

        /** Camera mirror: no screen-capture consent and no projection. */
        fun startCamera(
            context: Context,
            fps: Int = DEFAULT_FPS,
            bitrate: Int = DEFAULT_BITRATE,
            codec: String = "auto",
        ) {
            val intent = Intent(context, MirrorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SOURCE, "camera")
                putExtra(EXTRA_FPS, fps)
                putExtra(EXTRA_BITRATE, bitrate)
                putExtra(EXTRA_CODEC, codec)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, MirrorService::class.java).apply { action = ACTION_STOP }
            )
        }
    }

    private var engine: MirrorEngine? = null
    private var camera: MirrorCamera? = null
    /** Screen-capture consent, kept alive across camera switches. */
    private var projection: MediaProjection? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        worker = HandlerThread("mirror").also { it.start() }
        handler = Handler(worker!!.looper)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val source = intent.getStringExtra(EXTRA_SOURCE) ?: "screen"
                // A start for the source that is already streaming is a no-op:
                // the polling loop and the activity can both ask for a switch.
                if (streaming && streamingSource == source) return START_NOT_STICKY
                val fps = intent.getIntExtra(EXTRA_FPS, DEFAULT_FPS)
                    .coerceIn(15, 120)
                val bitrate = intent.getIntExtra(EXTRA_BITRATE, DEFAULT_BITRATE)
                    .coerceIn(2_000_000, 60_000_000)
                val codec = intent.getStringExtra(EXTRA_CODEC) ?: "auto"
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                @Suppress("DEPRECATION")
                val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
                val pairing = PairingStore.load(this)
                if (pairing == null) {
                    lastError = "Mirroring needs a paired computer"
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (source == "camera") {
                    val granted = checkSelfPermission(android.Manifest.permission.CAMERA) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        lastError = "Camera permission is not granted"
                        notifyProblem("Open Omarchy Remote and allow the camera")
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    if (!startForegroundForMirror(camera = true)) {
                        return START_NOT_STICKY
                    }
                    // Release everything, projection included. Reusing a
                    // projection whose VirtualDisplay was released produces a
                    // black picture (the system still calls it current), so the
                    // way back asks for consent again instead of showing black.
                    stopEngine(notifyComputer = false)
                    val active = MirrorCamera(this, RemoteClient(pairing), fps, bitrate, codec) { reason ->
                        // A camera that dies after a successful start must not
                        // look like "the app crashed": log it, keep the service
                        // alive so the user can switch back to the screen.
                        Log.w(TAG, "camera stopped: $reason")
                        lastError = reason
                        if (!streaming) {
                            notifyProblem("Camera: $reason")
                            stopSelf()
                        }
                    }
                    camera = active
                    if (!active.start()) {
                        lastError = active.lastError.ifBlank { "Camera unavailable" }
                        notifyProblem("Camera: ${active.lastError.ifBlank { "could not be opened" }}")
                        stopEngine()
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    streaming = true
                    streamingSource = "camera"
                    lastError = null
                    Log.i(TAG, "camera mirror started for ${pairing.host}")
                    return START_NOT_STICKY
                }
                if (data == null && projection == null) {
                    lastError = "Screen capture was not granted"
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!startForegroundForMirror()) {
                    return START_NOT_STICKY
                }
                // Reuse the live consent after a camera round-trip; only ask the
                // system for a new one when there is none.
                val reused = projection
                val obtained = reused ?: getSystemService(MediaProjectionManager::class.java)
                    ?.getMediaProjection(code, data ?: Intent())
                if (obtained == null) {
                    lastError = "Screen capture was not granted"
                    stopSelf()
                    return START_NOT_STICKY
                }
                projection = obtained
                hasProjection = true
                stopEngine(notifyComputer = false, keepProjection = true)
                val created = MirrorEngine(this, obtained, pairing, fps, bitrate, codec) { reason ->
                    lastError = reason
                    stopSelf()
                }
                engine = created
                val started = runCatching { created.start() }
                if (started.isFailure || engine === created && !created.isRunning()) {
                    // The system invalidated the reused consent: releasing the
                    // VirtualDisplay when the camera took over makes it
                    // non-current. Say what to do instead of dying.
                    hasProjection = false
                    projection = null
                    runCatching { created.stop() }
                    engine = null
                    lastError = "Screen capture permission expired"
                    notifyProblem("Open Omarchy Remote and allow screen capture")
                    stopSelf()
                    return START_NOT_STICKY
                }
                streaming = true
                streamingSource = "screen"
                lastError = null
                Log.i(TAG, "mirror started for ${pairing.host}:${pairing.port}")
                // Without the accessibility service the window shows the
                // screen but clicks and typing do nothing, which looks like a
                // broken mirror. Say so where the user will see it.
                if (!MirrorInput.available()) notifyControlMissing()
            }
            ACTION_STOP -> {
                stopEngine()
                stopSelf()
            }
        }
        // The stream is the service; there is nothing to restart on its own.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopEngine()
        streaming = false
        handler?.post { worker?.quitSafely() }
        worker = null
        super.onDestroy()
    }

    private fun notifyControlMissing() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            this,
            2,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.mirror_control_missing))
            .setContentText(getString(R.string.mirror_control_missing_detail))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_CONTROL, notification)
    }

    /** A short, dismissable notice for a mirror problem the user must fix. */
    private fun notifyProblem(detail: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            this,
            3,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Mirror unavailable")
            .setContentText(detail)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_CONTROL + 1, notification) }
    }

    /**
     * Releases the capture engines.
     *
     * `notifyComputer = false` is for a source switch: the computer asked for
     * the *other* source, so telling it "the mirror stopped" killed the window
     * we were about to serve.
     */
    private fun stopEngine(
        notifyComputer: Boolean = true,
        keepProjection: Boolean = false,
    ) {
        streamingSource = ""
        // Never leave the panel dark after the mirror ends; the screen-off
        // toggle only exists for the duration of a mirror.
        if (ScreenPower.isOff) ScreenPower.set(true)
        val wasStreaming = (engine != null || camera != null)
        camera?.stop()
        camera = null
        engine?.stop(keepProjection = keepProjection)
        engine = null
        if (!keepProjection) {
            Log.i(TAG, "stopEngine: stopping projection", Throwable("caller"))
            runCatching { projection?.stop() }
            projection = null
            hasProjection = false
        }
        streaming = false
        if (wasStreaming && notifyComputer) {
            // Stopped from the phone (notification action or "Stop sharing"):
            // close the window on the computer too, which would otherwise sit
            // there showing the last frame.
            val pairing = PairingStore.load(this) ?: return
            Thread {
                val client = RemoteClient(pairing)
                try {
                    runCatching { client.stopMirror() }
                } finally {
                    client.close()
                }
            }.start()
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.mirror_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.mirror_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundForMirror(camera: Boolean = false): Boolean {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, MirrorService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.mirror_running))
            .setContentText(getString(R.string.mirror_running_detail))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.mirror_stop), stop).build()
            )
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (camera) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            // Throwing here killed the whole process, which looked like "the
            // mirror crashed". Report it instead.
            val started = runCatching { startForeground(NOTIFICATION_ID, notification, type) }
            if (started.isFailure) {
                lastError = started.exceptionOrNull()?.message
                    ?: "This Android version refused the mirror service"
                notifyProblem("Open Omarchy Remote and try again")
                stopSelf()
                return false
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return true
    }
}

/** Capture, encode, send. One instance per granted projection. */
private class MirrorEngine(
    private val context: Context,
    private val projection: MediaProjection,
    private val pairing: Pairing,
    requestedFps: Int = MirrorService.DEFAULT_FPS,
    requestedBitrate: Int = MirrorService.DEFAULT_BITRATE,
    private val codecChoice: String = "auto",
    private val onFatal: (String) -> Unit,
) {
    private companion object {
        const val TAG = MirrorService.TAG
        // H.265 is the point: every phone that runs Android 16 has a hardware
        // HEVC encoder, and at the same quality it needs roughly half the
        // bitrate of H.264. The codec actually used is written into the stream
        // header so the viewer picks the matching decoder.
        val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
        val AVC = MediaFormat.MIMETYPE_VIDEO_AVC
        val AV1 = MediaFormat.MIMETYPE_VIDEO_AV1
        const val I_FRAME_SECONDS = 1
        const val CAPTURE_LONG_EDGE = 1600
    }

    // Adaptive ladder: the requested fps/bitrate is the ceiling; when the
    // link cannot keep up the phone steps down instead of building delay.
    private val ladder = MirrorQualityLadder(requestedFps, requestedBitrate)
    private val fps: Int
        get() = ladder.fps
    private val bitrate: Int
        get() = ladder.bitrate

    private val client = RemoteClient(pairing)
    // Latency-first queue: the encoder never blocks on a slow link; overflow
    // drops queued frames and resumes from a freshly requested keyframe.
    private val queue = MirrorFrameQueue(MirrorFrameQueue.DEFAULT_CAPACITY)
    private val inputThread = HandlerThread("mirror-input").also { it.start() }

    @Volatile
    private var stopped = false

    private var codec: MediaCodec? = null
    private var codecName: String? = null
    private var mime: String = MediaFormat.MIMETYPE_VIDEO_HEVC
    private var display: VirtualDisplay? = null
    private var size: Point = Point(0, 0)
    private var uploadCall: Call? = null
    private var inputCall: Call? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var projectionCallback: MediaProjection.Callback? = null

    private var audio: MirrorAudio? = null
    private var lastKeyRequestAt = 0L
    private var keyframeWaits = 0

    @Volatile
    private var lastClipboard: String? = null

    private val codecThread = mirrorThread("mirror-codec") { drainLoop() }
    private val uploadThread = mirrorThread("mirror-upload") { uploadLoop() }
    private val readerThread = mirrorThread("mirror-reader") { inputLoop() }
    private val clipboardThread = mirrorThread("mirror-clipboard") { clipboardLoop() }

    @Volatile
    private var alive = false

    fun isRunning(): Boolean = alive

    fun start() {
        projectionCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                // The user pressed "Stop sharing" or the system revoked it.
                stop()
            }
        }
        projection.registerCallback(projectionCallback!!, Handler(inputThread.looper))

        size = captureSize(screenSize())
        startEncoder(size)
        alive = true
        // Best effort: a device or an app that forbids playback capture simply
        // leaves the mirror silent.
        val captured = MirrorAudio(projection, client) { reason ->
            Log.w(TAG, "audio unavailable: $reason")
        }
        if (captured.start()) {
            audio = captured
        } else {
            captured.stop()
        }
        codecThread.start()
        uploadThread.start()
        readerThread.start()
        clipboardThread.start()
        watchRotation()
    }

    /**
     * @param keepProjection leave the MediaProjection alive. Screen capture
     * consent is granted once per session and its dialog can only be opened
     * from a foreground activity, so switching to the camera and back must not
     * tear the projection down: the phone would need a new dialog the app
     * cannot show while it is in the background.
     */
    fun stop(keepProjection: Boolean = false) {
        if (stopped) return
        stopped = true
        alive = false
        displayListener?.let {
            runCatching {
                context.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(it)
            }
        }
        displayListener = null
        if (!keepProjection) {
            // Removing the callback without stopping the projection leaks the
            // capture session on some builds; stop it first, then forget it.
            Log.i(TAG, "engine stop: stopping projection", Throwable("caller"))
            runCatching { projection.stop() }
            projectionCallback?.let { runCatching { projection.unregisterCallback(it) } }
            projectionCallback = null
        }
        // The callback belongs to the engine; always forget it so a later
        // engine can register its own.
        projectionCallback = null
        audio?.stop()
        audio = null
        stopEncoder()
        uploadCall?.cancel()
        inputCall?.cancel()
        queue.reset()
        runCatching { inputThread.quitSafely() }
        runCatching { client.close() }
        codecThread.interrupt()
        uploadThread.interrupt()
        readerThread.interrupt()
        clipboardThread.interrupt()
        if (ScreenPower.isOff) ScreenPower.set(true)
    }

    /**
     * Mirrors clipboard changes made on the phone back to the computer while a
     * screen mirror is open. Reading the clipboard in the background needs the
     * enabled accessibility service; without it this quietly does nothing.
     */
    private fun clipboardLoop() {
        while (!stopped) {
            val injector = MirrorInput.instance
            if (injector == null) {
                Thread.sleep(1_000)
                continue
            }
            val text = injector.clipboardText()
            if (text != null) {
                if (lastClipboard == null) {
                    // Start from what is already there; only changes cross.
                    lastClipboard = text
                } else if (text.isNotEmpty() && text != lastClipboard) {
                    lastClipboard = text
                    runCatching { client.sendMirrorClipboard(text) }
                        .onFailure { Log.w(TAG, "clipboard upload failed: ${it.message}") }
                }
            }
            Thread.sleep(700)
        }
    }

    private fun screenSize(): Point {
        val manager = context.getSystemService(WindowManager::class.java)
        val bounds = manager?.currentWindowMetrics?.bounds
        return if (bounds == null) {
            val metrics = context.resources.displayMetrics
            Point(metrics.widthPixels, metrics.heightPixels)
        } else {
            Point(bounds.width(), bounds.height())
        }
    }

    /**
     * The best hardware encoder for this device, HEVC first.
     *
     * MediaCodec.createEncoderByType() is allowed to return a software codec,
     * and a software HEVC encoder cannot keep up with a mirror at 30 fps while
     * the phone is also busy. Ask the codec list for one that is hardware
     * accelerated, then create that exact codec by name.
     */
    private fun preferredMimes(): List<String> = when (codecChoice.lowercase()) {
        "h264" -> listOf(AVC)
        "hevc" -> listOf(HEVC)
        "av1" -> listOf(AV1, HEVC, AVC)
        else -> listOf(HEVC, AV1, AVC)
    }

    private fun pickEncoder(): Pair<MediaCodec, String> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (candidate in preferredMimes()) {
            val encoders = list.codecInfos.filter { info ->
                info.isEncoder && info.isHardwareAccelerated &&
                    info.supportedTypes.any { it.equals(candidate, ignoreCase = true) }
            }
            // Prefer an encoder that advertises FEATURE_LowLatency: it uses
            // smaller internal buffers and returns frames sooner.
            val lowLatency = encoders.firstOrNull { info ->
                runCatching {
                    info.getCapabilitiesForType(candidate)
                        .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
                }.getOrDefault(false)
            }
            val hardware = lowLatency ?: encoders.firstOrNull()
            if (hardware != null) {
                val created = runCatching { MediaCodec.createByCodecName(hardware.name) }
                if (created.isSuccess) {
                    Log.i(TAG, "encoder ${hardware.name} mime=$candidate " +
                        (if (lowLatency != null) "low-latency" else "standard"))
                    return created.getOrThrow() to candidate
                }
            }
        }
        // No hardware encoder for either format: fall back to whatever the
        // platform offers rather than leaving the mirror without video.
        for (candidate in preferredMimes()) {
            val created = runCatching {
                MediaCodec.createEncoderByType(candidate)
            }
            if (created.isSuccess) {
                Log.w(TAG, "no hardware encoder for $candidate; using software")
                return created.getOrThrow() to candidate
            }
        }
        throw IllegalStateException("No H.265 or H.264 encoder on this device")
    }

    private fun startEncoder(target: Point) {
        val (created, selectedMime) = pickEncoder()
        mime = selectedMime
        codecName = created.name
        fun buildFormat(lowLatency: Boolean): MediaFormat =
            MediaFormat.createVideoFormat(mime, target.x, target.y).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                // Give the encoder headroom to absorb a burst instead of dropping
                // to a lower rate the moment the picture moves.
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_SECONDS)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                )
                // A still screen must not stall the decoder waiting for a frame.
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
                // Repeat SPS/PPS/VPS in front of every keyframe so a decoder that
                // joins late, or one that lost a packet, can resynchronise.
                setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                // Realtime hints: the encoder is told the rate it really has to
                // sustain and asked for zero frames of latency, so it does not
                // sit on a frame to fill a batch.
                runCatching { setInteger(MediaFormat.KEY_PRIORITY, 0) }
                runCatching { setInteger(MediaFormat.KEY_OPERATING_RATE, fps) }
                runCatching { setInteger(MediaFormat.KEY_LATENCY, 0) }
                if (lowLatency) runCatching { setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0) }
            }
        try {
            created.configure(buildFormat(lowLatency = true), null, null,
                MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (error: Exception) {
            // Some encoders reject max-b-frames; the base format still works.
            Log.i(TAG, "encoder refused low-latency format: ${error.message}")
            created.configure(buildFormat(lowLatency = false), null, null,
                MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        val surface = created.createInputSurface()
        created.start()
        Log.i(TAG, "encoder $codecName mime=$mime ${target.x}x${target.y}")

        // Density follows the capture scale so Android lays the UI out for the
        // smaller virtual display exactly as it would for the real screen.
        val realDensity = context.resources.displayMetrics.densityDpi
        val realLong = maxOf(screenSize().x, screenSize().y)
        val density = if (realLong > target.x && realLong > target.y) {
            (realDensity.toLong() * maxOf(target.x, target.y) / realLong).toInt().coerceAtLeast(120)
        } else realDensity
        display = projection.createVirtualDisplay(
            "omarchy-mirror",
            target.x,
            target.y,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            surface,
            null,
            Handler(inputThread.looper),
        )
        codec = created
    }

    /** Asks the hardware encoder for an IDR on its next output. */
    fun requestKeyframe() {
        val active = codec ?: return
        runCatching {
            active.setParameters(Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        }.onFailure { Log.w(TAG, "keyframe request failed: ${it.message}") }
    }

    /**
     * Capture size for the virtual display: the phone's real screen, capped
     * so the encoder keeps up. Encoding 1220x2712 at 60 fps made the MTK HEVC
     * encoder drop to ~28 fps (every frame slow); 1600 px on the long edge
     * holds the requested frame rate and the viewer scales it back up to the
     * window size anyway. Touch coordinates are fractions of the screen, so
     * the smaller capture does not change input mapping.
     */
    private fun captureSize(real: Point): Point {
        val longEdge = maxOf(real.x, real.y)
        if (longEdge <= CAPTURE_LONG_EDGE) return real
        val scale = CAPTURE_LONG_EDGE.toDouble() / longEdge
        val w = (real.x * scale).toInt() and 1.inv()
        val h = (real.y * scale).toInt() and 1.inv()
        return Point(maxOf(2, w), maxOf(2, h))
    }

    private fun stopEncoder() {
        display?.release()
        display = null
        codec?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        codec = null
    }

    /** Rotation changes the capture size; the encoder has to be rebuilt. */
    private fun watchRotation() {
        val manager = context.getSystemService(DisplayManager::class.java) ?: return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (stopped) return
                val current = captureSize(screenSize())
                if (current == size) return
                size = current
                synchronized(this@MirrorEngine) {
                    // Everything queued is for the old geometry; a decoder that
                    // got half of it would desynchronise.
                    queue.reset()
                    stopEncoder()
                    runCatching { startEncoder(current) }
                    // A new stream carries the new size in its header line.
                    runCatching { uploadCall?.cancel() }
                }
            }
        }
        displayListener = listener
        manager.registerDisplayListener(listener, Handler(inputThread.looper))
    }

    private fun drainLoop() {
        val info = MediaCodec.BufferInfo()
        while (!stopped) {
            val active = codec
            if (active == null) {
                // The encoder is being rebuilt for a rotation; do not spin.
                Thread.sleep(20)
                continue
            }
            val index = try {
                active.dequeueOutputBuffer(info, 10_000)
            } catch (error: IllegalStateException) {
                // The codec was rebuilt under us; the new one will pick up.
                continue
            }
            if (index < 0) continue
            try {
                if (info.size > 0) {
                    val buffer = active.getOutputBuffer(index) ?: continue
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val chunk = ByteArray(info.size)
                    buffer.get(chunk)
                    val flags = info.flags
                    val frame = EncodedFrame(
                        data = chunk,
                        isKeyframe = flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0,
                        isConfig = flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0,
                    )
                    // Never block the encoder on a slow link. Overflow clears
                    // the queue and requests a fresh keyframe; frames are then
                    // dropped until it arrives, so the decoder never sees a
                    // P-frame whose references are gone.
                    val outcome = queue.offer(frame)
                    if (outcome == MirrorFrameQueue.Outcome.KEYFRAME_ACCEPTED) {
                        if (keyframeWaits > 0) Log.i(TAG, "stream resumed on keyframe")
                        keyframeWaits = 0
                    } else if (outcome == MirrorFrameQueue.Outcome.REQUEST_KEYFRAME ||
                        queue.awaitingKeyframe) {
                        if (outcome == MirrorFrameQueue.Outcome.REQUEST_KEYFRAME) {
                            onCongestion()
                        }
                        val now = System.nanoTime() / 1_000_000
                        if (now - lastKeyRequestAt >= 500) {
                            lastKeyRequestAt = now
                            requestKeyframe()
                        }
                        // Some hardware encoders ignore sync-frame requests
                        // (they accepted the call and never emitted an IDR).
                        // Waiting forever left the mirror frozen on the last
                        // picture while input still worked, so after a few
                        // seconds rebuild the encoder: a fresh encoder always
                        // starts with an IDR and the stream recovers.
                        if (queue.awaitingKeyframe && queue.awaitingSince > 0 &&
                            now - queue.awaitingSince > 2_500) {
                            keyframeWaits++
                            Log.w(TAG, "no keyframe for 2.5 s; rebuilding the encoder")
                            synchronized(this@MirrorEngine) {
                                queue.reset()
                                stopEncoder()
                                runCatching { startEncoder(size) }
                                    .onFailure { Log.w(TAG, "encoder rebuild failed", it) }
                            }
                        }
                    }
                }
            } finally {
                runCatching { active.releaseOutputBuffer(index, false) }
            }
        }
    }

    /**
     * The link could not keep up (the queue overflowed and dropped frames).
     * Step the quality down instead of letting TCP back-pressure build delay:
     * lower fps and bitrate, rebuild the encoder and restart the upload so the
     * new stream header carries the new frame rate. A long calm period steps
     * back up toward the requested ceiling.
     */
    private fun onCongestion() {
        val now = System.nanoTime() / 1_000_000
        synchronized(ladder) {
            val oldFps = fps
            val oldBitrate = bitrate
            if (ladder.onOverflow(now)) {
                Log.i(TAG, "link slow: quality ${oldFps}fps/${oldBitrate / 1_000_000}Mbps -> " +
                    "${fps}fps/${bitrate / 1_000_000}Mbps")
                restartForQualityLocked()
            }
        }
    }

    /** Steps quality back up when the link has been calm for a while. */
    private fun maybeRecoverQuality() {
        val now = System.nanoTime() / 1_000_000
        synchronized(ladder) {
            if (ladder.onCalm(now)) {
                Log.i(TAG, "link calm: quality back to ${fps}fps/${bitrate / 1_000_000}Mbps")
                restartForQualityLocked()
            }
        }
    }

    /** Rebuilds the encoder with the current fps/bitrate and restarts the upload. */
    private fun restartForQualityLocked() {
        Thread {
            synchronized(this@MirrorEngine) {
                if (stopped) return@synchronized
                queue.reset()
                stopEncoder()
                runCatching { startEncoder(size) }
                    .onFailure { Log.w(TAG, "quality restart failed", it) }
                runCatching { uploadCall?.cancel() }
            }
        }.start()
    }

    private fun uploadLoop() {
        while (!stopped) {
            maybeRecoverQuality()
            val result = runCatching {
                client.streamMirror(
                    register = { uploadCall = it },
                ) { sink -> pump(sink) }
            }
            result.onFailure { Log.w(TAG, "upload ended: ${it.message}", it) }
            if (result.isFailure && !stopped) {
                // A dropped Wi-Fi link must not end the session: pause, then
                // reconnect and keep capturing. The new stream starts on a
                // fresh keyframe.
                queue.reset()
                requestKeyframe()
                Thread.sleep(1_500)
            }
        }
    }

    /** Writes queued H.264 buffers until the link or the capture ends. */
    private fun pump(sink: BufferedSink) {
        // One JSON line up front: the viewer needs the frame size before the
        // first NAL, and a rotation starts a brand-new stream with a new size.
        val current = size
        val kind = when {
            mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) -> "hevc"
            mime.equals(MediaFormat.MIMETYPE_VIDEO_AV1, true) -> "av1"
            else -> "h264"
        }
        sink.writeUtf8(
            "{\"w\":${current.x},\"h\":${current.y},\"fps\":$fps,\"codec\":\"$kind\"}\n"
        )
        sink.flush()
        // A fresh upload (new viewer, or a reconnect after a dropped link)
        // starts on a keyframe at once instead of waiting for the periodic one;
        // anything queued before this point belongs to an earlier viewer.
        queue.expectKeyframe()
        lastKeyRequestAt = 0L
        requestKeyframe()
        while (!stopped) {
            val frame = queue.poll(50) ?: continue
            sink.write(frame.data)
            // ~16 KiB per flush: one TLS record can still carry several small
            // NALs, without adding a 64 KiB window of latency to every frame.
            var budget = 16 * 1024 - frame.data.size
            while (budget > 0) {
                val next = queue.pollNow() ?: break
                sink.write(next.data)
                budget -= next.data.size
            }
            sink.flush()
        }
    }

    private fun inputLoop() {
        while (!stopped) {
            val result = runCatching {
                client.readMirrorInput(
                    register = { inputCall = it },
                ) { source -> consumeInput(source) }
            }
            result.onFailure { Log.w(TAG, "input stream ended: ${it.message}", it) }
            if (result.isFailure && !stopped) {
                Thread.sleep(1_000)
            }
        }
    }

    private fun consumeInput(source: BufferedSource) {
        var dropped = 0
        while (!stopped) {
            val line = source.readUtf8Line() ?: break
            if (line.isBlank()) continue
            val event = runCatching { JSONObject(line) }.getOrNull() ?: continue
            val type = event.optString("t")
            // Screen power does not go through the accessibility service: it is
            // a display control on this service, so it works even in view-only
            // mirroring.
            if (type == "screen") {
                ScreenPower.set(event.optBoolean("on", true))
                continue
            }
            // The viewer asks for a keyframe when its decoder lost references
            // or when it just opened the stream; this is a display control on
            // the encoder, so it works even in view-only mirroring.
            if (type == "keyframe") {
                requestKeyframe()
                continue
            }
            // Optional fast input (virtual HID mouse/keyboard): handled before
            // the accessibility path; returns false for legacy events.
            if (MirrorFastInput.handleEvent(event)) continue
            val injector = MirrorInput.instance
            if (injector == null) {
                // Say it once per stream instead of dropping input silently.
                if (dropped++ == 0) {
                    Log.w(TAG, "input received but the accessibility service is off")
                }
                continue
            }
            when (type) {
                "tap" -> injector.tap(
                    event.optDouble("x", .5).toFloat(),
                    event.optDouble("y", .5).toFloat(),
                )
                "longpress" -> injector.longpress(
                    event.optDouble("x", .5).toFloat(),
                    event.optDouble("y", .5).toFloat(),
                )
                "doubletap" -> injector.doubletap(
                    event.optDouble("x", .5).toFloat(),
                    event.optDouble("y", .5).toFloat(),
                )
                "drag" -> injector.drag(
                    event.optDouble("x0", .5).toFloat(),
                    event.optDouble("y0", .5).toFloat(),
                    event.optDouble("x1", .5).toFloat(),
                    event.optDouble("y1", .5).toFloat(),
                    event.optLong("ms", 120),
                )
                "scroll" -> injector.scroll(
                    event.optDouble("x", .5).toFloat(),
                    event.optDouble("y", .5).toFloat(),
                    event.optDouble("dy", 0.2).toFloat(),
                )
                "text" -> injector.text(event.optString("v"))
                "key" -> injector.key(
                    event.optString("v"),
                    event.optBoolean("shift", false),
                )
                "clipboard" -> injector.setClipboard(event.optString("v"))
            }
        }
    }
}
