package com.safonov.yamatv14.ui.focus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowTitleScrollTest {

    @Test
    fun rowTitle_hiddenAboveMargin_returnsNegativeDistance() {
        // Заголовок полосы ушёл выше отступа: элемент начинается с -80 px при отступе 48 px.
        assertEquals(-128f, rowTitleScrollDistance(-80f, marginPx = 48f, isTopBlock = false) ?: 0f, 0.001f)
        // Элемент начинается чуть выше отступа — поднимаем на разницу.
        assertEquals(-15f, rowTitleScrollDistance(33f, marginPx = 48f, isTopBlock = false) ?: 0f, 0.001f)
    }

    @Test
    fun rowTitle_visibleOrTopBlock_returnsNull() {
        assertNull(rowTitleScrollDistance(48f, marginPx = 48f, isTopBlock = false))
        assertNull(rowTitleScrollDistance(300f, marginPx = 48f, isTopBlock = false))
        // Верхний блок Главной обрабатывается topKeys (докрутка до самого верха).
        assertNull(rowTitleScrollDistance(-80f, marginPx = 48f, isTopBlock = true))
    }
}
