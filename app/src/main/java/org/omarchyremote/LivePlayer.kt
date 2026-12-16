package org.omarchyremote

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import okhttp3.Call
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Plays the live video of the computer's player window in the media page.
 *
 * The computer captures the player's window with gpu-screen-recorder and sends
 * Annex-B H.264 with access-unit delimiters (AUD), which is exactly what
 * MediaCodec wants for an elementary stream: this decoder splits the bytes at
 * AUDs, configures the decoder once SPS/PPS arrive, and renders each access
 * unit straight onto the SurfaceView's Surface. Audio, when the computer
 * includes the player application's track, is ADTS AAC on a second request and
 * goes through a MediaCodec AAC decoder into AudioTrack.
 */
class LiveVideoDecoder(
    private val client: RemoteClient,
    private val surface: Surface,
    private val onHeader: (width: Int, height: Int, hasAudio: Boolean) -> Unit,
    private val onEnded: () -> Unit,
) {
    @Volatile
    private var stopped = false
    private var call: Call? = null
    private var codec: MediaCodec? = null
    private var thread: Thread? = null

    fun start() {
        thread = Thread({ run() }, "live-video").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        stopped = true
        runCatching { call?.cancel() }
        val active = codec
        codec = null
        if (active != null) {
            runCatching { active.stop() }
            runCatching { active.release() }
        }
    }

    private fun run() {
        try {
            client.liveVideoStream(register = { call = it }) { source ->
                val headerLine = source.readUtf8Line() ?: return@liveVideoStream
                val header = runCatching { JSONObject(headerLine) }.getOrNull() ?: return@liveVideoStream
                val width = header.optInt("w", 0)
                val height = header.optInt("h", 0)
                if (width <= 0 || height <= 0) return@liveVideoStream
                val hasAudio = header.optString("audio", "").isNotEmpty()
                onHeader(width, height, hasAudio)
                decode(source, width, height)
            }
        } catch (error: Throwable) {
            if (!stopped && error is PairingExpiredException) {
                // Let the regular poller turn this into the pairing screen.
            }
        } finally {
            if (!stopped) onEnded()
        }
    }

    private fun decode(source: okio.BufferedSource, width: Int, height: Int) {
        val splitter = AnnexBSplitter()
        val ready = ArrayDeque<ByteArray>()
        splitter.onAccessUnit = { unit ->
            ready.addLast(unit)
            // Before the codec is configured only the config and first frame
            // matter; keep the list bounded.
            while (ready.size > 12) ready.removeFirst()
        }
        val buffer = ByteArray(32 * 1024)
        var ptsUs = 0L
        while (!stopped) {
            val count = source.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            splitter.feed(buffer, count)
            while (ready.isNotEmpty()) {
                val unit = ready.removeFirst()
                if (codec == null) {
                    val sps = splitter.sps
                    val pps = splitter.pps
                    if (sps == null || pps == null) continue
                    codec = configure(sps, pps, width, height)
                }
                val active = codec ?: continue
                feed(active, unit, ptsUs)
                ptsUs += 1_000_000L / 30
            }
            codec?.let { drain(it) }
        }
        if (!stopped && ready.isNotEmpty()) {
            // Flush the tail: configure if the stream ended very early, then
            // mark end of stream so the decoder releases its last pictures.
            if (codec == null) {
                val sps = splitter.sps
                val pps = splitter.pps
                if (sps != null && pps != null) codec = configure(sps, pps, width, height)
            }
            codec?.let { active ->
                for (unit in ready) feed(active, unit, ptsUs)
                val index = active.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    active.queueInputBuffer(index, 0, 0, ptsUs,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
                drain(active)
            }
        }
    }

    private fun configure(sps: ByteArray, pps: ByteArray, width: Int, height: Int): MediaCodec? {
        return runCatching {
            val format = MediaFormat.createVideoFormat("video/avc", width, height)
            format.setByteBuffer("csd-0", ByteBuffer.wrap(withStartCode(sps)))
            format.setByteBuffer("csd-1", ByteBuffer.wrap(withStartCode(pps)))
            runCatching { format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1) }
            runCatching { format.setInteger(MediaFormat.KEY_PRIORITY, 0) }
            val decoder = MediaCodec.createDecoderByType("video/avc")
            decoder.configure(format, surface, null, 0)
            decoder.start()
            decoder
        }.onFailure {
            android.util.Log.w("LiveVideo", "decoder configure failed: ${it.message}")
        }.getOrNull()
    }

    private fun withStartCode(nal: ByteArray): ByteArray {
        if (nal.size >= 4 && nal[0] == 0.toByte() && nal[1] == 0.toByte() &&
            (nal[2] == 1.toByte() || (nal[2] == 0.toByte() && nal[3] == 1.toByte()))
        ) return nal
        return byteArrayOf(0, 0, 0, 1) + nal
    }

    private fun feed(decoder: MediaCodec, unit: ByteArray, ptsUs: Long) {
        var offset = 0
        while (offset < unit.size && !stopped) {
            val index = runCatching { decoder.dequeueInputBuffer(10_000) }.getOrDefault(-1)
            if (index >= 0) {
                val input = decoder.getInputBuffer(index)
                if (input == null) {
                    decoder.queueInputBuffer(index, 0, 0, ptsUs, 0)
                    continue
                }
                input.clear()
                val chunk = minOf(input.remaining(), unit.size - offset)
                input.put(unit, offset, chunk)
                offset += chunk
                decoder.queueInputBuffer(index, 0, chunk, ptsUs, 0)
            }
            drain(decoder)
            if (index < 0) Thread.sleep(1)
        }
    }

    private fun drain(decoder: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val out = runCatching { decoder.dequeueOutputBuffer(info, 0) }.getOrDefault(-1)
            if (out >= 0) {
                runCatching { decoder.releaseOutputBuffer(out, true) }
            } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                continue
            } else {
                break
            }
        }
    }
}

/** Splits an Annex-B stream into access units delimited by AUD NAL units. */
private class AnnexBSplitter {
    private var buf = ByteArray(256 * 1024)
    private var len = 0
    private val au = ByteArrayOutputStream(64 * 1024)
    private var started = false
    var sps: ByteArray? = null
        private set
    var pps: ByteArray? = null
        private set
    var onAccessUnit: ((ByteArray) -> Unit)? = null

    fun feed(data: ByteArray, count: Int) {
        if (len + count > buf.size) {
            var size = buf.size
            while (size < len + count) size *= 2
            buf = buf.copyOf(size)
        }
        System.arraycopy(data, 0, buf, len, count)
        len += count
        var pos = 0
        while (true) {
            val start = findStart(pos) ?: break
            val codeLen = startCodeLen(start)
            val next = findStart(start + codeLen)
            if (next == null) {
                // Keep the start code and the unfinished NAL for the next feed.
                pos = start
                break
            }
            handleNal(start + codeLen, next)
            pos = next
        }
        if (pos > 0) {
            System.arraycopy(buf, pos, buf, 0, len - pos)
            len -= pos
        }
        // If the last start code has been consumed into a NAL by a later call,
        // pos points at its start code and is kept; nothing else to do.
        if (pos == 0 && len == buf.size) buf = buf.copyOf(buf.size * 2)
    }

    /** Index of the next 00 00 01 (or 00 00 00 01) start code at or after [from]. */
    private fun findStart(from: Int): Int? {
        var i = from
        while (i + 3 <= len) {
            if (buf[i] == 0.toByte() && buf[i + 1] == 0.toByte()) {
                if (buf[i + 2] == 1.toByte()) return i
                if (i + 4 <= len && buf[i + 2] == 0.toByte() && buf[i + 3] == 1.toByte()) return i
            }
            i++
        }
        return null
    }

    private fun startCodeLen(at: Int): Int =
        if (at + 4 <= len && buf[at + 2] == 0.toByte()) 4 else 3

    private fun handleNal(nalStart: Int, nalEnd: Int) {
        if (nalEnd <= nalStart) return
        val type = buf[nalStart].toInt() and 0x1f
        if (type == 9) {
            if (started) flush()
            started = true
        }
        if (type == 7) sps = buf.copyOfRange(nalStart, nalEnd)
        if (type == 8) pps = buf.copyOfRange(nalStart, nalEnd)
        au.write(0)
        au.write(0)
        au.write(0)
        au.write(1)
        au.write(buf, nalStart, nalEnd - nalStart)
    }

    private fun flush() {
        if (au.size() > 0) {
            onAccessUnit?.invoke(au.toByteArray())
            au.reset()
        }
    }
}

/**
 * Plays the computer player's own audio track (ADTS AAC) through AudioTrack.
 */
class LiveAudioDecoder(
    private val client: RemoteClient,
    private val onEnded: () -> Unit,
) {
    @Volatile
    private var stopped = false
    private var call: Call? = null
    private var decoder: MediaCodec? = null
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    private var ptsUs = 0L

    fun start() {
        thread = Thread({ run() }, "live-audio").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        stopped = true
        runCatching { call?.cancel() }
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
        runCatching { track?.stop() }
        runCatching { track?.release() }
        track = null
    }

    private fun run() {
        try {
            client.liveAudioStream(register = { call = it }) { source ->
                val headerLine = source.readUtf8Line() ?: return@liveAudioStream
                val header = runCatching { JSONObject(headerLine) }.getOrNull() ?: return@liveAudioStream
                val rate = header.optInt("rate", 48000)
                val channels = header.optInt("channels", 2)
                val buffer = ByteArray(8192)
                val pending = ByteArrayOutputStream()
                while (!stopped) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    if (count > 0) pending.write(buffer, 0, count)
                    var data = pending.toByteArray()
                    var pos = 0
                    while (true) {
                        // ADTS sync: FF F? (12 bits sync + layer 00)
                        var sync = -1
                        var i = pos
                        while (i + 7 <= data.size) {
                            if (data[i] == 0xFF.toByte() && (data[i + 1].toInt() and 0xF0) == 0xF0) {
                                sync = i
                                break
                            }
                            i++
                        }
                        if (sync < 0) {
                            // Keep the last byte in case a sync straddles chunks.
                            pos = maxOf(pos, data.size - 1)
                            break
                        }
                        if (sync > pos) pos = sync
                        if (pos + 7 > data.size) break
                        val headerLen = if ((data[pos + 1].toInt() and 0x01) == 1) 7 else 9
                        val frameLen = ((data[pos + 3].toInt() and 0x03) shl 11) or
                            ((data[pos + 4].toInt() and 0xFF) shl 3) or
                            ((data[pos + 5].toInt() and 0xE0) ushr 5)
                        if (frameLen < headerLen || pos + frameLen > data.size) break
                        val payload = data.copyOfRange(pos + headerLen, pos + frameLen)
                        val asc = audioSpecificConfig(data, pos)
                        play(payload, asc, rate, channels)
                        pos += frameLen
                    }
                    if (pos > 0) {
                        pending.reset()
                        pending.write(data, pos, data.size - pos)
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            if (!stopped) onEnded()
        }
    }

    private fun audioSpecificConfig(data: ByteArray, at: Int): ByteArray {
        val b2 = data[at + 2].toInt() and 0xFF
        val b3 = data[at + 3].toInt() and 0xFF
        val objectType = ((b2 ushr 6) and 0x03) + 1
        val freqIndex = (b2 ushr 2) and 0x0F
        val channelConfig = ((b2 and 0x01) shl 2) or ((b3 ushr 6) and 0x03)
        return byteArrayOf(
            ((objectType shl 3) or (freqIndex ushr 1)).toByte(),
            (((freqIndex and 1) shl 7) or (channelConfig shl 3)).toByte(),
        )
    }

    private fun play(payload: ByteArray, asc: ByteArray, rate: Int, channels: Int) {
        if (decoder == null) {
            val format = MediaFormat.createAudioFormat("audio/mp4a-latm", rate, channels)
            format.setByteBuffer("csd-0", ByteBuffer.wrap(asc))
            val codec = runCatching { MediaCodec.createDecoderByType("audio/mp4a-latm") }.getOrNull()
                ?: return
            runCatching { codec.configure(format, null, null, 0) }.onFailure { return }
            runCatching { codec.start() }.onFailure { return }
            decoder = codec
        }
        if (track == null) {
            val mask = if (channels >= 2) AudioFormat.CHANNEL_OUT_STEREO
            else AudioFormat.CHANNEL_OUT_MONO
            val minBuffer = AudioTrack.getMinBufferSize(
                rate, mask, AudioFormat.ENCODING_PCM_16BIT)
            val sink = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(mask)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuffer * 2, 4096))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return
            runCatching { sink.play() }
            track = sink
        }
        val codec = decoder ?: return
        val index = runCatching { codec.dequeueInputBuffer(10_000) }.getOrDefault(-1)
        if (index >= 0) {
            val input = codec.getInputBuffer(index)
            if (input != null) {
                input.clear()
                val n = minOf(payload.size, input.remaining())
                input.put(payload, 0, n)
                codec.queueInputBuffer(index, 0, n, ptsUs, 0)
            } else {
                codec.queueInputBuffer(index, 0, 0, ptsUs, 0)
            }
        }
        ptsUs += 1024L * 1_000_000L / rate
        val info = MediaCodec.BufferInfo()
        while (true) {
            val out = runCatching { codec.dequeueOutputBuffer(info, 0) }.getOrDefault(-1)
            if (out >= 0) {
                val pcm = codec.getOutputBuffer(out)
                if (pcm != null && info.size > 0) {
                    pcm.position(info.offset)
                    pcm.limit(info.offset + info.size)
                    runCatching { track?.write(pcm, info.size, AudioTrack.WRITE_BLOCKING) }
                }
                runCatching { codec.releaseOutputBuffer(out, false) }
            } else {
                break
            }
        }
    }
}
