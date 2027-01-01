package com.safonov.yamatv14.player

import com.safonov.yamatv14.data.lyrics.LyricLine
import com.safonov.yamatv14.data.lyrics.parseLrc
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Тексты песен (P14-01 → P14-02, «караоке»): синхронный LRC, кэш в памяти на сеанс, отмена
 * запроса при смене трека/закрытии. Экран «Текст» открывается только если в LRC есть строки
 * с таймкодами: обычный текст без времени не показываем, нет текста/ошибка — плеер как раньше.
 *
 * Кнопка «Текст» фиксируемая на сеанс работы программы ([UiState.pinned], между запусками не
 * сохраняется): тап в плеере — закрепить (экран открывается сразу, если у текущего трека есть
 * синхронный текст) или снять фиксацию. Пока фиксация включена, при появлении трека с
 * синхронным текстом экран открывается сам; трек без текста — экран не открываем/закрываем.
 * Back ([close]) прячет экран, фиксация остаётся.
 */
class LyricsController(
    private val scope: CoroutineScope,
    private val fetchLyricsText: suspend (Track) -> String?
) {
    data class UiState(
        val visible: Boolean = false,
        val trackId: String? = null,
        val lines: List<LyricLine> = emptyList(),
        val loading: Boolean = false,
        /** Фиксация кнопки «Текст» на сеанс работы программы. */
        val pinned: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Кэш на сеанс: id трека -> строки LRC (пустой список — синхронного текста нет). */
    private val cache = mutableMapOf<String, List<LyricLine>>()
    private var job: Job? = null
    private var currentTrackId: String? = null

    /**
     * Нажатие кнопки «Текст» в плеере: закрепить на сеанс (и открыть экран, если у трека есть
     * синхронный текст) или снять фиксацию. На экране караоке кнопок плеера нет, поэтому
     * снять фиксацию можно только там же — повторным тапом по «Текст» в плеере.
     */
    fun togglePin(track: Track?) {
        val state = _state.value
        if (state.pinned) {
            if (!state.visible) {
                job?.cancel()
                job = null
            }
            _state.value = state.copy(
                pinned = false,
                loading = if (state.visible) state.loading else false
            )
            return
        }
        _state.value = state.copy(pinned = true)
        if (track != null) requestFor(track)
    }

    /** «Текст» для текущего трека: открыть экран, если синхронный текст есть или загрузится. */
    fun requestFor(track: Track) {
        currentTrackId = track.id
        val cached = cache[track.id]
        if (cached != null) {
            openIfHasLines(track.id, cached)
            return
        }
        if (job?.isActive == true && _state.value.trackId == track.id) return
        load(track, openWhenReady = true)
    }

    /**
     * Смена текущего трека (и открытие плеера): незавершённый запрос отменяется.
     * Если экран «Текст» открыт или кнопка «Текст» зафиксирована — грузится текст нового трека;
     * при наличии синхронного текста экран открывается, иначе закрывается.
     */
    fun onTrackChanged(track: Track?) {
        val state = _state.value
        if (track == null) {
            currentTrackId = null
            job?.cancel()
            job = null
            if (state.visible || state.loading || state.trackId != null) {
                _state.value = state.copy(
                    visible = false,
                    trackId = null,
                    lines = emptyList(),
                    loading = false
                )
            }
            return
        }
        val newId = track.id
        if (newId == currentTrackId) {
            // Тот же трек (например, плеер открыт заново): для зафиксированной кнопки экран
            // открывается сам, если синхронный текст уже есть в кэше.
            if (state.pinned && !state.visible && !state.loading) {
                cache[newId]?.let { openIfHasLines(newId, it) }
            }
            return
        }
        currentTrackId = newId
        if (!state.visible && !state.pinned) {
            job?.cancel()
            job = null
            _state.value = state.copy(loading = false, trackId = newId)
            return
        }
        val cached = cache[newId]
        if (cached != null) {
            openIfHasLines(newId, cached)
            return
        }
        // Открытый экран остаётся (покажет загрузку); скрытый — молча ждёт текст и откроется сам.
        _state.value = state.copy(
            visible = state.visible,
            trackId = newId,
            lines = emptyList(),
            loading = true
        )
        load(track, openWhenReady = true)
    }

    /** Закрывает экран «Текст» (Back) и отменяет незавершённую загрузку; фиксация остаётся. */
    fun close() {
        job?.cancel()
        job = null
        _state.value = _state.value.copy(visible = false, lines = emptyList(), loading = false)
    }

    /**
     * P14-03: вернуть экран караоке для текущего трека (вниз из очереди плеера). Если у
     * текущего трека уже есть синхронный текст в кэше сеанса — экран открывается сразу,
     * фиксация сохраняется; иначе false (экран остаётся закрытым).
     */
    fun reopenCurrent(): Boolean {
        if (_state.value.visible) return true
        val trackId = currentTrackId ?: return false
        val lines = cache[trackId] ?: return false
        if (lines.isEmpty()) return false
        _state.value = _state.value.copy(
            visible = true,
            trackId = trackId,
            lines = lines,
            loading = false
        )
        return true
    }

    private fun load(track: Track, openWhenReady: Boolean) {
        job?.cancel()
        val trackId = track.id
        _state.value = _state.value.copy(trackId = trackId, loading = true)
        job = scope.launch {
            val result = runCatching {
                val raw = fetchLyricsText(track) ?: return@runCatching emptyList<LyricLine>()
                parseLrc(raw)
            }
            if (trackId != currentTrackId) return@launch
            if (result.isSuccess) {
                val lines = result.getOrDefault(emptyList())
                cache[trackId] = lines
                if (openWhenReady) openIfHasLines(trackId, lines)
            } else {
                // Ошибка сети/сервера — молча: экран не открываем (или закрываем), плеер как раньше.
                _state.value = _state.value.copy(
                    visible = false,
                    lines = emptyList(),
                    loading = false
                )
            }
        }
    }

    private fun openIfHasLines(trackId: String, lines: List<LyricLine>) {
        if (trackId != currentTrackId) return
        _state.value = _state.value.copy(
            visible = lines.isNotEmpty(),
            trackId = trackId,
            lines = lines,
            loading = false
        )
    }
}
