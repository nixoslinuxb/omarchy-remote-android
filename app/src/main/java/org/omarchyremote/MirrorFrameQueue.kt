package org.omarchyremote

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** One access unit from the hardware encoder. */
class EncodedFrame(
    val data: ByteArray,
    val isKeyframe: Boolean = false,
    val isConfig: Boolean = false,
)

/**
 * Bounded, latency-first queue between the encoder and the upload.
 *
 * The producer never blocks. When the link falls behind, queued frames are
 * dropped instead of growing the delay: a P-frame produced after a gap is
 * undecodable (it references frames that were dropped), so the queue switches
 * into "awaiting keyframe" mode, asks the encoder for a sync frame, and throws
 * away everything until that keyframe arrives. Keyframes carry SPS/PPS/VPS in
 * front of them (KEY_PREPEND_HEADER_TO_SYNC_FRAMES), so the viewer's decoder
 * resynchronises on the very next frame.
 */
class MirrorFrameQueue(private val capacity: Int = DEFAULT_CAPACITY) {
    private val queue = LinkedBlockingQueue<EncodedFrame>(capacity + 8)

    @Volatile
    var awaitingKeyframe: Boolean = false
        private set

    enum class Outcome {
        /** Queued; nothing special happened. */
        KEPT,
        /** Discarded while waiting for the requested keyframe. */
        DROPPED,
        /** Queue overflowed; the caller must request a keyframe from the encoder. */
        REQUEST_KEYFRAME,
        /** A keyframe was (re)queued and the stream is whole again. */
        KEYFRAME_ACCEPTED,
    }

    /**
     * Offers one frame without ever blocking.
     *
     * Codec-config buffers (when the encoder emits them separately) are kept
     * while there is room; a keyframe always carries the headers anyway.
     */
    fun offer(frame: EncodedFrame): Outcome {
        if (frame.isConfig) {
            queue.offer(frame)
            return Outcome.KEPT
        }
        if (awaitingKeyframe) {
            if (!frame.isKeyframe) return Outcome.DROPPED
            queue.clear()
            queue.offer(frame)
            awaitingKeyframe = false
            return Outcome.KEYFRAME_ACCEPTED
        }
        if (queue.size < capacity && queue.offer(frame)) return Outcome.KEPT
        queue.clear()
        if (frame.isKeyframe) {
            queue.offer(frame)
            return Outcome.KEYFRAME_ACCEPTED
        }
        awaitingKeyframe = true
        return Outcome.REQUEST_KEYFRAME
    }

    /** Forgets queued frames, e.g. when the encoder is rebuilt for a rotation. */
    fun reset() {
        queue.clear()
        awaitingKeyframe = false
    }

    fun poll(timeoutMs: Long): EncodedFrame? = queue.poll(timeoutMs, TimeUnit.MILLISECONDS)

    fun pollNow(): EncodedFrame? = queue.poll()

    fun size(): Int = queue.size

    companion object {
        /** About 12 access units: a few tens of milliseconds of video. */
        const val DEFAULT_CAPACITY = 12
    }
}
