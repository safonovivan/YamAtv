package com.safonov.yamatv14.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchVoiceTest {

    @Test
    fun firstRecognizedQuery_takesFirstNonBlankTrimmed() {
        assertEquals("Кино", firstRecognizedQuery(listOf("  Кино  ", "Кино группа")))
        assertEquals("Кино", firstRecognizedQuery(listOf("", "  ", "Кино")))
        assertEquals("Маша и медведи", firstRecognizedQuery(listOf("Маша и медведи")))
    }

    @Test
    fun firstRecognizedQuery_nullOrEmptyReturnsNull() {
        assertNull(firstRecognizedQuery(null))
        assertNull(firstRecognizedQuery(emptyList()))
        assertNull(firstRecognizedQuery(listOf("", "   ")))
    }
}
