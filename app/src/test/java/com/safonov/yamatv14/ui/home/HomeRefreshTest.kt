package com.safonov.yamatv14.ui.home

import com.safonov.yamatv14.data.model.Album
import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRefreshTest {

    private fun track(id: String) = Track(id = id, title = "Трек $id", artist = "Исполнитель")
    private fun playlist(kind: Int, title: String) = Playlist(ownerUid = 1L, kind = kind, title = title)
    private fun album(id: String, title: String) = Album(id = id, title = title, artist = "Исполнитель")

    private fun currentState() = HomeUiState(
        likedTracks = listOf(track("1")),
        playlists = listOf(playlist(1, "Мой плейлист")),
        likedPlaylists = listOf(playlist(2, "Вам понравился")),
        newAlbums = listOf(album("a1", "Новинка 1")),
        chartTracks = listOf(track("c1"))
    )

    @Test
    fun success_replacesAllRowsAndShowsOkToast() {
        val current = currentState()
        val freshLikes = listOf(track("2"), track("1"))
        val freshPlaylists = listOf(playlist(3, "Новый плейлист"))
        val freshLikedPlaylists = listOf(playlist(4, "Чужой плейлист"))
        val freshAlbums = listOf(album("a2", "Новинка 2"))
        val freshChart = listOf(track("c2"))
        val outcome = homeRefreshResult(
            current = current,
            likedTracks = Result.success(freshLikes),
            playlists = Result.success(freshPlaylists),
            likedPlaylists = Result.success(freshLikedPlaylists),
            newAlbums = Result.success(freshAlbums),
            chartTracks = Result.success(freshChart)
        )
        assertEquals(freshLikes, outcome.likedTracks)
        assertEquals(freshPlaylists, outcome.playlists)
        assertEquals(freshLikedPlaylists, outcome.likedPlaylists)
        assertEquals(freshAlbums, outcome.newAlbums)
        assertEquals(freshChart, outcome.chartTracks)
        assertTrue(outcome.allSucceeded)
        assertEquals(HOME_REFRESH_OK, outcome.toast)
    }

    @Test
    fun successEmptyRow_replacesWithEmptyListAndShowsOkToast() {
        val current = currentState()
        val outcome = homeRefreshResult(
            current = current,
            likedTracks = Result.success(emptyList()),
            playlists = Result.success(current.playlists),
            likedPlaylists = Result.success(current.likedPlaylists),
            newAlbums = Result.success(current.newAlbums),
            chartTracks = Result.success(current.chartTracks)
        )
        assertEquals(emptyList<Track>(), outcome.likedTracks)
        assertTrue(outcome.allSucceeded)
        assertEquals(HOME_REFRESH_OK, outcome.toast)
    }

    @Test
    fun failure_keepsFailedRowAndUpdatesOthers_failedToastWithoutReason() {
        val current = currentState()
        val freshChart = listOf(track("c2"))
        val outcome = homeRefreshResult(
            current = current,
            likedTracks = Result.failure(IllegalStateException("Нет подключения к интернету")),
            playlists = Result.success(listOf(playlist(3, "Новый плейлист"))),
            likedPlaylists = Result.success(current.likedPlaylists),
            newAlbums = Result.success(current.newAlbums),
            chartTracks = Result.success(freshChart)
        )
        assertEquals(current.likedTracks, outcome.likedTracks)
        assertEquals(listOf(playlist(3, "Новый плейлист")), outcome.playlists)
        assertEquals(freshChart, outcome.chartTracks)
        assertFalse(outcome.allSucceeded)
        assertEquals(HOME_REFRESH_FAILED, outcome.toast)
    }

    @Test
    fun allFailed_keepsAllRowsAndShowsFailedToast() {
        val current = currentState()
        val failure = Result.failure<List<Track>>(IllegalStateException("Ошибка"))
        val outcome = homeRefreshResult(
            current = current,
            likedTracks = failure,
            playlists = Result.failure(IllegalStateException("Ошибка")),
            likedPlaylists = Result.failure(IllegalStateException("Ошибка")),
            newAlbums = Result.failure(IllegalStateException("Ошибка")),
            chartTracks = Result.failure(IllegalStateException("Ошибка"))
        )
        assertEquals(current.likedTracks, outcome.likedTracks)
        assertEquals(current.playlists, outcome.playlists)
        assertEquals(current.likedPlaylists, outcome.likedPlaylists)
        assertEquals(current.newAlbums, outcome.newAlbums)
        assertEquals(current.chartTracks, outcome.chartTracks)
        assertFalse(outcome.allSucceeded)
        assertEquals(HOME_REFRESH_FAILED, outcome.toast)
    }
}
