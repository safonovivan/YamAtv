package com.safonov.yamatv14.player

import com.safonov.yamatv14.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlayerStateStoreTest {

    private fun track(id: String) = Track(id, "Трек $id", "Артист $id", 180_000L)

    @Test
    fun encodeDecode_roundTrip() {
        val queue = listOf(track("1"), track("2"), track("3"))
        val saved = SavedPlayerState(
            queue = queue,
            originalQueue = queue,
            index = 2,
            positionMs = 42_500L,
            repeatMode = RepeatMode.ALL,
            shuffleEnabled = true,
            kind = QueueKind.LIKES,
            source = "Мне нравится"
        )
        val decoded = decodePlayerState(encodePlayerState(saved))
        assertEquals(saved, decoded)
        assertEquals("Трек 2", decoded?.queue?.get(1)?.title)
        assertEquals(180_000L, decoded?.queue?.get(1)?.durationMs)
    }

    @Test
    fun encodeDecode_keepsTrackCover() {
        val withCover = track("1").copy(coverUri = "https://avatars.mds.yandex.net/get-music-content/1/%%/600x600")
        val withoutCover = track("2")
        val queue = listOf(withCover, withoutCover)
        val saved = SavedPlayerState(
            queue = queue,
            originalQueue = queue,
            index = 0,
            positionMs = 0L,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false,
            kind = QueueKind.WAVE
        )
        val decoded = decodePlayerState(encodePlayerState(saved))
        assertEquals(withCover.coverUri, decoded?.queue?.get(0)?.coverUri)
        assertNull(decoded?.queue?.get(1)?.coverUri)
    }

    @Test
    fun decodePlayerState_invalidOrEmpty_returnsNull() {
        assertNull(decodePlayerState(null))
        assertNull(decodePlayerState(""))
        assertNull(decodePlayerState("not json"))
        assertNull(decodePlayerState("{}"))
        assertNull(decodePlayerState("""{"queue":[]}"""))
    }

    @Test
    fun decodePlayerState_clampsIndexAndFallsBackToQueue() {
        val json = """{"queue":[{"id":"1","title":"A","artist":"B"}],"index":99,"positionMs":-5,"repeat":"bogus","kind":"bogus"}"""
        val decoded = decodePlayerState(json)
        assertEquals(0, decoded?.index)
        assertEquals(0L, decoded?.positionMs)
        assertEquals(RepeatMode.OFF, decoded?.repeatMode)
        assertEquals(QueueKind.OTHER, decoded?.kind)
        assertEquals(listOf("1"), decoded?.originalQueue?.map { it.id })
    }

    @Test
    fun repeatMode_cyclesAndParsesWire() {
        assertEquals(RepeatMode.ALL, RepeatMode.OFF.next())
        assertEquals(RepeatMode.ONE, RepeatMode.ALL.next())
        assertEquals(RepeatMode.OFF, RepeatMode.ONE.next())
        assertEquals(RepeatMode.ONE, RepeatMode.fromWire("one"))
        assertEquals(RepeatMode.OFF, RepeatMode.fromWire("unknown"))
        assertEquals(RepeatMode.OFF, RepeatMode.fromWire(null))
    }

    @Test
    fun supportsRepeatShuffle_likesAlbumPlaylistHistory() {
        assertTrue(QueueKind.LIKES.supportsRepeatShuffle)
        assertTrue(QueueKind.ALBUM.supportsRepeatShuffle)
        assertTrue(QueueKind.PLAYLIST.supportsRepeatShuffle)
        assertTrue(QueueKind.HISTORY.supportsRepeatShuffle)
        listOf(
            QueueKind.WAVE,
            QueueKind.ROTOR,
            QueueKind.SEARCH,
            QueueKind.GENRE,
            QueueKind.HITS,
            QueueKind.OTHER
        ).forEach { assertFalse(it.supportsRepeatShuffle) }
        assertTrue(PlayerState(kind = QueueKind.ALBUM).supportsRepeatShuffle)
        assertTrue(PlayerState(kind = QueueKind.PLAYLIST).supportsRepeatShuffle)
        assertTrue(PlayerState(kind = QueueKind.HISTORY).supportsRepeatShuffle)
        assertFalse(PlayerState(kind = QueueKind.WAVE).supportsRepeatShuffle)
        assertEquals(QueueKind.SEARCH, QueueKind.fromWire("search"))
        assertEquals(QueueKind.OTHER, QueueKind.fromWire("nope"))
    }

    @Test
    fun encodeDecode_keepsQueueSource() {
        val queue = listOf(track("1"), track("2"))
        val saved = SavedPlayerState(
            queue = queue,
            originalQueue = queue,
            index = 1,
            positionMs = 10_000L,
            repeatMode = RepeatMode.ONE,
            shuffleEnabled = true,
            kind = QueueKind.PLAYLIST,
            source = "Плейлист «Дорога»"
        )
        assertEquals("Плейлист «Дорога»", decodePlayerState(encodePlayerState(saved))?.source)
    }

    @Test
    fun defaultQueueSource_coversKindsAndLegacyStateFallsBack() {
        assertEquals("Моя волна", defaultQueueSource(QueueKind.WAVE))
        assertEquals("Мне нравится", defaultQueueSource(QueueKind.LIKES))
        assertEquals("История", defaultQueueSource(QueueKind.HISTORY))
        assertEquals("Жанры", defaultQueueSource(QueueKind.GENRE))
        assertEquals("Альбом", defaultQueueSource(QueueKind.ALBUM))
        assertEquals("Плейлист", defaultQueueSource(QueueKind.PLAYLIST))
        assertEquals("Поиск", defaultQueueSource(QueueKind.SEARCH))
        assertEquals("Хиты", defaultQueueSource(QueueKind.HITS))
        assertNull(defaultQueueSource(QueueKind.OTHER))
        // Старое сохранение без поля source читается с source = null.
        val legacy = """{"queue":[{"id":"1","title":"A","artist":"B"}],"kind":"history"}"""
        assertNull(decodePlayerState(legacy)?.source)
        assertEquals(QueueKind.HISTORY, decodePlayerState(legacy)?.kind)
    }

    @Test
    fun refreshedWaveQueue_keepsCurrentFirstAndDropsDuplicates() {
        val current = track("2")
        val fresh = listOf(track("2"), track("3"), track("1"), track("3"), track("4"))
        val refreshed = refreshedWaveQueue(current, fresh)
        assertEquals(listOf("2", "3", "1", "4"), refreshed.map { it.id })
        assertEquals(current, refreshed.first())
    }

    @Test
    fun refreshedWaveQueue_withoutCurrent_usesFreshTracks() {
        val refreshed = refreshedWaveQueue(null, listOf(track("7"), track("7"), track("8")))
        assertEquals(listOf("7", "8"), refreshed.map { it.id })
    }

    @Test
    fun shuffledAroundCurrent_keepsCurrentFirstAndAllTracks() {
        val current = track("2")
        val others = listOf(track("1"), track("3"), track("4"), track("5"))
        val shuffled = shuffledAroundCurrent(current, others, Random(7))
        assertEquals(current, shuffled.first())
        assertEquals(setOf("1", "2", "3", "4", "5"), shuffled.map { it.id }.toSet())
        assertEquals(5, shuffled.size)
        assertEquals(listOf("1", "3", "4", "5"), shuffled.drop(1).map { it.id }.sorted())
    }
}
