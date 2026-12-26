package com.safonov.yamatv14.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class RowLimitTest {

    @Test
    fun clampRowLimit_keepsRange10to20() {
        assertEquals(10, clampRowLimit(5))
        assertEquals(10, clampRowLimit(10))
        assertEquals(16, clampRowLimit(16))
        assertEquals(20, clampRowLimit(20))
        assertEquals(20, clampRowLimit(25))
    }

    @Test
    fun rowItemsShown_excludesSeeAllFromLimit() {
        assertEquals(15, rowItemsShown(16, hasSeeAll = true))
        assertEquals(9, rowItemsShown(10, hasSeeAll = true))
        assertEquals(19, rowItemsShown(20, hasSeeAll = true))
        assertEquals(16, rowItemsShown(16, hasSeeAll = false))
        assertEquals(10, rowItemsShown(10, hasSeeAll = false))
    }

    @Test
    fun nextRowLimit_cycles10to20() {
        assertEquals(11, nextRowLimit(10))
        assertEquals(20, nextRowLimit(19))
        assertEquals(10, nextRowLimit(20))
        assertEquals(10, nextRowLimit(25))
    }
}
