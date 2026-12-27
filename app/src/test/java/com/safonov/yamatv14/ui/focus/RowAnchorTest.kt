package com.safonov.yamatv14.ui.focus

import org.junit.Assert.assertEquals
import org.junit.Test

class RowAnchorTest {

    // Геометрия ленты очереди плеера: отступ 24 dp, карточка 190 dp, шаг 12 dp, 320 dpi (2 px/dp).
    private val marginPx = 48f
    private val anchorPx = 856f // 24 + (190 + 12) * 2 = 428 dp

    @Test
    fun rowAnchor_firstThreeColumnsMoveFreely() {
        assertEquals(0f, rowAnchorScrollDistance(48f, marginPx, anchorPx), 0.001f)
        assertEquals(0f, rowAnchorScrollDistance(452f, marginPx, anchorPx), 0.001f)
        assertEquals(0f, rowAnchorScrollDistance(856f, marginPx, anchorPx), 0.001f)
    }

    @Test
    fun rowAnchor_fourthCardScrollsToAnchor() {
        assertEquals(404f, rowAnchorScrollDistance(1260f, marginPx, anchorPx), 0.001f)
        assertEquals(808f, rowAnchorScrollDistance(1664f, marginPx, anchorPx), 0.001f)
    }

    @Test
    fun rowAnchor_beforeMarginScrollsBack() {
        assertEquals(-28f, rowAnchorScrollDistance(20f, marginPx, anchorPx), 0.001f)
    }
}
