package com.safonov.yamatv14.data.settings

import com.safonov.yamatv14.player.AudioCache
import org.junit.Assert.assertEquals
import org.junit.Test

class CacheLimitTest {

    @Test
    fun normalize_returnsNearestAllowedValue() {
        assertEquals(512, normalizeCacheLimitMb(0))
        assertEquals(512, normalizeCacheLimitMb(512))
        assertEquals(512, normalizeCacheLimitMb(600))
        assertEquals(1024, normalizeCacheLimitMb(900))
        assertEquals(1536, normalizeCacheLimitMb(1400))
        assertEquals(2048, normalizeCacheLimitMb(2048))
        assertEquals(2048, normalizeCacheLimitMb(4096))
    }

    @Test
    fun next_cyclesThroughAllLimits() {
        assertEquals(1024, nextCacheLimitMb(512))
        assertEquals(1536, nextCacheLimitMb(1024))
        assertEquals(2048, nextCacheLimitMb(1536))
        assertEquals(512, nextCacheLimitMb(2048))
    }

    @Test
    fun shift_clampsAtRangeEdges() {
        assertEquals(512, shiftCacheLimitMb(512, -1))
        assertEquals(1024, shiftCacheLimitMb(512, 1))
        assertEquals(1024, shiftCacheLimitMb(1536, -1))
        assertEquals(2048, shiftCacheLimitMb(1536, 1))
        assertEquals(2048, shiftCacheLimitMb(2048, 1))
    }

    @Test
    fun labels_matchMegabyteValues() {
        assertEquals("0,5 ГБ", cacheLimitLabel(512))
        assertEquals("1 ГБ", cacheLimitLabel(1024))
        assertEquals("1,5 ГБ", cacheLimitLabel(1536))
        assertEquals("2 ГБ", cacheLimitLabel(2048))
    }

    @Test
    fun limitBytes_convertsMegabytes() {
        assertEquals(536_870_912L, AudioCache.limitBytes(512))
        assertEquals(1_073_741_824L, AudioCache.limitBytes(1024))
        assertEquals(2_147_483_648L, AudioCache.limitBytes(2048))
    }
}
