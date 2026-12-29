package com.safonov.yamatv14.data.history

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {

    @Test
    fun appendSearchQuery_dedupesCaseInsensitiveAndLimits() {
        val history = listOf("рок", "джаз", "поп")
        assertEquals(listOf("РОК", "джаз", "поп"), appendSearchQuery(history, "  РОК  "))
        assertEquals(listOf("блюз", "рок", "джаз"), appendSearchQuery(history, "блюз", limit = 3))
    }

    @Test
    fun appendSearchQuery_skipsTooShortOrBlankQuery() {
        val history = listOf("рок")
        assertEquals(history, appendSearchQuery(history, "я"))
        assertEquals(history, appendSearchQuery(history, "   "))
    }

    @Test
    fun parseSearchHistory_normalizesDropsShortAndLimits() {
        val raw = (1..12).joinToString("\n") { "запрос $it" } + "\nя\n\n"
        val parsed = parseSearchHistory(raw)
        assertEquals(SEARCH_HISTORY_LIMIT, parsed.size)
        assertEquals("запрос 1", parsed.first())
        assertEquals("a b", normalizeSearchQuery("  a b  "))
        assertEquals("a   b", normalizeSearchQuery("a \n b"))
        assertEquals(emptyList<String>(), parseSearchHistory(null))
    }
}
