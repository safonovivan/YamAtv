package com.safonov.yamatv14.player

import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsControllerTest {

    private val track = Track(id = "1", title = "Песня", artist = "Исполнитель", durationMs = 180_000L)
    private val lrc = "[00:01.00]Раз\n[00:03.00]Два"

    @Test
    fun requestFor_loadsLrcAndOpensScreen() = runBlocking {
        val controller = LyricsController(this) { lrc }
        controller.requestFor(track)
        yield()
        val state = controller.state.value
        assertTrue(state.visible)
        assertEquals("1", state.trackId)
        assertEquals(2, state.lines.size)
        assertEquals("Раз", state.lines[0].text)
    }

    @Test
    fun requestFor_plainTextOnly_doesNotOpen() = runBlocking {
        val controller = LyricsController(this) { "Просто текст без таймкодов" }
        controller.requestFor(track)
        yield()
        assertFalse(controller.state.value.visible)
    }

    @Test
    fun requestFor_cachesPerTrackAndClosesOnTrackWithoutLyrics() = runBlocking {
        var calls = 0
        val fetched = mutableListOf<String>()
        val other = Track(id = "2", title = "Другая", artist = "Исполнитель")
        val controller = LyricsController(this) { t ->
            calls += 1
            fetched += t.id
            if (t.id == "1") lrc else "обычный текст"
        }
        controller.requestFor(track)
        yield()
        assertTrue(controller.state.value.visible)
        // Повторное нажатие — из кэша, без нового запроса.
        controller.requestFor(track)
        yield()
        assertEquals(1, calls)
        // Смена трека при открытом экране: новый трек без синхронного текста — экран закрыт.
        controller.onTrackChanged(other)
        yield()
        assertEquals(2, calls)
        assertFalse(controller.state.value.visible)
        assertEquals(listOf("1", "2"), fetched)
    }

    @Test
    fun trackChangeWhileVisible_loadsNewTrack() = runBlocking {
        val other = Track(id = "2", title = "Другая", artist = "Исполнитель")
        val controller = LyricsController(this) { t -> if (t.id == "1") lrc else "[00:02.00]Новый" }
        controller.requestFor(track)
        yield()
        controller.onTrackChanged(other)
        yield()
        assertTrue(controller.state.value.visible)
        assertEquals("2", controller.state.value.trackId)
        assertEquals("Новый", controller.state.value.lines.single().text)
        controller.close()
        assertFalse(controller.state.value.visible)
    }

    @Test
    fun togglePin_pinsAndOpensForTrackWithLyrics() = runBlocking {
        val controller = LyricsController(this) { lrc }
        controller.togglePin(track)
        yield()
        val state = controller.state.value
        assertTrue(state.pinned)
        assertTrue(state.visible)
    }

    @Test
    fun togglePin_secondTapUnpinsAndNextTrackDoesNotAutoOpen() = runBlocking {
        val other = Track(id = "2", title = "Другая", artist = "Исполнитель")
        val controller = LyricsController(this) { lrc }
        controller.togglePin(track)
        yield()
        assertTrue(controller.state.value.pinned)
        controller.togglePin(track)
        assertFalse(controller.state.value.pinned)
        controller.close()
        controller.onTrackChanged(other)
        yield()
        assertFalse(controller.state.value.visible)
    }

    @Test
    fun pinned_autoOpensOnTrackWithLyricsAndStaysHiddenWithoutLyrics() = runBlocking {
        val other = Track(id = "2", title = "Другая", artist = "Исполнитель")
        val third = Track(id = "3", title = "Третья", artist = "Исполнитель")
        val controller = LyricsController(this) { t ->
            when (t.id) {
                "1" -> lrc
                "2" -> "обычный текст"
                else -> "[00:01.00]Третья"
            }
        }
        controller.togglePin(track)
        yield()
        assertTrue(controller.state.value.visible)
        // Back: экран закрыт, фиксация остаётся.
        controller.close()
        assertFalse(controller.state.value.visible)
        assertTrue(controller.state.value.pinned)
        // Трек без синхронного текста — экран не открывается.
        controller.onTrackChanged(other)
        yield()
        assertFalse(controller.state.value.visible)
        // Следующий трек с текстом — экран открывается сам.
        controller.onTrackChanged(third)
        yield()
        assertTrue(controller.state.value.visible)
        assertEquals("3", controller.state.value.trackId)
        assertEquals("Третья", controller.state.value.lines.single().text)
        assertTrue(controller.state.value.pinned)
    }

    @Test
    fun pinned_noLyricsAtPinTime_staysPinnedAndOpensLater() = runBlocking {
        val noLyrics = Track(id = "5", title = "Без текста", artist = "Исполнитель")
        val withLyrics = Track(id = "6", title = "С текстом", artist = "Исполнитель")
        val controller = LyricsController(this) { t -> if (t.id == "6") lrc else null }
        controller.onTrackChanged(noLyrics)
        controller.togglePin(noLyrics)
        yield()
        assertTrue(controller.state.value.pinned)
        assertFalse(controller.state.value.visible)
        controller.onTrackChanged(withLyrics)
        yield()
        assertTrue(controller.state.value.visible)
        assertEquals("6", controller.state.value.trackId)
    }

    @Test
    fun reopenCurrent_afterBack_reopensSameTrackFromCache() = runBlocking {
        var calls = 0
        val controller = LyricsController(this) {
            calls += 1
            lrc
        }
        controller.togglePin(track)
        yield()
        assertTrue(controller.state.value.visible)
        controller.close()
        assertFalse(controller.state.value.visible)
        // Вниз из очереди плеера — караоке снова открыто, из кэша, без нового запроса.
        assertTrue(controller.reopenCurrent())
        assertTrue(controller.state.value.visible)
        assertEquals(2, controller.state.value.lines.size)
        assertTrue(controller.state.value.pinned)
        assertEquals(1, calls)
    }

    @Test
    fun reopenCurrent_withoutSyncedLyrics_returnsFalse() = runBlocking {
        val controller = LyricsController(this) { null }
        controller.onTrackChanged(track)
        controller.togglePin(track)
        yield()
        assertFalse(controller.state.value.visible)
        assertFalse(controller.reopenCurrent())
        assertFalse(controller.state.value.visible)
    }
}
