package org.omarchyremote

import org.junit.Assert.assertEquals
import org.junit.Test

class ObsMathTest {
    @Test
    fun durationsFormatAsMinutesAndHours() {
        assertEquals("00:00", formatObsDuration(0))
        assertEquals("00:59", formatObsDuration(59_000))
        assertEquals("12:34", formatObsDuration(12 * 60_000 + 34_000 + 999))
        assertEquals("1:02:03", formatObsDuration(3600_000 + 2 * 60_000 + 3_000))
        assertEquals("00:00", formatObsDuration(-5))
    }
}
