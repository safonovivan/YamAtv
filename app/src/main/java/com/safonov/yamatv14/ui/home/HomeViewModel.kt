package com.safonov.yamatv14.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.model.Album
import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.data.model.WaveTuning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val waveTuning: WaveTuning = WaveTuning(),
    val likedTracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val likedPlaylists: List<Playlist> = emptyList(),
    val newAlbums: List<Album> = emptyList(),
    val chartTracks: List<Track> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as YamAtvApp).container
    private val repository = container.repository

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _tuningError = MutableStateFlow<String?>(null)
    val tuningError: StateFlow<String?> = _tuningError.asStateFlow()

    private val _likeError = MutableStateFlow<String?>(null)
    val likeError: StateFlow<String?> = _likeError.asStateFlow()

    /** Одноразовое сообщение для тоста на экране (результат обновления «Мне нравится»). */
    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private var loadedUid: Long = 0L
    private val likesInFlight = mutableSetOf<String>()
    private var likeErrorJob: Job? = null
    private var likesRefreshJob: Job? = null
    private var tuningSaveInFlight = false

    fun load(uid: Long, force: Boolean = false) {
        if (uid <= 0) return
        if (!force && loadedUid == uid) return
        loadedUid = uid
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val tuningDeferred = async { runCatching { repository.waveInfo() } }
            val likesDeferred = async { runCatching { repository.likedTracks(uid) } }
            val playlistsDeferred = async { runCatching { repository.userPlaylists(uid) } }
            val likedPlaylistsDeferred = async { runCatching { repository.likedPlaylists(uid) } }
            val newReleasesDeferred = async { runCatching { repository.newReleaseAlbums() } }
            val chartDeferred = async { runCatching { repository.chart() } }
            val tuningResult = tuningDeferred.await()
            val likesResult = likesDeferred.await()
            val playlistsResult = playlistsDeferred.await()
            val likedPlaylistsResult = likedPlaylistsDeferred.await()
            val newReleasesResult = newReleasesDeferred.await()
            val chartResult = chartDeferred.await()
            val error = listOf(
                tuningResult, likesResult, playlistsResult, likedPlaylistsResult,
                newReleasesResult, chartResult
            ).firstNotNullOfOrNull { it.exceptionOrNull()?.message }
            _state.update { current ->
                current.copy(
                    waveTuning = tuningResult.getOrElse { current.waveTuning },
                    likedTracks = likesResult.getOrElse { current.likedTracks },
                    playlists = playlistsResult.getOrElse { current.playlists },
                    likedPlaylists = likedPlaylistsResult.getOrElse { current.likedPlaylists },
                    newAlbums = newReleasesResult.getOrElse { current.newAlbums },
                    chartTracks = chartResult.getOrElse { current.chartTracks },
                    loading = false,
                    error = error?.takeIf { it.isNotBlank() }
                )
            }
        }
    }

    /**
     * Принудительное обновление только списка «Мне нравится» (долгий OK на «Все» этой полосы).
     * Остальные блоки Главной не перезагружаются; при ошибке список остаётся прежним.
     */
    fun refreshLikes(uid: Long) {
        if (uid <= 0) return
        if (likesRefreshJob?.isActive == true) return
        likesRefreshJob = viewModelScope.launch {
            val result = try {
                Result.success(repository.likedTracks(uid))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            val outcome = likesRefreshResult(_state.value.likedTracks, result)
            _state.update { it.copy(likedTracks = outcome.tracks) }
            _toast.value = outcome.toast
        }
    }

    /** Забирает показанный тост, чтобы не показать его повторно. */
    fun consumeToast() {
        _toast.value = null
    }

    /**
     * Применение настроек Волны из диалога (P9-02): сохраняет выбранные параметры на сервере
     * и вызывает [onSuccess] только при успехе; при ошибке настройки не меняются.
     */
    fun applyTuning(tuning: WaveTuning, onSuccess: () -> Unit) {
        val previous = _state.value.waveTuning
        _tuningError.value = null
        if (previous == tuning) {
            onSuccess()
            return
        }
        if (tuningSaveInFlight) return
        tuningSaveInFlight = true
        viewModelScope.launch {
            try {
                repository.setWaveTuning(tuning)
                _state.update { it.copy(waveTuning = tuning) }
                tuningSaveInFlight = false
                onSuccess()
            } catch (e: CancellationException) {
                tuningSaveInFlight = false
                throw e
            } catch (e: Exception) {
                tuningSaveInFlight = false
                _tuningError.value = e.message?.takeIf { it.isNotBlank() }
                    ?: "Настройки Волны не сохранились"
            }
        }
    }

    fun clearTuningError() {
        _tuningError.value = null
    }

    /** Оптимистичный лайк/анлайк текущего трека с откатом при ошибке. */
    fun toggleLike(uid: Long, track: Track) {
        if (uid <= 0) return
        if (!likesInFlight.add(track.id)) return
        val previous = _state.value.likedTracks
        val wasLiked = previous.any { it.id == track.id }
        likeErrorJob?.cancel()
        _likeError.value = null
        _state.update { current ->
            val updated = if (wasLiked) {
                current.likedTracks.filterNot { it.id == track.id }
            } else {
                listOf(track) + current.likedTracks.filterNot { it.id == track.id }
            }
            current.copy(likedTracks = updated)
        }
        viewModelScope.launch {
            val result = runCatching { repository.setTrackLiked(uid, track.id, !wasLiked) }
            likesInFlight.remove(track.id)
            if (result.isFailure) {
                _state.update { current ->
                    val list = current.likedTracks.filterNot { it.id == track.id }.toMutableList()
                    if (wasLiked) {
                        val index = previous.indexOfFirst { it.id == track.id }
                        val restored = previous.getOrNull(index) ?: track
                        list.add(index.coerceIn(0, list.size), restored)
                    }
                    current.copy(likedTracks = list)
                }
                _likeError.value = if (wasLiked) "Не удалось убрать лайк" else "Не удалось поставить лайк"
                likeErrorJob = viewModelScope.launch {
                    delay(3000)
                    _likeError.value = null
                }
            }
        }
    }
}

internal const val LIKES_REFRESH_OK = "Список «Мне нравится» обновлён"
internal const val LIKES_REFRESH_FAILED = "Не удалось обновить «Мне нравится»"

internal data class LikesRefreshOutcome(val tracks: List<Track>, val toast: String)

/** Результат обновления «Мне нравится»: при успехе — новый список, при ошибке — прежний и текст тоста. */
internal fun likesRefreshResult(
    current: List<Track>,
    result: Result<List<Track>>
): LikesRefreshOutcome = result.fold(
    onSuccess = { LikesRefreshOutcome(it, LIKES_REFRESH_OK) },
    onFailure = { error ->
        val reason = error.message?.takeIf { it.isNotBlank() }
        LikesRefreshOutcome(
            tracks = current,
            toast = if (reason != null) "$LIKES_REFRESH_FAILED: $reason" else LIKES_REFRESH_FAILED
        )
    }
)
