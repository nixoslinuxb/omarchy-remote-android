package org.omarchyremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorQualityLadderTest {
    @Test
    fun threeOverflowsInsideTheWindowStepDown() {
        val ladder = MirrorQualityLadder(ceilingFps = 60, ceilingBitrate = 16_000_000)
        assertFalse(ladder.onOverflow(1000))
        assertFalse(ladder.onOverflow(2000))
        assertTrue(ladder.onOverflow(3000))
        assertEquals(40, ladder.fps)
        assertEquals(10_600_000, ladder.bitrate)
    }

    @Test
    fun slowSpreadOverflowsDoNotStepDown() {
        val ladder = MirrorQualityLadder(ceilingFps = 60, ceilingBitrate = 12_000_000,
            windowMs = 10_000)
        assertFalse(ladder.onOverflow(1000))
        assertFalse(ladder.onOverflow(6000))
        assertFalse(ladder.onOverflow(12_000))
        assertFalse(ladder.onOverflow(24_000))
        assertEquals(60, ladder.fps)
    }

    @Test
    fun qualityNeverGoesBelowTheFloor() {
        val ladder = MirrorQualityLadder(ceilingFps = 45, ceilingBitrate = 4_000_000,
            minFps = 30, minBitrate = 3_000_000)
        repeat(20) { i -> ladder.onOverflow(1000L + i * 10) }
        assertEquals(30, ladder.fps)
        assertEquals(3_000_000, ladder.bitrate)
    }

    @Test
    fun calmStepsBackUpOnlyAfterTheCalmPeriod() {
        val ladder = MirrorQualityLadder(ceilingFps = 60, ceilingBitrate = 12_000_000,
            calmMs = 30_000)
        ladder.onOverflow(1000); ladder.onOverflow(1100); ladder.onOverflow(1200)
        assertEquals(40, ladder.fps)
        assertFalse("not calm yet", ladder.onCalm(5_000))
        assertTrue(ladder.onCalm(32_000))
        assertTrue(ladder.fps > 40)
        // Eventually back at the ceiling and then it stops changing.
        var guard = 0
        while (ladder.onCalm(70_000L + guard * 40_000L)) guard++
        assertEquals(60, ladder.fps)
        assertEquals(12_000_000, ladder.bitrate)
    }
}
