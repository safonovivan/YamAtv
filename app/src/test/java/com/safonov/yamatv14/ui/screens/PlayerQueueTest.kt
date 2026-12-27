package com.safonov.yamatv14.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerQueueTest {

    @Test
    fun currentTrackTarget_placesCurrentTrackInThirdVisibleColumn() {
        assertEquals(0, queueScrollTarget(0))
        assertEquals(0, queueScrollTarget(1))
        assertEquals(0, queueScrollTarget(2))
        assertEquals(1, queueScrollTarget(3))
        assertEquals(8, queueScrollTarget(10))
    }

    @Test
    fun currentTrackTarget_neverNegative() {
        assertEquals(0, queueScrollTarget(-5))
        assertEquals(0, queueScrollTarget(0))
    }
}
