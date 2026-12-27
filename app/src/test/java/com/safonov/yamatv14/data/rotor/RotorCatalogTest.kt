package com.safonov.yamatv14.data.rotor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RotorCatalogTest {

    private fun theme(title: String, seeds: String) = RotorTheme(title, seeds)

    @Test
    fun parseRotorCatalog_skipsHeaderAndBlanks_andDedupesBySeeds() {
        val lines = sequenceOf(
            "Название;Station ID;Ссылка;Тип",
            "Музыка 50х;genre:jazz,tempo:slow;yandexmusic://play-vibe/?seeds=genre:jazz,tempo:slow;Deep",
            "",
            "Музыка эльфов;genre:fantasy;;Deep",
            "Дубликат;genre:jazz,tempo:slow;yandexmusic://x;Deep",
            "Без настроек;"
        )
        val parsed = parseRotorCatalog(lines)
        assertEquals(listOf("Музыка 50х", "Музыка эльфов"), parsed.map { it.title })
        assertEquals("genre:jazz,tempo:slow", parsed[0].seeds)
    }

    @Test
    fun parseRotorSeeds_splitsCommaSeparated() {
        assertEquals(listOf("genre:animated", "tempo:fast-run"), parseRotorSeeds("genre:animated, tempo:fast-run"))
        assertEquals(emptyList<String>(), parseRotorSeeds(" , "))
    }

    @Test
    fun pickRandomRotorThemes_picksDistinctThemesExcludingPinned() {
        val catalog = listOf(
            theme("А", "a"), theme("Б", "b"), theme("В", "c"), theme("Г", "d")
        )
        val random = Random(42)
        val picked = pickRandomRotorThemes(
            catalog = catalog,
            count = 2,
            excludeSeeds = setOf("a"),
            random = random
        )
        assertEquals(2, picked.size)
        assertFalse(picked.any { it.seeds == "a" })
        assertEquals(2, picked.map { it.seeds }.toSet().size)
        assertTrue(picked.map { it.seeds }.all { it in setOf("b", "c", "d") })
    }

    @Test
    fun pickRandomRotorThemes_emptyCatalogOrCountZeroReturnsEmpty() {
        assertTrue(pickRandomRotorThemes(emptyList(), 5).isEmpty())
        assertTrue(pickRandomRotorThemes(listOf(theme("А", "a")), 0).isEmpty())
    }
}
