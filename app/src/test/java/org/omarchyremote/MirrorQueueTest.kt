package org.omarchyremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorQueueTest {
    private fun frame(n: Int, key: Boolean = false, config: Boolean = false) =
        EncodedFrame(byteArrayOf(n.toByte()), isKeyframe = key, isConfig = config)

    @Test
    fun framesQueueInOrderUntilTheCapacity() {
        val queue = MirrorFrameQueue(capacity = 4)
        repeat(4) { assertEquals(MirrorFrameQueue.Outcome.KEPT, queue.offer(frame(it))) }
        assertEquals(4, queue.size())
        assertEquals(0, queue.pollNow()!!.data[0].toInt())
        assertEquals(1, queue.pollNow()!!.data[0].toInt())
    }

    @Test
    fun overflowDropsTheBacklogAndAsksForAKeyframe() {
        val queue = MirrorFrameQueue(capacity = 4)
        repeat(4) { queue.offer(frame(it)) }
        assertEquals(MirrorFrameQueue.Outcome.REQUEST_KEYFRAME, queue.offer(frame(9)))
        assertTrue(queue.awaitingKeyframe)
        assertNull("the stale backlog must be gone", queue.pollNow())
        // P-frames after the gap are discarded instead of freezing the decoder.
        assertEquals(MirrorFrameQueue.Outcome.DROPPED, queue.offer(frame(10)))
        assertEquals(MirrorFrameQueue.Outcome.DROPPED, queue.offer(frame(11)))
        assertTrue(queue.awaitingKeyframe)
        // The keyframe resumes the stream on its own.
        assertEquals(MirrorFrameQueue.Outcome.KEYFRAME_ACCEPTED, queue.offer(frame(12, key = true)))
        assertFalse(queue.awaitingKeyframe)
        val resumed = queue.pollNow()!!
        assertTrue(resumed.isKeyframe)
        assertEquals(12, resumed.data[0].toInt())
    }

    @Test
    fun aKeyframeArrivingOnAFullQueueReplacesTheBacklog() {
        val queue = MirrorFrameQueue(capacity = 2)
        queue.offer(frame(1))
        queue.offer(frame(2))
        assertEquals(MirrorFrameQueue.Outcome.KEYFRAME_ACCEPTED, queue.offer(frame(3, key = true)))
        assertEquals(1, queue.size())
        assertEquals(3, queue.pollNow()!!.data[0].toInt())
        assertFalse(queue.awaitingKeyframe)
    }

    @Test
    fun aKeyframeWithoutOverflowIsKeptNormally() {
        val queue = MirrorFrameQueue(capacity = 3)
        assertEquals(MirrorFrameQueue.Outcome.KEPT, queue.offer(frame(1)))
        assertEquals(MirrorFrameQueue.Outcome.KEPT, queue.offer(frame(2, key = true)))
        assertEquals(2, queue.size())
    }

    @Test
    fun expectKeyframeDropsUntilTheNextKeyframe() {
        val queue = MirrorFrameQueue(capacity = 4)
        queue.offer(frame(1))
        queue.offer(frame(2))
        queue.expectKeyframe(now = 100L)
        assertTrue(queue.awaitingKeyframe)
        assertEquals(100L, queue.awaitingSince)
        assertNull("queued frames from the old viewer are dropped", queue.pollNow())
        assertEquals(MirrorFrameQueue.Outcome.DROPPED, queue.offer(frame(3)))
        assertEquals(MirrorFrameQueue.Outcome.KEYFRAME_ACCEPTED, queue.offer(frame(4, key = true)))
        assertFalse(queue.awaitingKeyframe)
        assertEquals(0L, queue.awaitingSince)
        assertEquals(4, queue.pollNow()!!.data[0].toInt())
    }

    @Test
    fun configBuffersAreKeptAndResetClearsTheWait() {
        val queue = MirrorFrameQueue(capacity = 2)
        queue.offer(frame(1, config = true))
        assertEquals(1, queue.size())
        queue.offer(frame(2))
        assertEquals(2, queue.size())
        assertEquals(MirrorFrameQueue.Outcome.REQUEST_KEYFRAME, queue.offer(frame(3)))
        assertTrue(queue.awaitingKeyframe)
        queue.reset()
        assertFalse(queue.awaitingKeyframe)
        assertEquals(0, queue.size())
    }
}
