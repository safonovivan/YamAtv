package com.safonov.yamatv14.data.repo

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.GenreSession
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreQueueTest {

    private fun track(id: String) = Track(id, "Трек $id", "Артист")

    @Test
    fun buildGenreQueue_createsSessionThenFillsDedupedBatches() = runBlocking {
        var sessionCalls = 0
        val calls = mutableListOf<Pair<String, List<String>>>()
        val (tracks, flow) = buildGenreQueue(
            genreId = "rock",
            cachedSessionId = null,
            cachedAnchorTrackId = null,
            fetchSession = {
                sessionCalls += 1
                GenreSession(listOf(track("1"), track("2")), "sess-1")
            },
            fetchNextTracks = { sessionId, queue ->
                calls += sessionId to queue
                if (calls.size == 1) listOf(track("2"), track("3")) else listOf(track("4"), track("5"))
            },
            target = 4,
            maxBatches = 3
        )
        assertEquals(GenreFlow("sess-1", "1"), flow)
        assertEquals(listOf("1", "2", "3", "4", "5"), tracks.map { it.id })
        assertEquals(1, sessionCalls)
        assertEquals(
            listOf("sess-1" to listOf("1", "2"), "sess-1" to listOf("1", "2", "3")),
            calls
        )
    }

    @Test
    fun buildGenreQueue_reusesCachedSessionWithoutNewSession() = runBlocking {
        var sessionCalls = 0
        val anchors = mutableListOf<List<String>>()
        val (tracks, flow) = buildGenreQueue(
            genreId = "rock",
            cachedSessionId = "sess-1",
            cachedAnchorTrackId = "anchor-0",
            fetchSession = {
                sessionCalls += 1
                GenreSession(emptyList(), null)
            },
            fetchNextTracks = { _, queue ->
                anchors += queue
                listOf(track("7"), track("8"))
            },
            target = 20,
            maxBatches = 3
        )
        assertEquals(0, sessionCalls)
        assertEquals(GenreFlow("sess-1", "anchor-0"), flow)
        assertEquals(listOf("7", "8"), tracks.map { it.id })
        assertEquals(
            listOf(
                listOf("anchor-0"),
                listOf("anchor-0", "7", "8"),
                listOf("anchor-0", "7", "8")
            ),
            anchors
        )
    }

    @Test
    fun buildGenreQueue_continuesAfterDuplicateBatch() = runBlocking {
        var calls = 0
        val (tracks, flow) = buildGenreQueue(
            genreId = "rock",
            cachedSessionId = null,
            cachedAnchorTrackId = null,
            fetchSession = { GenreSession(listOf(track("1")), "sess-1") },
            fetchNextTracks = { _, _ ->
                calls += 1
                when (calls) {
                    1 -> listOf(track("1"))
                    2 -> listOf(track("2"))
                    else -> listOf(track("3"), track("4"))
                }
            },
            target = 4,
            maxBatches = 3
        )
        assertEquals(GenreFlow("sess-1", "1"), flow)
        assertEquals(listOf("1", "2", "3", "4"), tracks.map { it.id })
        assertEquals(3, calls)
    }

    @Test
    fun buildGenreQueue_emptyResultThrowsWithoutSearchFallback() = runBlocking {
        var failed = false
        try {
            buildGenreQueue(
                genreId = "rock",
                cachedSessionId = null,
                cachedAnchorTrackId = null,
                fetchSession = { GenreSession(emptyList(), "sess-1") },
                fetchNextTracks = { _, _ -> emptyList() },
                target = 20,
                maxBatches = 3
            )
        } catch (e: ApiException) {
            failed = true
        }
        assertTrue(failed)
    }
}
