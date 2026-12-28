package com.safonov.yamatv14.player

import com.safonov.yamatv14.data.model.Track
import kotlin.random.Random

/** Режим повтора очереди. */
enum class RepeatMode(val wire: String, val label: String) {
    OFF("off", "выкл"),
    ALL("all", "вся очередь"),
    ONE("one", "один трек");

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        fun fromWire(value: String?): RepeatMode =
            entries.firstOrNull { it.wire == value } ?: OFF
    }
}

/** Источник очереди; повтор и перемешивание доступны для «Мне нравится», альбомов, плейлистов и истории. */
enum class QueueKind(val wire: String) {
    WAVE("wave"),
    ROTOR("rotor"),
    LIKES("likes"),
    ALBUM("album"),
    PLAYLIST("playlist"),
    SEARCH("search"),
    HISTORY("history"),
    GENRE("genre"),
    HITS("hits"),
    OTHER("other");

    val supportsRepeatShuffle: Boolean
        get() = this == LIKES || this == ALBUM || this == PLAYLIST || this == HISTORY

    companion object {
        fun fromWire(value: String?): QueueKind =
            entries.firstOrNull { it.wire == value } ?: OTHER
    }
}

data class PlayerState(
    val connected: Boolean = false,
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val kind: QueueKind = QueueKind.OTHER,
    val error: String? = null,
    /** Подпись источника очереди для строки статуса плеера: «Моя волна», «Плейлист «…»» и т.п. */
    val source: String? = null
) {
    val supportsRepeatShuffle: Boolean get() = kind.supportsRepeatShuffle
}

/** Запасная подпись источника по типу очереди (для старых сохранённых состояний без source). */
internal fun defaultQueueSource(kind: QueueKind): String? = when (kind) {
    QueueKind.WAVE, QueueKind.ROTOR -> "Моя волна"
    QueueKind.LIKES -> "Мне нравится"
    QueueKind.ALBUM -> "Альбом"
    QueueKind.PLAYLIST -> "Плейлист"
    QueueKind.GENRE -> "Жанры"
    QueueKind.HISTORY -> "История"
    QueueKind.SEARCH -> "Поиск"
    QueueKind.HITS -> "Хиты"
    QueueKind.OTHER -> null
}

/** Перемешивание: текущий трек остаётся первым, остальные — в случайном порядке. */
internal fun shuffledAroundCurrent(current: Track, others: List<Track>, random: Random): List<Track> =
    listOf(current) + others.shuffled(random)
