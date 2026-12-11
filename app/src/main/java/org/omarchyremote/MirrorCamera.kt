package org.omarchyremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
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
 * sees" needs Camera2 wired straight into the encoder: the camera writes its
 * frames to the codec's input surface and the same upload path carries them to
 * the computer. A tiny SurfaceTexture is added as a second target because some
 * devices refuse a session whose only output is a codec surface.
 */
class MirrorCamera(
    private val context: Context,
    private val client: RemoteClient,
    private val onFatal: (String) -> Unit,
) {
    companion object {
        private const val TAG = "OmarchyMirrorCamera"
        private const val BIT_RATE = 6_000_000
        private const val FRAME_RATE = 30
        private const val I_FRAME_SECONDS = 1
        private const val TARGET_LONG_EDGE = 1280
    }

    private val queue = LinkedBlockingQueue<ByteArray>(240)
    private val thread = HandlerThread("mirror-camera").also { it.start() }
    private val handler = Handler(thread.looper)

    @Volatile
    private var stopped = false

    @Volatile
    private var running = false

    private var front = false
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var preview: SurfaceTexture? = null
    private var previewSurface: Surface? = null
    private var codec: MediaCodec? = null
    private var codecSurface: Surface? = null
    private var size: Size = Size(720, 1280)
    private var mime: String = MediaFormat.MIMETYPE_VIDEO_HEVC
    private var uploadCall: okhttp3.Call? = null

    private val codecThread = Thread({ drainLoop() }, "mirror-camera-codec")
    private val uploadThread = Thread({ uploadLoop() }, "mirror-camera-upload")

    fun start(): Boolean {
        if (running) return true
        stopped = false
        val opened = openCamera(front)
        if (opened) {
            running = true
            codecThread.start()
            uploadThread.start()
        }
        return opened
    }

    /** Switches between the back and front camera without ending the session. */
    fun flip(): Boolean {
        if (!running) return start()
        front = !front
        closeCamera()
        val opened = openCamera(front)
        if (!opened) {
            // Fall back to the other lens so a single-camera device still works.
            front = !front
            return openCamera(front)
        }
        return true
    }

    @SuppressLint("MissingPermission")   // the app asks for CAMERA at start
    private fun openCamera(useFront: Boolean): Boolean {
        val manager = context.getSystemService(CameraManager::class.java) ?: return false
        val facing = if (useFront) CameraCharacteristics.LENS_FACING_FRONT
        else CameraCharacteristics.LENS_FACING_BACK
        val id = runCatching {
            manager.cameraIdList.firstOrNull { candidate ->
                val traits = manager.getCameraCharacteristics(candidate)
                traits.get(CameraCharacteristics.LENS_FACING) == facing
            } ?: manager.cameraIdList.firstOrNull()
        }.getOrNull() ?: return false

        val traits = runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
            ?: return false
        val map = traits.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return false
        val sizes = map.getOutputSizes(SurfaceTexture::class.java) ?: return false
        if (sizes.isEmpty()) return false
        // Largest size whose long edge does not exceed the target: sharp enough
        // to read text, small enough for a hardware encoder at 30 fps.
        size = sizes.filter { maxOf(it.width, it.height) <= TARGET_LONG_EDGE }
            .maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height } ?: return false

        val (created, selectedMime) = runCatching { createEncoder(size) }.getOrNull()
            ?: return false
        mime = selectedMime
        val input = runCatching { created.createInputSurface() }.getOrNull()
        if (input == null) {
            runCatching { created.release() }
            return false
        }
        codec = created
        codecSurface = input

        val texture = SurfaceTexture(0)
        texture.setDefaultBufferSize(size.width, size.height)
        preview = texture
        previewSurface = Surface(texture)

        val opened = runCatching {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    startSession(camera, input)
                }

                override fun onDisconnected(camera: CameraDevice) {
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

    private fun createEncoder(target: Size): Pair<MediaCodec, String> {
        val preferred = listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (candidate in preferred) {
            val hardware = list.codecInfos.firstOrNull { info ->
                info.isEncoder && info.isHardwareAccelerated &&
                    info.supportedTypes.any { it.equals(candidate, true) }
            }
            val codec = if (hardware != null) {
                runCatching { MediaCodec.createByCodecName(hardware.name) }.getOrNull()
            } else {
                runCatching { MediaCodec.createEncoderByType(candidate) }.getOrNull()
            } ?: continue
            val format = MediaFormat.createVideoFormat(candidate, target.width, target.height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_SECONDS)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                )
                setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 200_000)
            }
            val started = runCatching {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
            }
            if (started.isFailure) {
                runCatching { codec.release() }
                continue
            }
            return codec to candidate
        }
        throw IllegalStateException("no camera encoder")
    }

    private fun startSession(camera: CameraDevice, encoderSurface: Surface) {
        val outputs = mutableListOf(encoderSurface)
        previewSurface?.let { outputs.add(it) }
        runCatching {
            camera.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(active: CameraCaptureSession) {
                    session = active
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                    request.addTarget(encoderSurface)
                    previewSurface?.let { request.addTarget(it) }
                    request.set(
                        CaptureRequest.CONTROL_MODE,
                        CaptureRequest.CONTROL_MODE_AUTO,
                    )
                    runCatching { active.setRepeatingRequest(request.build(), null, handler) }
                }

                override fun onConfigureFailed(active: CameraCaptureSession) {
                    Log.w(TAG, "capture session failed")
                    onFatal("camera session failed")
                }
            }, handler)
        }.onFailure {
            Log.w(TAG, "createCaptureSession threw", it)
            onFatal("camera session failed")
        }
    }

    private fun closeCamera() {
        runCatching { session?.stopRepeating() }
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        runCatching { preview?.release() }
        preview = null
    }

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
        val kind = if (mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true)) "hevc" else "h264"
        sink.writeUtf8(
            "{\"w\":${size.width},\"h\":${size.height},\"fps\":$FRAME_RATE," +
                "\"codec\":\"$kind\",\"camera\":true}\n"
        )
        sink.flush()
        while (!stopped) {
            val chunk = queue.poll(50, TimeUnit.MILLISECONDS) ?: continue
            sink.write(chunk)
            var budget = 64 * 1024 - chunk.size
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
        runCatching {
            codec?.stop()
            codec?.release()
        }
        codec = null
        runCatching { codecSurface?.release() }
        codecSurface = null
        queue.clear()
        codecThread.interrupt()
        uploadThread.interrupt()
        runCatching { thread.quitSafely() }
    }
}
