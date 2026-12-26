package com.safonov.yamatv14.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerProgressTest {

    @Test
    fun formatPlayerTime_formatsSecondsAndHours() {
        assertEquals("0:00", formatPlayerTime(0L))
        assertEquals("0:00", formatPlayerTime(-5_000L))
        assertEquals("0:05", formatPlayerTime(5_000L))
        assertEquals("2:43", formatPlayerTime(163_000L))
        assertEquals("1:02:03", formatPlayerTime(3_723_000L))
    }

    @Test
    fun progressFraction_handlesZeroDurationAndBounds() {
        assertEquals(0f, progressFraction(10_000L, 0L), 0.0001f)
        assertEquals(0f, progressFraction(0L, 100_000L), 0.0001f)
        assertEquals(0f, progressFraction(-1_000L, 100_000L), 0.0001f)
        assertEquals(0.5f, progressFraction(50_000L, 100_000L), 0.0001f)
        assertEquals(1f, progressFraction(120_000L, 100_000L), 0.0001f)
    }
}
