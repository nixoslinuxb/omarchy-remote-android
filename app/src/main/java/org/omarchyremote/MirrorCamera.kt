package org.omarchyremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import okio.BufferedSink
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Camera mirroring.
 *
 * MediaProjection can only capture the screen, so "show me what the camera
 * sees" needs Camera2. Two paths exist because devices differ:
 *
 *  1. **Surface input** — the camera renders straight into the encoder's input
 *     surface. Cheapest, no copy, and what a modern device does.
 *  2. **YUV input** — the camera writes YUV_420_888 frames to an ImageReader
 *     and they are copied into the encoder. Needed when the hardware encoder
 *     refuses a camera surface (this phone answers
 *     `MediaCodec.error_1100`, insufficient resource, for every QTI encoder),
 *     and the only path a software encoder accepts at all.
 *
 * The encoder is tried with Surface first and rebuilt with YUV when that fails,
 * so a device that supports the fast path keeps it.
 */
class MirrorCamera(
    private val context: Context,
    private val client: RemoteClient,
    private val fps: Int = 30,
    private val bitrate: Int = 8_000_000,
    private val codecChoice: String = "auto",
    private val onFatal: (String) -> Unit,
) {
    companion object {
        private const val TAG = "OmarchyMirrorCamera"
        private const val I_FRAME_SECONDS = 1
        private const val TARGET_LONG_EDGE = 1920
        private const val YUV_LONG_EDGE = 1280
    }

    private val queue = LinkedBlockingQueue<ByteArray>(240)
    private val thread = HandlerThread("mirror-camera").also { it.start() }
    private val handler = Handler(thread.looper)

    @Volatile
    private var stopped = false

    @Volatile
    private var running = false

    /** Why the last start failed, shown to the user. */
    @Volatile
    var lastError: String = ""
        private set

    private var sensorOrientation = 90
    private var sensorFront = false
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var codec: MediaCodec? = null
    private var codecSurface: Surface? = null
    private var reader: ImageReader? = null
    private var yuvMode = false
    private var yuvPlanar = false
    private var yuvFlexible = false
    private var size: Size = Size(720, 1280)
    private var mime: String = MediaFormat.MIMETYPE_VIDEO_HEVC
    private var uploadCall = null as okhttp3.Call?

    @Volatile
    private var front = false

    @Volatile
    private var inputCall: okhttp3.Call? = null

    private val codecThread = mirrorThread("mirror-camera-codec") { drainLoop() }
    private val uploadThread = mirrorThread("mirror-camera-upload") { uploadLoop() }
    private val inputThread = mirrorThread("mirror-camera-input") { inputLoop() }

    fun start(): Boolean {
        if (running) return true
        stopped = false
        val opened = openCamera(front)
        if (opened) {
            running = true
            codecThread.start()
            uploadThread.start()
            inputThread.start()
        }
        return opened
    }

    /**
     * Switches between the back and front camera without ending the session.
     * The encoder is rebuilt too and the upload restarted so the new header
     * carries the new rotation/mirror flags.
     */
    @Synchronized
    fun flip(): Boolean {
        if (!running) return start()
        val target = !front
        closeCamera()
        releaseCodec()
        queue.clear()
        val opened = openCamera(target)
        if (!opened) {
            releaseCodec()
            queue.clear()
            val restored = openCamera(front)
            if (!restored) return false
        } else {
            front = target
        }
        runCatching { uploadCall?.cancel() }
        return true
    }

    private fun releaseCodec() {
        codec?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        codec = null
    }

    private fun inputLoop() {
        while (!stopped) {
            val result = runCatching {
                client.readMirrorInput(register = { inputCall = it }) { source -> consumeInput(source) }
            }
            result.onFailure { Log.w(TAG, "camera input stream ended: ${it.message}") }
            if (result.isFailure && !stopped) Thread.sleep(1_000)
        }
    }

    private fun consumeInput(source: okio.BufferedSource) {
        while (!stopped) {
            val line = source.readUtf8Line() ?: break
            if (line.isBlank()) continue
            val event = runCatching { org.json.JSONObject(line) }.getOrNull() ?: continue
            when (event.optString("t")) {
                "flip" -> flip()
                "screen" -> ScreenPower.set(event.optBoolean("on", true))
                "key" -> MirrorInput.instance?.key(
                    event.optString("v"),
                    event.optBoolean("shift", false),
                )
                else -> MirrorFastInput.handleEvent(event)
            }
        }
    }

    // -- camera -------------------------------------------------------------

    @SuppressLint("MissingPermission")   // checked just below as well
    private fun openCamera(useFront: Boolean): Boolean {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.CAMERA) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return fail("camera permission not granted")
        }
        val manager = context.getSystemService(CameraManager::class.java)
            ?: return fail("no CameraManager")
        val facing = if (useFront) CameraCharacteristics.LENS_FACING_FRONT
        else CameraCharacteristics.LENS_FACING_BACK
        val id = runCatching {
            manager.cameraIdList.firstOrNull { candidate ->
                manager.getCameraCharacteristics(candidate)
                    .get(CameraCharacteristics.LENS_FACING) == facing
            } ?: manager.cameraIdList.firstOrNull()
        }.getOrNull() ?: return fail("no camera id")

        val traits = runCatching { manager.getCameraCharacteristics(id) }
            .getOrElse { return fail("characteristics: ${it.message}") }
        // The sensor is mounted rotated; the viewer needs this to turn the
        // picture upright (90 for the back camera on a portrait phone).
        sensorOrientation = traits.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        sensorFront = traits.get(CameraCharacteristics.LENS_FACING) ==
            CameraCharacteristics.LENS_FACING_FRONT
        val map = traits.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return fail("no stream configuration map")

        // Surface path first: it is free. If the encoder refuses it, fall back
        // to YUV, which costs a copy per frame but works where Surface cannot.
        if (openWithInput(manager, id, map, useSurface = true)) return true
        Log.i(TAG, "surface input refused; retrying with YUV (ImageReader)")
        return openWithInput(manager, id, map, useSurface = false)
    }

    @SuppressLint("MissingPermission")   // openCamera() checks CAMERA first
    private fun openWithInput(
        manager: CameraManager,
        id: String,
        map: android.hardware.camera2.params.StreamConfigurationMap,
        useSurface: Boolean,
    ): Boolean {
        val limit = if (useSurface) TARGET_LONG_EDGE else YUV_LONG_EDGE
        val sizes = runCatching {
            if (useSurface) map.getOutputSizes(android.graphics.SurfaceTexture::class.java)
            else map.getOutputSizes(ImageFormat.YUV_420_888)
        }.getOrNull()
        if (sizes.isNullOrEmpty()) return false

        val candidates = sizes
            .filter { maxOf(it.width, it.height) <= limit }
            .sortedByDescending { it.width.toLong() * it.height }
            .take(6)
            .ifEmpty { listOf(sizes.minByOrNull { it.width * it.height }!!) }

        var chosen: Pair<MediaCodec, String>? = null
        var chosenSize: Size? = null
        var lastProblem = ""
        for (candidate in candidates) {
            val created = runCatching { createEncoder(candidate, useSurface) }
            if (created.isSuccess) {
                chosen = created.getOrThrow()
                chosenSize = candidate
                break
            }
            lastProblem = created.exceptionOrNull()?.message ?: "unknown"
        }
        if (chosen == null || chosenSize == null) {
            Log.w(TAG, "no encoder in ${if (useSurface) "surface" else "yuv"} mode: $lastProblem")
            return false
        }

        size = chosenSize
        mime = chosen.second
        codec = chosen.first
        yuvMode = !useSurface

        val target: Surface
        if (useSurface) {
            val input = codecSurface ?: run {
                runCatching { chosen.first.stop(); chosen.first.release() }
                codec = null
                return false
            }
            target = input
        } else {
            val created = runCatching {
                ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 3)
            }.getOrNull() ?: run {
                runCatching { chosen.first.stop(); chosen.first.release() }
                codec = null
                return false
            }
            reader = created
            created.setOnImageAvailableListener({ source ->
                val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                if (yuvFrames == 0L && yuvDropped == 0L) Log.i(TAG, "first image from reader")
                try {
                    feedYuv(image)
                } catch (error: Throwable) {
                    Log.w(TAG, "yuv feed failed", error)
                } finally {
                    runCatching { image.close() }
                }
            }, handler)
            target = created.surface
        }

        val opened = runCatching {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    Log.i(TAG, "camera $id ${size.width}x${size.height} " +
                        (if (yuvMode) "yuv" else "surface"))
                    startSession(camera, target)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    Log.w(TAG, "camera disconnected")
                    runCatching { camera.close() }
                    device = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    Log.w(TAG, "camera error $error")
                    runCatching { camera.close() }
                    device = null
                    onFatal("camera error $error")
                }
            }, handler)
        }
        if (opened.isFailure) {
            Log.w(TAG, "openCamera failed", opened.exceptionOrNull())
            closeCamera()
            return false
        }
        return true
    }

    /** Records why the camera could not start, for the notification and log. */
    private fun fail(reason: String): Boolean {
        lastError = reason
        Log.w(TAG, "camera start failed: $reason")
        return false
    }

    // -- encoder ------------------------------------------------------------

    private fun preferredMimes(): List<String> = when (codecChoice.lowercase()) {
        "h264" -> listOf(MediaFormat.MIMETYPE_VIDEO_AVC)
        "hevc" -> listOf(MediaFormat.MIMETYPE_VIDEO_HEVC)
        "av1" -> listOf(MediaFormat.MIMETYPE_VIDEO_AV1, MediaFormat.MIMETYPE_VIDEO_HEVC,
            MediaFormat.MIMETYPE_VIDEO_AVC)
        else -> listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
    }

    private fun createEncoder(target: Size, useSurface: Boolean): Pair<MediaCodec, String> {
        val preferred = preferredMimes()
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val problems = StringBuilder()
        // YUV mode: a codec that declares a concrete planar/semi-planar format
        // gets exactly that layout. COLOR_FormatYUV420Flexible alone does not
        // say which one the encoder expects; feeding NV12 to a planar codec (or
        // the other way round) produces a striped, colour-shifted picture.
        val candidatesColor = if (useSurface) {
            listOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        } else {
            listOf(
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
        }

        for (candidate in preferred) {
            val usable = list.codecInfos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(candidate, true) } &&
                    info.getCapabilitiesForType(candidate).colorFormats.any { it in candidatesColor }
            }.sortedByDescending { it.isHardwareAccelerated }

            for (choice in usable) {
                val codec = runCatching { MediaCodec.createByCodecName(choice.name) }
                    .getOrNull() ?: continue
                val formats = choice.getCapabilitiesForType(candidate).colorFormats
                val colorFormat = candidatesColor.first { it in formats }
                Log.i(TAG, "camera encoder ${choice.name} formats=${formats.joinToString(",")} " +
                    "using=$colorFormat")
                val format = MediaFormat.createVideoFormat(candidate, target.width, target.height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_SECONDS)
                    setInteger(
                        MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                    )
                    if (useSurface) {
                        setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                        setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 200_000)
                    } else {
                        // Raw frames arrive at the capture rate; ask the encoder
                        // for a sane input size so it does not reject the queue.
                        setInteger(
                            MediaFormat.KEY_MAX_INPUT_SIZE,
                            target.width * target.height * 3 / 2,
                        )
                    }
                }
                val started = runCatching {
                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    // createInputSurface() is only valid between configure() and
                    // start(); calling it after start() threw, which is why the
                    // surface path was refused and every camera mirror fell
                    // back to the slow YUV copy (with mis-laid-out chroma).
                    if (useSurface) codecSurface = codec.createInputSurface()
                    codec.start()
                }
                if (started.isFailure) {
                    val error = started.exceptionOrNull()
                    val detail = when (error) {
                        is MediaCodec.CodecException -> "diag=${error.diagnosticInfo}"
                        else -> error?.javaClass?.simpleName ?: "unknown"
                    }
                    problems.append("$candidate@${target.width}x${target.height}[${choice.name}]: $detail; ")
                    runCatching { codecSurface?.release() }
                    codecSurface = null
                    runCatching { codec.release() }
                    continue
                }
                yuvPlanar = !useSurface &&
                    colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
                yuvFlexible = !useSurface &&
                    colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                Log.i(TAG, "camera encoder ${choice.name} $candidate ${target.width}x$" +
                    "${target.height} ${if (useSurface) "surface" else "yuv"} " +
                    "format=$colorFormat planar=$yuvPlanar")
                return codec to candidate
            }
        }
        throw IllegalStateException("no ${if (useSurface) "surface" else "yuv"} encoder ($problems)")
    }

    // -- YUV feeding --------------------------------------------------------

    /**
     * Copies one YUV_420_888 frame into the encoder's input buffer.
     *
     * Uses `getInputImage()` when the codec exposes it, which is the only way to
     * be sure about the layout (NV12 vs I420, row and pixel strides). Falls back
     * to packed NV12, which every COLOR_FormatYUV420Flexible encoder accepts.
     */
    private var yuvFrames = 0L
    private var yuvDropped = 0L

    private fun feedYuv(image: Image) {
        val codec = codec ?: return
        val index = runCatching { codec.dequeueInputBuffer(10_000) }.getOrDefault(-1)
        if (index < 0) {
            yuvDropped++
            if (yuvDropped % 30L == 1L) Log.w(TAG, "no input buffer (dropped=$yuvDropped)")
            return
        }
        try {
            // Always pack NV12 into the byte buffer. MediaCodec.getInputImage()
            // returns an image whose plane buffers this codec leaves at zero
            // length, which silently queued empty frames; the byte-buffer path
            // is the one every COLOR_FormatYUV420Flexible encoder accepts.
            if (yuvFlexible) {
                // The flexible format's real layout is only visible through the
                // input image: fill its planes with their own strides, and fall
                // back to packed NV12 when the codec does not expose it.
                val target = runCatching { codec.getInputImage(index) }.getOrNull()
                if (target != null && target.planes[0].buffer.capacity() > 0) {
                    copyToInputImage(image, target)
                    codec.queueInputBuffer(index, 0, target.planes[0].buffer.capacity(), image.timestamp, 0)
                    yuvFrames++
                    if (yuvFrames == 1L) Log.i(TAG, "first yuv frame queued via getInputImage")
                    return
                }
            }
            val buffer = codec.getInputBuffer(index) ?: return
            buffer.clear()
            val bytes = if (yuvPlanar) toI420(image) else toNv12(image)
            val length = minOf(bytes.size, buffer.capacity())
            buffer.put(bytes, 0, length)
            codec.queueInputBuffer(index, 0, length, image.timestamp, 0)
            yuvFrames++
            if (yuvFrames == 1L) Log.i(TAG, "first yuv frame queued ${if (yuvPlanar) "i420" else "nv12"} ($length bytes)")
            if (yuvFrames % 120L == 0L) Log.i(TAG, "yuv frames=$yuvFrames dropped=$yuvDropped")
        } catch (error: Throwable) {
            runCatching { codec.queueInputBuffer(index, 0, 0, 0, 0) }
            Log.w(TAG, "yuv feed failed", error)
        }
    }

    /** Copies YUV_420_888 into the codec's own input image, plane by plane. */
    private fun copyToInputImage(src: Image, dst: Image) {
        val width = src.width
        val height = src.height
        for (plane in 0 until 3) {
            val from = src.planes[plane]
            val to = dst.planes[plane]
            val w = if (plane == 0) width else width / 2
            val h = if (plane == 0) height else height / 2
            for (row in 0 until h) {
                for (col in 0 until w) {
                    val source = row * from.rowStride + col * from.pixelStride
                    val target = row * to.rowStride + col * to.pixelStride
                    if (source < from.buffer.limit() && target < to.buffer.limit()) {
                        to.buffer.put(target, from.buffer.get(source))
                    }
                }
            }
        }
    }

    /** YUV_420_888 -> planar I420 (Y, then U, then V), honouring strides. */
    private fun toI420(image: Image): ByteArray {
        val width = image.width
        val height = image.height
        val y = image.planes[0]
        val u = image.planes[1]
        val v = image.planes[2]
        val out = ByteArray(width * height * 3 / 2)
        var offset = 0
        val row = ByteArray(y.rowStride)
        for (r in 0 until height) {
            y.buffer.position(r * y.rowStride)
            val read = minOf(y.rowStride, y.buffer.remaining())
            y.buffer.get(row, 0, read)
            System.arraycopy(row, 0, out, offset, width)
            offset += width
        }
        val chromaHeight = height / 2
        val chromaWidth = width / 2
        for (plane in listOf(u, v)) {
            for (r in 0 until chromaHeight) {
                for (c in 0 until chromaWidth) {
                    val index = r * plane.rowStride + c * plane.pixelStride
                    out[offset++] = if (index < plane.buffer.limit()) plane.buffer.get(index) else 0
                }
            }
        }
        return out
    }

    /** YUV_420_888 -> packed NV12, honouring row and pixel strides. */
    private fun toNv12(image: Image): ByteArray {
        val width = image.width
        val height = image.height
        val y = image.planes[0]
        val u = image.planes[1]
        val v = image.planes[2]
        val out = ByteArray(width * height * 3 / 2)

        var offset = 0
        val yRow = ByteArray(y.rowStride)
        for (row in 0 until height) {
            y.buffer.position(row * y.rowStride)
            val read = minOf(y.rowStride, y.buffer.remaining())
            y.buffer.get(yRow, 0, read)
            System.arraycopy(yRow, 0, out, offset, width)
            offset += width
        }

        // Interleave U and V (NV12). Chroma planes are half height and, when
        // the pixel stride is 2, already interleaved.
        val chromaHeight = height / 2
        val chromaWidth = width / 2
        var chromaOffset = offset
        for (row in 0 until chromaHeight) {
            for (col in 0 until chromaWidth) {
                val uIndex = row * u.rowStride + col * u.pixelStride
                val vIndex = row * v.rowStride + col * v.pixelStride
                if (uIndex < u.buffer.limit()) {
                    out[chromaOffset++] = u.buffer.get(uIndex)
                }
                if (vIndex < v.buffer.limit()) {
                    out[chromaOffset++] = v.buffer.get(vIndex)
                }
            }
        }
        return out
    }

    // -- session ------------------------------------------------------------

    private fun startSession(camera: CameraDevice, target: Surface) {
        val outputs = mutableListOf(target)
        val created = runCatching {
            camera.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(active: CameraCaptureSession) {
                    session = active
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                    request.addTarget(target)
                    request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                    // Fixed focus and auto exposure keep a moving scene readable
                    // without the pumping that continuous AF adds.
                    request.set(
                        CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO,
                    )
                    runCatching { active.setRepeatingRequest(request.build(), null, handler) }
                        .onFailure { Log.w(TAG, "setRepeatingRequest failed", it) }
                    Log.i(TAG, "capture session ready")
                }

                override fun onConfigureFailed(active: CameraCaptureSession) {
                    Log.w(TAG, "capture session failed")
                    onFatal("camera session failed")
                }
            }, handler)
        }
        if (created.isFailure) {
            Log.w(TAG, "createCaptureSession threw", created.exceptionOrNull())
            onFatal("camera session failed")
        }
    }

    private fun closeCamera() {
        runCatching { session?.stopRepeating() }
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        runCatching { reader?.close() }
        reader = null
        runCatching { codecSurface?.release() }
        codecSurface = null
    }

    // -- output -------------------------------------------------------------

    private fun drainLoop() {
        val info = MediaCodec.BufferInfo()
        while (!stopped) {
            val active = codec
            if (active == null) {
                Thread.sleep(20)
                continue
            }
            val index = runCatching { active.dequeueOutputBuffer(info, 10_000) }.getOrDefault(-1)
            if (index < 0) continue
            try {
                if (info.size > 0) {
                    val buffer = active.getOutputBuffer(index) ?: continue
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val chunk = ByteArray(info.size)
                    buffer.get(chunk)
                    while (!stopped) {
                        if (queue.offer(chunk, 200, TimeUnit.MILLISECONDS)) break
                    }
                }
            } finally {
                runCatching { active.releaseOutputBuffer(index, false) }
            }
        }
    }

    private fun uploadLoop() {
        while (!stopped) {
            val result = runCatching {
                client.streamMirror(register = { uploadCall = it }) { sink -> pump(sink) }
            }
            result.onFailure { Log.w(TAG, "camera upload ended: ${it.message}") }
            if (result.isFailure && !stopped) Thread.sleep(1_500)
        }
    }

    private fun pump(sink: BufferedSink) {
        val kind = when {
            mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) -> "hevc"
            mime.equals(MediaFormat.MIMETYPE_VIDEO_AV1, true) -> "av1"
            else -> "h264"
        }
        val rotation = ((sensorOrientation % 360) + 360) % 360
        sink.writeUtf8(
            "{\"w\":${size.width},\"h\":${size.height},\"fps\":$fps," +
                "\"codec\":\"$kind\",\"camera\":true," +
                "\"rotation\":$rotation,\"mirror\":${sensorFront}}\n"
        )
        sink.flush()
        while (!stopped) {
            val chunk = queue.poll(50, TimeUnit.MILLISECONDS) ?: continue
            sink.write(chunk)
            var budget = 32 * 1024 - chunk.size
            while (budget > 0) {
                val next = queue.poll() ?: break
                sink.write(next)
                budget -= next.size
            }
            sink.flush()
        }
    }

    fun stop() {
        if (stopped) return
        stopped = true
        running = false
        closeCamera()
        uploadCall?.cancel()
        inputCall?.cancel()
        releaseCodec()
        queue.clear()
        codecThread.interrupt()
        uploadThread.interrupt()
        inputThread.interrupt()
        runCatching { thread.quitSafely() }
    }
}
