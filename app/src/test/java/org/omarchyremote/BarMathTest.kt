package org.omarchyremote

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BarMathTest {
    @Test
    fun ringPercentCoversTheArcFromStartToEnd() {
        val w = 200f
        val h = 200f
        val cx = 100f
        val cy = 100f
        // Start of the arc is at 135 degrees (bottom-left); full at 45 degrees.
        assertEquals(0.0, ringPercent(Offset(cx - 70f, cy + 70f), w, h).toDouble(), 2.0)
        assertEquals(17.0, ringPercent(Offset(cx - 70f, cy), w, h).toDouble(), 2.0)
        assertEquals(50.0, ringPercent(Offset(cx, cy - 70f), w, h).toDouble(), 2.0)
        assertEquals(83.0, ringPercent(Offset(cx + 70f, cy), w, h).toDouble(), 2.0)
        assertTrue(ringPercent(Offset(cx + 70f, cy + 70f), w, h) in 96..100)
        // Far outside the ring still maps by angle.
        assertEquals(ringPercent(Offset(cx, cy - 70f), w, h), ringPercent(Offset(cx, cy - 500f), w, h))
        // Centre (undefined angle) never crashes and stays in range.
        assertTrue(ringPercent(Offset(cx, cy), w, h) in 0..100)
    }

    @Test
    fun weatherCodesMapToGlyphs() {
        assertEquals("sun", weatherIcon(0))
        assertEquals("cloud-sun", weatherIcon(2))
        assertEquals("rain", weatherIcon(61))
        assertEquals("snow", weatherIcon(73))
        assertEquals("thunder", weatherIcon(95))
        assertEquals("fog", weatherIcon(45))
        assertEquals("cloud", weatherIcon(12345))
    }

    @Test
    fun rateFormatting() {
        assertEquals("512 KiB/s", formatRate(512.0))
        assertEquals("2.0 MiB/s", formatRate(2048.0))
        assertEquals("12 KiB/s", formatRate(12.3))
        assertEquals("4.3 KiB/s", formatRate(4.25))
    }

    @Test
    fun tokenAndUptimeFormatting() {
        assertEquals("1.5K", formatTokens(1500))
        assertEquals("2.0M", formatTokens(2_000_000))
        assertEquals("999", formatTokens(999))
        assertEquals("2d 3h", formatUptime(2 * 86400 + 3 * 3600))
        assertEquals("5h 7m", formatUptime(5 * 3600 + 7 * 60))
        assertEquals("9m", formatUptime(9 * 60))
    }
}
