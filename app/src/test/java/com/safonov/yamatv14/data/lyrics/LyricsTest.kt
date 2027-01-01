package com.safonov.yamatv14.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class LyricsTest {

    @Test
    fun parseLrc_parsesTimestampsAndSkipsMetadataAndPlainText() {
        val lrc = listOf(
            "[ti:Песня]",
            "[ar:Исполнитель]",
            "[00:12.00]Первая строка",
            "[00:15.50][01:02.25]Припев",
            "[00:20.123] Миллисекунды ",
            "[00:25]Без дробной части",
            "обычный текст без времени",
            "[00:30.00]"
        ).joinToString("\n")
        assertEquals(
            listOf(
                LyricLine(12_000, "Первая строка"),
                LyricLine(15_500, "Припев"),
                LyricLine(20_123, "Миллисекунды"),
                LyricLine(25_000, "Без дробной части"),
                LyricLine(62_250, "Припев")
            ),
            parseLrc(lrc)
        )
    }

    @Test
    fun parseLrc_appliesOffsetAndSorts() {
        val lrc = "[offset:+500]\n[00:10.00]Вторая\n[00:05.00]Первая\n[00:01.00]Была раньше"
        assertEquals(
            listOf(
                LyricLine(1_500, "Была раньше"),
                LyricLine(5_500, "Первая"),
                LyricLine(10_500, "Вторая")
            ),
            parseLrc(lrc)
        )
    }

    @Test
    fun parseLrc_plainTextOnlyGivesEmptyList() {
        assertTrue(parseLrc("Просто текст песни\nБез таймкодов").isEmpty())
        assertTrue(parseLrc("").isEmpty())
    }

    @Test
    fun activeLyricIndex_matchesPosition() {
        val lines = listOf(
            LyricLine(1_000, "a"),
            LyricLine(5_000, "b"),
            LyricLine(10_000, "c")
        )
        assertEquals(-1, activeLyricIndex(lines, 0))
        assertEquals(-1, activeLyricIndex(lines, 700))
        assertEquals(0, activeLyricIndex(lines, 1_000))
        assertEquals(0, activeLyricIndex(lines, 4_700))
        assertEquals(1, activeLyricIndex(lines, 5_000))
        assertEquals(1, activeLyricIndex(lines, 9_999))
        assertEquals(2, activeLyricIndex(lines, 10_000))
        assertEquals(2, activeLyricIndex(lines, 60_000))
        assertEquals(-1, activeLyricIndex(emptyList(), 1_000))
    }

    @Test
    fun lyricsSign_matchesExpectedHmac() {
        assertEquals(
            "acLECcvJhM0tqqmGGG19aTEzv++IIavnp/+UHdsi0go=",
            lyricsSign("12345678", 1_700_000_000L)
        )
    }

    @Test
    fun lyricsPath_buildsSignedUrl() {
        val sign = URLEncoder.encode("acLECcvJhM0tqqmGGG19aTEzv++IIavnp/+UHdsi0go=", "UTF-8")
        assertEquals(
            "/tracks/12345678/lyrics?format=LRC&durationMs=210000&timeStamp=1700000000&sign=$sign",
            lyricsPath("12345678", 210_000, 1_700_000_000L)
        )
    }
}
