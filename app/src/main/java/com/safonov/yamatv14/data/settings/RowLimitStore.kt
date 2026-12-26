package com.safonov.yamatv14.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Настройка «Количество объектов в полосе» (10–20, включая карточку «Все»).
 * Хранится в SharedPreferences `ui_prefs`; по умолчанию 16 (15 карточек + «Все» — как было).
 */
class RowLimitStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _limit = MutableStateFlow(readLimit())
    val limit: StateFlow<Int> = _limit.asStateFlow()

    fun setLimit(value: Int) {
        val clamped = clampRowLimit(value)
        if (clamped == _limit.value) return
        prefs.edit().putInt(KEY_LIMIT, clamped).apply()
        _limit.value = clamped
    }

    private fun readLimit(): Int = clampRowLimit(prefs.getInt(KEY_LIMIT, DEFAULT_LIMIT))

    companion object {
        const val MIN_LIMIT = 10
        const val MAX_LIMIT = 20
        const val DEFAULT_LIMIT = 16
        const val PREFS_NAME = "ui_prefs"
        private const val KEY_LIMIT = "home_row_limit"
    }
}

/** Значение в допустимом диапазоне 10–20. */
internal fun clampRowLimit(value: Int): Int =
    value.coerceIn(RowLimitStore.MIN_LIMIT, RowLimitStore.MAX_LIMIT)

/** Сколько карточек-элементов показать в полосе: лимит включает карточку «Все». */
internal fun rowItemsShown(limit: Int, hasSeeAll: Boolean): Int =
    (clampRowLimit(limit) - if (hasSeeAll) 1 else 0).coerceAtLeast(0)

/** Следующее значение по кругу (OK на карточке настройки): 10 → 11 → … → 20 → 10. */
internal fun nextRowLimit(current: Int): Int {
    val clamped = clampRowLimit(current)
    return if (clamped >= RowLimitStore.MAX_LIMIT) RowLimitStore.MIN_LIMIT else clamped + 1
}
