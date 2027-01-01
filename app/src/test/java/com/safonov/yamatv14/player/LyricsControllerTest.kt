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
}
