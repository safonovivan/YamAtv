package com.safonov.yamatv14.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.safonov.yamatv14.data.history.PlayHistoryStore
import com.safonov.yamatv14.data.history.clampHistoryLimit

/**
 * Настройка «Лимит истории» (50–100, шаг 10). Хранится в SharedPreferences `ui_prefs`;
 * по умолчанию 100. Сами записи истории хранятся в [PlayHistoryStore].
 */
class HistoryLimitStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _limit = MutableStateFlow(readLimit())
    val limit: StateFlow<Int> = _limit.asStateFlow()

    fun setLimit(value: Int) {
        val clamped = clampHistoryLimit(value)
        if (clamped == _limit.value) return
        prefs.edit().putInt(KEY_LIMIT, clamped).apply()
        _limit.value = clamped
    }

    private fun readLimit(): Int = clampHistoryLimit(prefs.getInt(KEY_LIMIT, DEFAULT_LIMIT))

    companion object {
        const val MIN_LIMIT = PlayHistoryStore.MIN_LIMIT
        const val MAX_LIMIT = PlayHistoryStore.MAX_LIMIT
        const val DEFAULT_LIMIT = PlayHistoryStore.DEFAULT_LIMIT
        const val PREFS_NAME = "ui_prefs"
        private const val KEY_LIMIT = "history_limit"
    }
}
