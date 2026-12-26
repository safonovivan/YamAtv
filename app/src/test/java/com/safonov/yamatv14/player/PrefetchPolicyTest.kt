package com.safonov.yamatv14.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrefetchPolicyTest {

    @Test
    fun nextIndexForPrefetch_midQueueReturnsNext() {
        assertEquals(1, nextIndexForPrefetch(0, 3, RepeatMode.OFF))
        assertEquals(2, nextIndexForPrefetch(1, 3, RepeatMode.ONE))
        assertEquals(1, nextIndexForPrefetch(0, 3, RepeatMode.ALL))
    }

    @Test
    fun nextIndexForPrefetch_lastTrackWithoutRepeatAllReturnsNull() {
        assertNull(nextIndexForPrefetch(2, 3, RepeatMode.OFF))
        assertNull(nextIndexForPrefetch(2, 3, RepeatMode.ONE))
    }

    @Test
    fun nextIndexForPrefetch_lastTrackWithRepeatAllWrapsToFirst() {
        assertEquals(0, nextIndexForPrefetch(2, 3, RepeatMode.ALL))
    }

    @Test
    fun nextIndexForPrefetch_singleEmptyOrInvalidReturnsNull() {
        assertNull(nextIndexForPrefetch(0, 1, RepeatMode.ALL))
        assertNull(nextIndexForPrefetch(0, 0, RepeatMode.ALL))
        assertNull(nextIndexForPrefetch(-1, 3, RepeatMode.ALL))
        assertNull(nextIndexForPrefetch(3, 3, RepeatMode.OFF))
    }

    @Test
    fun trackUri_usesTrackId() {
        assertEquals("yamatv://track/12345", trackUri("12345"))
    }
}
