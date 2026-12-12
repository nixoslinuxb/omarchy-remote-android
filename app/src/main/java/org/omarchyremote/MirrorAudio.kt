package org.omarchyremote

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import okio.BufferedSink
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * The audio half of the mirror.
 *
 * MediaProjection can hand over the device's own playback as PCM (Android 10+,
 * with the user's screen-capture consent). That PCM is encoded to AAC and
 * streamed next to the video, so the mirror is not silently missing its sound.
 *
 * Capture is best-effort by design: some apps opt out with
 * `allowAudioPlaybackCapture=false`, and some devices refuse the configuration
 * outright. If anything here fails the mirror keeps working, just without
 * audio.
 */
class MirrorAudio(
    private val projection: MediaProjection,
    private val client: RemoteClient,
    private val onFatal: (String) -> Unit,
) {
    companion object {
        private const val TAG = "OmarchyMirrorAudio"
        private const val SAMPLE_RATE = 48_000
        private const val CHANNELS = 2
        private const val BIT_RATE = 128_000
        private const val CODEC = MediaFormat.MIMETYPE_AUDIO_AAC
    }

    private val pcmQueue = LinkedBlockingQueue<ByteArray>(96)
    private val aacQueue = LinkedBlockingQueue<ByteArray>(96)

    @Volatile
    private var stopped = false

    @Volatile
    private var running = false

    private var recorder: AudioRecord? = null
    private var encoder: MediaCodec? = null
    private var uploadCall: okhttp3.Call? = null

    /** AAC profile and rate, needed to build the ADTS headers. */
    private var aacProfile = 2
    private var aacRateIndex = 3
    private var aacChannels = CHANNELS

    private val captureThread = mirrorThread("mirror-audio-capture") { captureLoop() }
    private val encodeThread = mirrorThread("mirror-audio-encode") { encodeLoop() }
    private val uploadThread = mirrorThread("mirror-audio-upload") { uploadLoop() }

    fun start(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (recorder != null) return running
        val built = runCatching { openRecorder() }.getOrNull() ?: return false
        recorder = built
        runCatching { built.startRecording() }.onFailure {
            Log.w(TAG, "AudioRecord refused to start", it)
            runCatching { built.release() }
            recorder = null
            return false
        }
        if (built.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            runCatching { built.release() }
            recorder = null
            return false
        }
        running = true
        captureThread.start()
        encodeThread.start()
        uploadThread.start()
        return true
    }

    @SuppressLint("MissingPermission")   // the app asks for RECORD_AUDIO at start
    private fun openRecorder(): AudioRecord? {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minimum = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val buffer = maxOf(minimum.coerceAtLeast(4096) * 2, SAMPLE_RATE / 2)
        return AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(buffer)
            .setAudioPlaybackCaptureConfig(config)
            .build()
    }

    private fun captureLoop() {
        val record = recorder ?: return
        val chunk = ByteArray(4096)
        while (!stopped) {
            val read = runCatching { record.read(chunk, 0, chunk.size) }.getOrDefault(-1)
            if (read <= 0) {
                if (read < 0) break
                continue
            }
            while (!stopped && !pcmQueue.offer(chunk.copyOf(read), 200, TimeUnit.MILLISECONDS)) {
                // The encoder is behind; wait rather than drop PCM, which would
                // click. A dead session breaks the wait.
            }
        }
    }

    private fun encodeLoop() {
        val created = runCatching { MediaCodec.createEncoderByType(CODEC) }.getOrNull()
            ?: return onFatal("no AAC encoder")
        encoder = created
        val format = MediaFormat.createAudioFormat(CODEC, SAMPLE_RATE, CHANNELS).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(
                MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC,
            )
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        runCatching {
            created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            created.start()
        }.onFailure {
            Log.w(TAG, "AAC encoder failed to start", it)
            return
        }

        val info = MediaCodec.BufferInfo()
        while (!stopped) {
            val pcm = pcmQueue.poll(100, TimeUnit.MILLISECONDS)
            if (pcm != null) {
                val index = runCatching { created.dequeueInputBuffer(10_000) }.getOrDefault(-1)
                if (index >= 0) {
                    val buffer = created.getInputBuffer(index)
                    if (buffer != null) {
                        buffer.clear()
                        buffer.put(pcm)
                        created.queueInputBuffer(
                            index, 0, minOf(pcm.size, buffer.capacity()),
                            System.nanoTime() / 1000, 0,
                        )
                    } else {
                        created.queueInputBuffer(index, 0, 0, 0, 0)
                    }
                }
            }
            drainEncoder(created, info, endOfStream = false)
        }
        runCatching { drainEncoder(created, info, endOfStream = true) }
        runCatching { created.stop() }
        runCatching { created.release() }
        encoder = null
    }

    private fun drainEncoder(codec: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        while (true) {
            val index = runCatching { codec.dequeueOutputBuffer(info, 0) }.getOrDefault(-1)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val output = codec.outputFormat
                val csd = output.getByteBuffer("csd-0")?.let {
                    ByteArray(it.remaining()).also { target -> it.get(target) }
                }
                parseAudioSpecificConfig(csd)
                continue
            }
            if (index < 0) return
            val buffer = codec.getOutputBuffer(index)
            val size = info.size
            if (buffer != null && size > 0) {
                buffer.position(info.offset)
                buffer.limit(info.offset + size)
                val payload = ByteArray(size)
                buffer.get(payload)
                val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (!isConfig) {
                    val adts = adtsFrame(payload)
                    if (adts != null) aacQueue.offer(adts)
                }
            }
            runCatching { codec.releaseOutputBuffer(index, false) }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            if (!endOfStream && aacQueue.size > 80) return
        }
    }

    /** Reads the 2-byte AudioSpecificConfig to learn profile/rate/channels. */
    private fun parseAudioSpecificConfig(csd: ByteArray?) {
        if (csd == null || csd.size < 2) return
        val bits = ((csd[0].toInt() and 0xFF) shl 8) or (csd[1].toInt() and 0xFF)
        val objectType = (bits shr 11) and 0x1F
        val rateIndex = (bits shr 7) and 0x0F
        val channelConfig = (bits shr 3) and 0x0F
        aacProfile = (objectType - 1).coerceIn(0, 3)
        aacRateIndex = rateIndex.coerceIn(0, 12)
        aacChannels = if (channelConfig > 0) channelConfig else CHANNELS
    }

    /** Wraps a raw AAC frame in the 7-byte ADTS header the decoder expects. */
    private fun adtsFrame(payload: ByteArray): ByteArray? {
        val length = payload.size + 7
        if (length > 0x1FFF) return null
        val header = ByteArray(7)
        header[0] = 0xFF.toByte()
        header[1] = 0xF1.toByte()          // MPEG-4, layer 0, no CRC
        header[2] = (((aacProfile and 0x03) shl 6)
            or ((aacRateIndex and 0x0F) shl 2)
            or ((aacChannels shr 2) and 0x01)).toByte()
        header[3] = (((aacChannels and 0x03) shl 6) or ((length shr 11) and 0x03)).toByte()
        header[4] = ((length shr 3) and 0xFF).toByte()
        header[5] = (((length and 0x07) shl 5) or 0x1F).toByte()
        header[6] = 0xFC.toByte()
        return header + payload
    }

    private fun uploadLoop() {
        while (!stopped) {
            val result = runCatching {
                client.streamMirrorAudio(register = { uploadCall = it }) { sink -> pump(sink) }
            }
            result.onFailure { Log.w(TAG, "audio upload ended: ${it.message}") }
            if (result.isFailure && !stopped) Thread.sleep(1_500)
        }
    }

    private fun pump(sink: BufferedSink) {
        sink.writeUtf8(
            "{\"audio\":\"aac\",\"rate\":$SAMPLE_RATE,\"channels\":$CHANNELS}\n"
        )
        sink.flush()
        while (!stopped) {
            val chunk = aacQueue.poll(50, TimeUnit.MILLISECONDS) ?: continue
            sink.write(chunk)
            var budget = 32 * 1024 - chunk.size
            while (budget > 0) {
                val next = aacQueue.poll() ?: break
                sink.write(next)
                budget -= next.size
            }
            sink.flush()
        }
    }

    fun stop() {
        if (stopped) return
        stopped = true
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        uploadCall?.cancel()
        captureThread.interrupt()
        encodeThread.interrupt()
        uploadThread.interrupt()
        pcmQueue.clear()
        aacQueue.clear()
        running = false
    }
}
