package com.safonov.yamatv14.data.history

import android.content.Context
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Локальная история воспроизведения (P10-01): треки, которые играли в приложении,
 * по аккаунту (uid), не больше лимита из «Настроек» (50–100).
 * Хранится в SharedPreferences `play_history` как список записей с uid и временем.
 */
class PlayHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _history = MutableStateFlow(readEntries())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    /** Записывает проигранный трек в начало истории аккаунта [uid]; повтор не копится. */
    fun record(uid: Long, track: Track, limit: Int, playedAt: Long = System.currentTimeMillis()) {
        if (uid <= 0 || track.id.isBlank()) return
        val updated = recordHistoryEntry(_history.value, uid, track, limit, playedAt)
        persist(updated)
        _history.value = updated
    }

    /** История аккаунта [uid] в пределах лимита [limit]. */
    fun tracks(uid: Long, limit: Int): List<Track> {
        if (uid <= 0) return emptyList()
        val clamped = clampHistoryLimit(limit)
        return _history.value
            .filter { it.uid == uid }
            .sortedByDescending { it.playedAt }
            .take(clamped)
            .map { it.track }
    }

    /** История аккаунта без применения лимита (для проверки и тестов). */
    fun allFor(uid: Long): List<Track> = _history.value
        .filter { it.uid == uid }
        .sortedByDescending { it.playedAt }
        .map { it.track }

    /** Обрезает сохранённые истории всех аккаунтов под новый лимит (из «Настроек»). */
    fun trim(limit: Int) {
        val limitValue = clampHistoryLimit(limit)
        val trimmed = _history.value
            .groupBy { it.uid }
            .flatMap { (_, entries) -> entries.sortedByDescending { it.playedAt }.take(limitValue) }
        if (trimmed.size == _history.value.size) return
        persist(trimmed)
        _history.value = trimmed
    }

    fun clear(uid: Long) {
        val updated = _history.value.filterNot { it.uid == uid }
        persist(updated)
        _history.value = updated
    }

    private fun readEntries(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return decodeHistoryEntries(raw)
    }

    private fun persist(entries: List<HistoryEntry>) {
        prefs.edit().putString(KEY_ENTRIES, encodeHistoryEntries(entries)).apply()
    }

    companion object {
        const val PREFS_NAME = "play_history"
        const val MIN_LIMIT = 50
        const val MAX_LIMIT = 100
        const val DEFAULT_LIMIT = 100
        private const val KEY_ENTRIES = "entries"
    }
}

data class HistoryEntry(val uid: Long, val track: Track, val playedAt: Long)

/**
 * Чистая логика записи в историю: трек встаёт в начало истории своего аккаунта,
 * повтор того же трека не копится, лишнее сверх лимита отрезается; чужие аккаунты не трогаются.
 */
internal fun recordHistoryEntry(
    entries: List<HistoryEntry>,
    uid: Long,
    track: Track,
    limit: Int,
    playedAt: Long = System.currentTimeMillis()
): List<HistoryEntry> {
    if (uid <= 0 || track.id.isBlank()) return entries
    val limitValue = clampHistoryLimit(limit)
    val others = entries.filter { it.uid != uid }
    val mine = entries
        .filter { it.uid == uid && it.track.id != track.id }
        .toMutableList()
        .apply { add(0, HistoryEntry(uid, track, playedAt)) }
        .sortedByDescending { it.playedAt }
        .take(limitValue)
    return others + mine
}

/** Значение в допустимом диапазоне 50–100; ближайшее из шага 10 (50, 60, …, 100). */
internal fun clampHistoryLimit(value: Int): Int {
    val steps = listOf(50, 60, 70, 80, 90, 100)
    return steps.minByOrNull { kotlin.math.abs(it - value) } ?: PlayHistoryStore.DEFAULT_LIMIT
}

/** Следующее значение по кругу: 50 → 60 → … → 100 → 50. */
internal fun nextHistoryLimit(current: Int): Int {
    val steps = listOf(50, 60, 70, 80, 90, 100)
    val index = steps.indexOf(clampHistoryLimit(current))
    return steps[(index + 1) % steps.size]
}

/** Сдвиг по шагу (Left/Right) с упором в края диапазона. */
internal fun shiftHistoryLimit(current: Int, delta: Int): Int {
    val steps = listOf(50, 60, 70, 80, 90, 100)
    val index = steps.indexOf(clampHistoryLimit(current))
    return steps[(index + delta).coerceIn(0, steps.lastIndex)]
}

internal fun historyLimitLabel(limit: Int): String = "${clampHistoryLimit(limit)} треков"

internal fun encodeHistoryEntries(entries: List<HistoryEntry>): String {
    val arr = JSONArray()
    entries.forEach { entry ->
        arr.put(
            JSONObject()
                .put("uid", entry.uid)
                .put("playedAt", entry.playedAt)
                .put("id", entry.track.id)
                .put("title", entry.track.title)
                .put("artist", entry.track.artist)
                .put("durationMs", entry.track.durationMs)
                .apply { entry.track.coverUri?.let { put("coverUri", it) } }
        )
    }
    return arr.toString()
}

internal fun decodeHistoryEntries(raw: String?): List<HistoryEntry> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(raw)
        val result = mutableListOf<HistoryEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val uid = o.optLong("uid", 0L)
            if (uid <= 0L) continue
            result += HistoryEntry(
                uid = uid,
                track = Track(
                    id = id,
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    durationMs = o.optLong("durationMs", 0L),
                    coverUri = o.optString("coverUri").takeIf { it.isNotBlank() && it != "null" }
                ),
                playedAt = o.optLong("playedAt", 0L)
            )
        }
        result.groupBy { it.uid }
            .flatMap { (_, entries) -> entries.sortedByDescending { it.playedAt }.take(PlayHistoryStore.MAX_LIMIT) }
    } catch (e: Exception) {
        emptyList()
    }
}
