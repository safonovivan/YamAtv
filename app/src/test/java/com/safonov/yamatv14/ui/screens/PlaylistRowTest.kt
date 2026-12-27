package com.safonov.yamatv14.ui.screens

import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.ui.components.DemoItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistRowTest {

    @Test
    fun ownPlaylistsFirstThenLiked() {
        val own = listOf(Playlist(42, 1, "Новый год", 5, "https://cover/own"))
        val liked = listOf(Playlist(555, 1003, "Для Вани", 7, "https://cover/liked"))
        assertEquals(
            listOf(
                DemoItem("42_1", "Новый год", "5 треков", "https://cover/own"),
                DemoItem("555_1003", "Для Вани", "7 треков", "https://cover/liked")
            ),
            playlistRowItems(own, liked)
        )
    }

    @Test
    fun duplicatesAndInvalidLiked_areSkipped() {
        val own = listOf(Playlist(42, 1, "Свой", 1))
        val liked = listOf(
            Playlist(42, 1, "Дубль своего", 1),
            Playlist(0, 5, "Без владельца", 2),
            Playlist(556, 2, "Сохранился", 3)
        )
        assertEquals(
            listOf(
                DemoItem("42_1", "Свой", "1 трек", null),
                DemoItem("556_2", "Сохранился", "3 трека", null)
            ),
            playlistRowItems(own, liked)
        )
    }
}
