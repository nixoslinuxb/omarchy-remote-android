package org.omarchyremote

/**
 * Adaptive quality ladder for the mirror stream.
 *
 * The requested fps and bitrate are the ceiling. When the link cannot keep up
 * (the frame queue overflowed repeatedly within a short window) the ladder
 * steps down; after a long calm period it steps back up toward the ceiling.
 */
class MirrorQualityLadder(
    val ceilingFps: Int,
    val ceilingBitrate: Int,
    private val minFps: Int = 30,
    private val minBitrate: Int = 3_000_000,
    private val windowMs: Long = 10_000L,
    private val calmMs: Long = 30_000L,
) {
    var fps: Int = ceilingFps
        private set
    var bitrate: Int = ceilingBitrate
        private set

    private val overflowTimes = ArrayDeque<Long>()
    private var lastCongestionAt = 0L

    /** Registers one overflow; returns true when quality should step down. */
    fun onOverflow(nowMs: Long): Boolean {
        overflowTimes.addLast(nowMs)
        while (overflowTimes.isNotEmpty() && nowMs - overflowTimes.first() > windowMs) {
            overflowTimes.removeFirst()
        }
        lastCongestionAt = nowMs
        if (overflowTimes.size < OVERFLOWS_TO_STEP_DOWN) return false
        val nextFps = maxOf(minFps, (fps * 2 / 3) / 5 * 5)
        val nextBitrate = maxOf(minBitrate, bitrate * 2 / 3 / 100_000 * 100_000)
        if (nextFps >= fps && nextBitrate >= bitrate) return false
        fps = nextFps
        bitrate = nextBitrate
        overflowTimes.clear()
        return true
    }

    /** Returns true when quality should step back up toward the ceiling. */
    fun onCalm(nowMs: Long): Boolean {
        if (fps >= ceilingFps && bitrate >= ceilingBitrate) return false
        if (lastCongestionAt == 0L) return false
        if (nowMs - lastCongestionAt < calmMs) return false
        val nextFps = if (ceilingFps - fps <= 5) ceilingFps
        else minOf(ceilingFps, fps + maxOf(5, (ceilingFps - fps) / 2))
        val nextBitrate = if (ceilingBitrate - bitrate <= 250_000) ceilingBitrate
        else minOf(ceilingBitrate, bitrate + (ceilingBitrate - bitrate) / 2)
        if (nextFps == fps && nextBitrate == bitrate) return false
        fps = nextFps
        bitrate = nextBitrate
        lastCongestionAt = nowMs
        return true
    }

    companion object {
        const val OVERFLOWS_TO_STEP_DOWN = 3
    }
}
