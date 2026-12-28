package com.safonov.yamatv14.player

import android.content.Context
import com.safonov.yamatv14.data.model.Track
import org.json.JSONArray
import org.json.JSONObject

/** Снимок состояния плеера для сохранения между запусками. */
data class SavedPlayerState(
    val queue: List<Track>,
    val originalQueue: List<Track>,
    val index: Int,
    val positionMs: Long,
    val repeatMode: RepeatMode,
    val shuffleEnabled: Boolean,
    val kind: QueueKind,
    val source: String? = null
)

internal fun encodePlayerState(state: SavedPlayerState): String =
    JSONObject()
        .put("queue", encodeTracks(state.queue))
        .put("originalQueue", encodeTracks(state.originalQueue))
        .put("index", state.index)
        .put("positionMs", state.positionMs)
        .put("repeat", state.repeatMode.wire)
        .put("shuffle", state.shuffleEnabled)
        .put("kind", state.kind.wire)
        .apply { state.source?.takeIf { it.isNotBlank() }?.let { put("source", it) } }
        .toString()

internal fun decodePlayerState(json: String?): SavedPlayerState? {
    if (json.isNullOrBlank()) return null
    return try {
        val root = JSONObject(json)
        val queue = decodeTracks(root.optJSONArray("queue"))
        if (queue.isEmpty()) return null
        val original = decodeTracks(root.optJSONArray("originalQueue")).ifEmpty { queue }
        SavedPlayerState(
            queue = queue,
            originalQueue = original,
            index = root.optInt("index", 0).coerceIn(0, queue.lastIndex),
            positionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L),
            repeatMode = RepeatMode.fromWire(root.optString("repeat")),
            shuffleEnabled = root.optBoolean("shuffle", false),
            kind = QueueKind.fromWire(root.optString("kind")),
            source = root.optString("source").takeIf { it.isNotBlank() && it != "null" }
        )
    } catch (e: Exception) {
        null
    }
}

/** Хранилище состояния плеера в SharedPreferences. */
class PlayerStateStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(state: SavedPlayerState) {
        runCatching { prefs.edit().putString(KEY_STATE, encodePlayerState(state)).apply() }
    }

    fun load(): SavedPlayerState? = decodePlayerState(prefs.getString(KEY_STATE, null))

    fun clear() {
        runCatching { prefs.edit().remove(KEY_STATE).apply() }
    }

    private companion object {
        const val PREFS_NAME = "player_state"
        const val KEY_STATE = "state"
    }
}

internal fun encodeTracks(tracks: List<Track>): JSONArray {
    val arr = JSONArray()
    tracks.forEach { track ->
        arr.put(
            JSONObject()
                .put("id", track.id)
                .put("title", track.title)
                .put("artist", track.artist)
                .put("durationMs", track.durationMs)
                .apply { track.coverUri?.let { put("coverUri", it) } }
        )
    }
    return arr
}

internal fun decodeTracks(arr: JSONArray?): List<Track> {
    if (arr == null) return emptyList()
    val result = mutableListOf<Track>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
        result += Track(
            id = id,
            title = o.optString("title"),
            artist = o.optString("artist"),
            durationMs = o.optLong("durationMs", 0L),
            coverUri = o.optString("coverUri").takeIf { it.isNotBlank() && it != "null" }
        )
    }
    return result
}
