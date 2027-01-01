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
 * Тексты песен (P14-01, «караоке»): загрузка синхронного LRC только по кнопке «Текст»,
 * кэш в памяти на сеанс, отмена запроса при смене трека/закрытии. Экран «Текст» открывается
 * только если в LRC есть строки с таймкодами: обычный текст без времени не показываем,
 * нет текста/ошибка — плеер как раньше (ответы заказчика 2027-01-01).
 */
class LyricsController(
    private val scope: CoroutineScope,
    private val fetchLyricsText: suspend (Track) -> String?
) {
    data class UiState(
        val visible: Boolean = false,
        val trackId: String? = null,
        val lines: List<LyricLine> = emptyList(),
        val loading: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Кэш на сеанс: id трека -> строки LRC (пустой список — синхронного текста нет). */
    private val cache = mutableMapOf<String, List<LyricLine>>()
    private var job: Job? = null
    private var currentTrackId: String? = null

    /** Нажатие «Текст» для текущего трека: открыть экран, если синхронный текст есть/загрузится. */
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
     * Смена текущего трека: незавершённый запрос отменяется; если экран «Текст» открыт —
     * загружается текст нового трека (нет синхронного текста — экран закрывается).
     */
    fun onTrackChanged(track: Track?) {
        val newId = track?.id
        if (newId == currentTrackId) return
        currentTrackId = newId
        if (!_state.value.visible) {
            job?.cancel()
            job = null
            return
        }
        if (track == null) {
            close()
            return
        }
        val cached = cache[track.id]
        if (cached != null) {
            openIfHasLines(track.id, cached)
            return
        }
        _state.value = UiState(visible = true, trackId = track.id, lines = emptyList(), loading = true)
        load(track, openWhenReady = true)
    }

    /** Закрывает экран «Текст» и отменяет незавершённую загрузку. */
    fun close() {
        job?.cancel()
        job = null
        _state.value = UiState()
    }

    private fun load(track: Track, openWhenReady: Boolean) {
        job?.cancel()
        val trackId = track.id
        val wasVisible = _state.value.visible
        _state.value = UiState(
            visible = wasVisible,
            trackId = trackId,
            lines = if (wasVisible) emptyList() else _state.value.lines,
            loading = true
        )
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
                if (wasVisible) {
                    _state.value = UiState()
                } else {
                    _state.value = UiState()
                }
            }
        }
    }

    private fun openIfHasLines(trackId: String, lines: List<LyricLine>) {
        if (trackId != currentTrackId) return
        _state.value = if (lines.isEmpty()) {
            UiState()
        } else {
            UiState(visible = true, trackId = trackId, lines = lines, loading = false)
        }
    }
}
