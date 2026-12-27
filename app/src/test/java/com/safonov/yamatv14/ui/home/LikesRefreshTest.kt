package com.safonov.yamatv14.ui.home

import com.safonov.yamatv14.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class LikesRefreshTest {

    private fun track(id: String) = Track(id = id, title = "Трек $id", artist = "Исполнитель")

    @Test
    fun success_replacesLikesWithFreshListAndShowsOkToast() {
        val current = listOf(track("1"))
        val fresh = listOf(track("2"), track("1"))
        val outcome = likesRefreshResult(current, Result.success(fresh))
        assertEquals(fresh, outcome.tracks)
        assertEquals(LIKES_REFRESH_OK, outcome.toast)
    }

    @Test
    fun successEmpty_replacesWithEmptyListAndShowsOkToast() {
        val current = listOf(track("1"))
        val outcome = likesRefreshResult(current, Result.success(emptyList()))
        assertEquals(emptyList<Track>(), outcome.tracks)
        assertEquals(LIKES_REFRESH_OK, outcome.toast)
    }

    @Test
    fun failure_keepsCurrentListAndShowsReason() {
        val current = listOf(track("1"))
        val outcome = likesRefreshResult(
            current,
            Result.failure(IllegalStateException("Нет подключения к интернету. Проверьте сеть."))
        )
        assertEquals(current, outcome.tracks)
        assertEquals("$LIKES_REFRESH_FAILED: Нет подключения к интернету. Проверьте сеть.", outcome.toast)
    }

    @Test
    fun failureWithoutMessage_showsShortToast() {
        val current = listOf(track("1"))
        val outcome = likesRefreshResult(current, Result.failure(IllegalStateException("  ")))
        assertEquals(current, outcome.tracks)
        assertEquals(LIKES_REFRESH_FAILED, outcome.toast)
    }
}
