package com.safonov.yamatv14.data.repo

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.WaveBatch
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveQueueTest {

    private fun track(id: String) = Track(id, "Трек $id", "Артист")

    @Test
    fun buildWaveQueue_fetchesUntilTargetAndDedupes() = runBlocking {
        val batches = listOf(
            WaveBatch(listOf(track("1"), track("2"), track("3")), "b1"),
            WaveBatch(listOf(track("3"), track("4"), track("5")), "b2")
        )
        var calls = 0
        val (tracks, batchByTrack) = buildWaveQueue(
            fetchBatch = { batches[calls++] },
            target = 5,
            maxBatches = 3
        )
        assertEquals(2, calls)
        assertEquals(listOf("1", "2", "3", "4", "5"), tracks.map { it.id })
        assertEquals("b1", batchByTrack["1"])
        assertEquals("b2", batchByTrack["3"])
        assertEquals("b2", batchByTrack["5"])
    }

    @Test
    fun buildWaveQueue_batchWithoutFreshTracksStops() = runBlocking {
        val batches = listOf(
            WaveBatch(listOf(track("1"), track("2")), "b1"),
            WaveBatch(listOf(track("1"), track("2")), "b2")
        )
        var calls = 0
        val (tracks, _) = buildWaveQueue(
            fetchBatch = { batches[calls++] },
            target = 15,
            maxBatches = 3
        )
        assertEquals(2, calls)
        assertEquals(listOf("1", "2"), tracks.map { it.id })
    }

    @Test
    fun loadWaveQueue_emptyResponse_throwsWithoutSearchFallback() = runBlocking {
        var calls = 0
        val error = runCatching {
            loadWaveQueue(fetchBatch = {
                calls += 1
                WaveBatch(emptyList(), null)
            })
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Не удалось получить треки Волны. Попробуйте ещё раз.", error?.message)
        assertEquals(1, calls)
    }

    @Test
    fun mergeWaveBatch_returnsOnlyFreshTracks() {
        val seen = linkedSetOf("1", "2")
        val batchByTrack = mutableMapOf<String, String?>("1" to "b1", "2" to "b1")
        val fresh = mergeWaveBatch(
            WaveBatch(listOf(track("2"), track("3"), track("4")), "b2"),
            seen,
            batchByTrack
        )
        assertEquals(listOf("3", "4"), fresh.map { it.id })
        assertEquals(setOf("1", "2", "3", "4"), seen)
        assertEquals("b2", batchByTrack["2"])
        assertEquals("b2", batchByTrack["4"])
    }
}
