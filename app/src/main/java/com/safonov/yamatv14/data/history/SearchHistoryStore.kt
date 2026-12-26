package com.safonov.yamatv14.data.history

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** История поисковых запросов: локально, до 10, дубли без учёта регистра не копятся. */
class SearchHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _history = MutableStateFlow(load())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    fun add(query: String) {
        val value = normalize(query)
        if (value.length < MIN_LENGTH) return
        val updated = (listOf(value) + _history.value.filterNot { it.equals(value, ignoreCase = true) })
            .take(LIMIT)
        _history.value = updated
        persist(updated)
    }

    fun remove(query: String) {
        val updated = _history.value.filterNot { it.equals(query, ignoreCase = true) }
        _history.value = updated
        persist(updated)
    }

    fun clear() {
        _history.value = emptyList()
        prefs.edit().remove(KEY).apply()
    }

    private fun load(): List<String> =
        prefs.getString(KEY, null)
            ?.split('\n')
            ?.map(::normalize)
            ?.filter { it.length >= MIN_LENGTH }
            ?.take(LIMIT)
            .orEmpty()

    private fun persist(list: List<String>) {
        prefs.edit().putString(KEY, list.joinToString("\n")).apply()
    }

    private fun normalize(query: String): String = query.trim().replace('\n', ' ')

    private companion object {
        const val PREFS_NAME = "search_history"
        const val KEY = "queries"
        const val LIMIT = 10
        const val MIN_LENGTH = 2
    }
}
