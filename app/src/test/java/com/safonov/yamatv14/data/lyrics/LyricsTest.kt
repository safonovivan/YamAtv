package com.safonov.yamatv14.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private val stageLines = listOf(
        LyricLine(5_000, "Первая"),
        LyricLine(8_000, "Вторая"),
        LyricLine(11_000, "Третья")
    )

    @Test
    fun karaokeStage_beforeCountdown_isIntroWithFirstTwoFadedLines() {
        val intro = karaokeStage(stageLines, 0)
        assertEquals(KaraokePhase.INTRO, intro.phase)
        assertEquals(listOf("Первая", "Вторая"), intro.fadedLines)
        assertNull(intro.countdownDigit)
        // Отсчёт — окно [первая строка − 4 с, первая строка − 1 с): на 5 000 это 1 000..4 000.
        assertEquals(KaraokePhase.INTRO, karaokeStage(stageLines, 999).phase)
        assertEquals(KaraokePhase.COUNTDOWN, karaokeStage(stageLines, 1_000).phase)
        assertEquals(3, karaokeStage(stageLines, 1_000).countdownDigit)
    }

    @Test
    fun karaokeStage_countdownDigitsProgressAndGapBeforeLine() {
        assertEquals(3, karaokeStage(stageLines, 1_000).countdownDigit)
        assertEquals(0f, karaokeStage(stageLines, 1_000).countdownProgress, 0.001f)
        assertEquals(3, karaokeStage(stageLines, 1_999).countdownDigit)
        assertEquals(0.999f, karaokeStage(stageLines, 1_999).countdownProgress, 0.001f)
        assertEquals(2, karaokeStage(stageLines, 2_000).countdownDigit)
        assertEquals(1, karaokeStage(stageLines, 3_000).countdownDigit)
        assertEquals(1, karaokeStage(stageLines, 3_999).countdownDigit)
        assertEquals(0.5f, karaokeStage(stageLines, 3_500).countdownProgress, 0.001f)
        // Отсчёт заканчивается за 1 с до первой строки: пауза 4 000..4 999, строка в 5 000.
        assertEquals(KaraokePhase.GAP, karaokeStage(stageLines, 4_000).phase)
        assertEquals(KaraokePhase.GAP, karaokeStage(stageLines, 4_999).phase)
        assertEquals(KaraokePhase.LINES, karaokeStage(stageLines, 5_000).phase)
    }

    @Test
    fun karaokeStage_linesAppearStrictlyOnTimestamp() {
        val atFirst = karaokeStage(stageLines, 5_000)
        assertEquals(KaraokePhase.LINES, atFirst.phase)
        assertEquals(0, atFirst.currentIndex)
        // За секунду до второй строки в центре ещё первая — показа заранее нет.
        assertEquals(0, karaokeStage(stageLines, 7_999).currentIndex)
        assertEquals(1, karaokeStage(stageLines, 8_000).currentIndex)
        // После последней строки — она же.
        assertEquals(2, karaokeStage(stageLines, 60_000).currentIndex)
    }

    @Test
    fun karaokeStage_fastLines_switchOnTimestamp() {
        val fast = listOf(
            LyricLine(10_000, "Раз"),
            LyricLine(10_500, "Два"),
            LyricLine(14_000, "Три")
        )
        assertEquals(0, karaokeStage(fast, 10_000).currentIndex)
        assertEquals(0, karaokeStage(fast, 10_499).currentIndex)
        assertEquals(1, karaokeStage(fast, 10_500).currentIndex)
        assertEquals(1, karaokeStage(fast, 13_999).currentIndex)
        assertEquals(2, karaokeStage(fast, 14_000).currentIndex)
    }

    @Test
    fun karaokeStage_earlyFirstLine_shiftsCountdownOrWaits() {
        // Первая строка на 1 с: окно отсчёта кончилось до старта — сразу пауза до строки.
        val early = listOf(LyricLine(1_000, "Ранняя"))
        assertEquals(KaraokePhase.GAP, karaokeStage(early, 0).phase)
        assertEquals(KaraokePhase.LINES, karaokeStage(early, 1_000).phase)
        assertEquals(0, karaokeStage(early, 1_000).currentIndex)
        // Первая строка на 2,5 с: отсчёт уже идёт с цифры 2 (окно −1 500..1 500).
        val mid = listOf(LyricLine(2_500, "Средняя"))
        val stage = karaokeStage(mid, 0)
        assertEquals(KaraokePhase.COUNTDOWN, stage.phase)
        assertEquals(2, stage.countdownDigit)
        assertEquals(0.5f, stage.countdownProgress, 0.001f)
        assertEquals(KaraokePhase.GAP, karaokeStage(mid, 1_500).phase)
        assertEquals(KaraokePhase.LINES, karaokeStage(mid, 2_500).phase)
    }

    @Test
    fun karaokeStage_emptyLines_isIntroWithoutText() {
        val stage = karaokeStage(emptyList(), 1_000)
        assertEquals(KaraokePhase.INTRO, stage.phase)
        assertTrue(stage.fadedLines.isEmpty())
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
