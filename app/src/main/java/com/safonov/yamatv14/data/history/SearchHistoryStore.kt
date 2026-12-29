package com.safonov.yamatv14.data.history

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val SEARCH_HISTORY_LIMIT = 10
internal const val SEARCH_HISTORY_MIN_LENGTH = 2

internal fun normalizeSearchQuery(query: String): String = query.trim().replace('\n', ' ')

internal fun parseSearchHistory(raw: String?): List<String> =
    raw?.split('\n')
        ?.map(::normalizeSearchQuery)
        ?.filter { it.length >= SEARCH_HISTORY_MIN_LENGTH }
        ?.take(SEARCH_HISTORY_LIMIT)
        .orEmpty()

/** Новый запрос встаёт в начало истории; дубли без учёта регистра не копятся. */
internal fun appendSearchQuery(
    current: List<String>,
    query: String,
    limit: Int = SEARCH_HISTORY_LIMIT
): List<String> {
    val value = normalizeSearchQuery(query)
    if (value.length < SEARCH_HISTORY_MIN_LENGTH) return current
    return (listOf(value) + current.filterNot { it.equals(value, ignoreCase = true) }).take(limit)
}

/**
 * История поисковых запросов: локально, до 10, по аккаунту (P10-07 — у каждого аккаунта своя).
 * Старый общий ключ `queries` при первом обращении переносится в историю текущего аккаунта.
 */
class SearchHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var currentUid: Long = 0L
    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    /** Переключает историю на аккаунт [uid] (0 — без аккаунта, история пустая). */
    fun setAccount(uid: Long) {
        val id = uid.coerceAtLeast(0L)
        if (id == currentUid) return
        currentUid = id
        if (id <= 0L) {
            _history.value = emptyList()
            return
        }
        val key = keyFor(id)
        if (!prefs.contains(key)) {
            val legacy = prefs.getString(LEGACY_KEY, null)
            if (!legacy.isNullOrBlank()) {
                val migrated = parseSearchHistory(legacy)
                persist(id, migrated)
                prefs.edit().remove(LEGACY_KEY).apply()
                _history.value = migrated
                return
            }
        }
        _history.value = load(id)
    }

    fun add(query: String) {
        val uid = currentUid
        if (uid <= 0L) return
        val updated = appendSearchQuery(_history.value, query)
        if (updated == _history.value) return
        _history.value = updated
        persist(uid, updated)
    }

    fun remove(query: String) {
        val uid = currentUid
        if (uid <= 0L) return
        val updated = _history.value.filterNot { it.equals(query, ignoreCase = true) }
        if (updated == _history.value) return
        _history.value = updated
        persist(uid, updated)
    }

    fun clear() {
        val uid = currentUid
        _history.value = emptyList()
        if (uid > 0L) prefs.edit().remove(keyFor(uid)).apply()
    }

    private fun load(uid: Long): List<String> = parseSearchHistory(prefs.getString(keyFor(uid), null))

    private fun persist(uid: Long, list: List<String>) {
        prefs.edit().putString(keyFor(uid), list.joinToString("\n")).apply()
    }

    private fun keyFor(uid: Long): String = "$QUERIES_PREFIX$uid"

    private companion object {
        const val PREFS_NAME = "search_history"
        const val LEGACY_KEY = "queries"
        const val QUERIES_PREFIX = "queries_"
    }
}
