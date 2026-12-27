package com.safonov.yamatv14.data.history

import com.safonov.yamatv14.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayHistoryTest {

    private fun track(id: String) = Track(id, "Трек $id", "Артист $id", 180_000L, "https://cover/$id")

    @Test
    fun clampHistoryLimit_snapsTo50through100Step10() {
        assertEquals(50, clampHistoryLimit(0))
        assertEquals(50, clampHistoryLimit(50))
        assertEquals(60, clampHistoryLimit(61))
        assertEquals(80, clampHistoryLimit(80))
        assertEquals(100, clampHistoryLimit(100))
        assertEquals(100, clampHistoryLimit(200))
    }

    @Test
    fun nextHistoryLimit_cycles50to100Step10() {
        assertEquals(60, nextHistoryLimit(50))
        assertEquals(100, nextHistoryLimit(90))
        assertEquals(50, nextHistoryLimit(100))
        assertEquals(60, nextHistoryLimit(10))
    }

    @Test
    fun shiftHistoryLimit_clampsAtEdges() {
        assertEquals(50, shiftHistoryLimit(50, -1))
        assertEquals(60, shiftHistoryLimit(50, 1))
        assertEquals(70, shiftHistoryLimit(80, -1))
        assertEquals(100, shiftHistoryLimit(100, 1))
    }

    @Test
    fun recordHistoryEntry_movesTrackToFrontWithoutDuplicates() {
        var entries = emptyList<HistoryEntry>()
        entries = recordHistoryEntry(entries, 7L, track("1"), 100, playedAt = 1000)
        entries = recordHistoryEntry(entries, 7L, track("2"), 100, playedAt = 2000)
        entries = recordHistoryEntry(entries, 7L, track("1"), 100, playedAt = 3000)
        assertEquals(listOf("1", "2"), entries.filter { it.uid == 7L }.map { it.track.id })
        assertEquals(2, entries.size)
    }

    @Test
    fun recordHistoryEntry_trimsPerAccountLimit() {
        var entries = emptyList<HistoryEntry>()
        for (i in 1..60) {
            entries = recordHistoryEntry(entries, 7L, track(i.toString()), 50, playedAt = i * 1000L)
        }
        val mine = entries.filter { it.uid == 7L }
        assertEquals(50, mine.size)
        assertEquals("60", mine.first().track.id)
        assertEquals("11", mine.last().track.id)
        assertTrue(mine.none { it.track.id == "1" })
    }

    @Test
    fun recordHistoryEntry_keepsOtherAccountsIsolated() {
        var entries = recordHistoryEntry(emptyList(), 7L, track("a"), 100, playedAt = 1000)
        entries = recordHistoryEntry(entries, 8L, track("b"), 100, playedAt = 2000)
        entries = recordHistoryEntry(entries, 7L, track("c"), 100, playedAt = 3000)
        assertEquals(listOf("c", "a"), entries.filter { it.uid == 7L }.map { it.track.id })
        assertEquals(listOf("b"), entries.filter { it.uid == 8L }.map { it.track.id })
    }

    @Test
    fun encodeDecodeHistoryEntries_roundTrip() {
        val entries = listOf(
            HistoryEntry(7L, track("a"), 2000L),
            HistoryEntry(8L, track("b"), 1000L)
        )
        val decoded = decodeHistoryEntries(encodeHistoryEntries(entries))
        assertEquals(entries, decoded)
    }

    @Test
    fun decodeHistoryEntries_skipsBrokenRecords() {
        val raw = "[{\"uid\":0,\"id\":\"x\"},{\"uid\":7,\"id\":\"a\",\"title\":\"T\",\"artist\":\"A\",\"playedAt\":5}]"
        val decoded = decodeHistoryEntries(raw)
        assertEquals(1, decoded.size)
        assertEquals("a", decoded.first().track.id)
        assertEquals(5L, decoded.first().playedAt)
    }
}
