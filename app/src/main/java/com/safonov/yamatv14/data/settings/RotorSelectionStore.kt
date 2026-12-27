package com.safonov.yamatv14.data.settings

import android.content.Context
import com.safonov.yamatv14.data.rotor.RotorTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Выбранная тема ротора (P10-06): закреплённый чип остаётся в списке до следующего
 * ручного изменения. [classicSelected] — последним выбрали «Классику волны».
 * Хранится в `ui_prefs`.
 */
data class RotorSelection(
    val pinned: RotorTheme? = null,
    val classicSelected: Boolean = true
) {
    /** Тема, которую нужно запускать с Главной в режиме ротора (null — классика). */
    val activeRotorTheme: RotorTheme?
        get() = if (!classicSelected) pinned else null
}

class RotorSelectionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _selection = MutableStateFlow(read())
    val selection: StateFlow<RotorSelection> = _selection.asStateFlow()

    fun selectTheme(theme: RotorTheme) {
        val next = RotorSelection(pinned = theme, classicSelected = false)
        persist(next)
        _selection.value = next
    }

    fun selectClassic() {
        val current = _selection.value
        val next = current.copy(classicSelected = true)
        if (next == current) return
        persist(next)
        _selection.value = next
    }

    private fun persist(value: RotorSelection) {
        prefs.edit()
            .putString(KEY_TITLE, value.pinned?.title)
            .putString(KEY_SEEDS, value.pinned?.seeds)
            .putBoolean(KEY_CLASSIC, value.classicSelected)
            .apply()
    }

    private fun read(): RotorSelection {
        val title = prefs.getString(KEY_TITLE, null)?.takeIf { it.isNotBlank() }
        val seeds = prefs.getString(KEY_SEEDS, null)?.takeIf { it.isNotBlank() }
        val pinned = if (title != null && seeds != null) RotorTheme(title, seeds) else null
        return RotorSelection(
            pinned = pinned,
            classicSelected = prefs.getBoolean(KEY_CLASSIC, true)
        )
    }

    companion object {
        const val PREFS_NAME = "ui_prefs"
        private const val KEY_TITLE = "rotor_pinned_title"
        private const val KEY_SEEDS = "rotor_pinned_seeds"
        private const val KEY_CLASSIC = "rotor_classic_selected"
    }
}
