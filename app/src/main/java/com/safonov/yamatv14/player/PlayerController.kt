package com.safonov.yamatv14.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.data.settings.AudioQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Управление плеером: подключение к [PlaybackService] через MediaController, очередь,
 * повтор, перемешивание и сохранение/восстановление состояния между запусками.
 */
class PlayerController(
    context: Context,
    private val random: Random = Random.Default,
    private val onTrackPlayed: ((Track) -> Unit)? = null,
    private val qualityProvider: () -> AudioQuality = { AudioQuality.AUTO }
) {
    private val appContext = context.applicationContext
    private val stateStore = PlayerStateStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var restored = false
    private var pendingAction: (() -> Unit)? = null

    private var queue: List<Track> = emptyList()
    private var originalQueue: List<Track> = emptyList()
    private var kind: QueueKind = QueueKind.OTHER
    private var source: String? = null
    private var shuffleEnabled = false
    private var repeatMode = RepeatMode.OFF
    private var currentIndex = 0
    private var consecutiveErrors = 0
    private var lastPlayedTrackId: String? = null
    private var errorMessage: String? = null
    private var errorClearJob: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            reportPlayedTrack()
            publish()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) consecutiveErrors = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlayerError(error)
        }
    }

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { mediaController ->
                controller = mediaController
                mediaController.addListener(listener)
                if (!restored) {
                    restored = true
                    restoreSavedState(mediaController)
                }
                startProgress()
                val action = pendingAction
                pendingAction = null
                action?.invoke()
                publish()
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    /**
     * Запуск новой очереди с выбранного трека; повтор и перемешивание сбрасываются.
     * [queueSource] — подпись источника для строки статуса («Моя волна», «Плейлист «…»»).
     */
    fun play(tracks: List<Track>, startIndex: Int, queueKind: QueueKind, queueSource: String? = null) {
        if (tracks.isEmpty()) return
        val index = startIndex.coerceIn(tracks.indices)
        val apply = {
            val mediaController = controller
            if (mediaController != null) {
                queue = tracks
                originalQueue = tracks
                kind = queueKind
                source = queueSource
                shuffleEnabled = false
                repeatMode = RepeatMode.OFF
                currentIndex = index
                lastPlayedTrackId = null
                clearErrorState()
                mediaController.setMediaItems(tracks.map(::toMediaItem), index, 0L)
                mediaController.setRepeatMode(Player.REPEAT_MODE_OFF)
                mediaController.prepare()
                mediaController.play()
                reportPlayedTrack()
                publish()
                saveState()
            }
        }
        if (controller != null) {
            apply()
        } else {
            pendingAction = apply
            connect()
        }
    }

    /** Догрузка треков в конец текущей очереди (Волна), только новые по id. */
    fun appendTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val mediaController = controller ?: return
        val known = queue.mapTo(mutableSetOf()) { it.id }
        val fresh = tracks.filter { known.add(it.id) }
        if (fresh.isEmpty()) return
        mediaController.addMediaItems(fresh.map(::toMediaItem))
        queue = queue + fresh
        originalQueue = if (shuffleEnabled) originalQueue + fresh else queue
        publish()
        saveState()
    }

    /**
     * Замена очереди Волны после применения новых настроек (P9-02): текущий трек
     * продолжает играть с той же позиции, следующие треки — свежая порция Волны.
     */
    fun replaceWaveQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val mediaController = controller ?: return
        if (kind != QueueKind.WAVE) return
        val currentTrack = queue.getOrNull(currentIndex)
        val newQueue = refreshedWaveQueue(currentTrack, tracks)
        if (newQueue.isEmpty()) return
        val position = mediaController.currentPosition.coerceAtLeast(0L)
        val wasPlaying = mediaController.playWhenReady
        queue = newQueue
        originalQueue = newQueue
        currentIndex = 0
        clearErrorState()
        mediaController.setMediaItems(newQueue.map(::toMediaItem), 0, position)
        mediaController.prepare()
        mediaController.playWhenReady = wasPlaying
        reportPlayedTrack()
        publish()
        saveState()
    }

    fun togglePlayPause() {
        val mediaController = controller ?: return
        if (mediaController.isPlaying) {
            mediaController.pause()
            saveState()
        } else {
            clearErrorState()
            if (mediaController.playbackState == Player.STATE_IDLE) mediaController.prepare()
            mediaController.play()
            saveState()
        }
        publish()
    }

    fun next() {
        val mediaController = controller ?: return
        val count = mediaController.mediaItemCount
        if (count == 0) return
        val current = mediaController.currentMediaItemIndex.coerceAtLeast(0)
        val target = when {
            current + 1 < count -> current + 1
            repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE -> 0
            else -> return
        }
        clearErrorState()
        mediaController.seekTo(target, 0L)
        mediaController.play()
        publish()
        saveState()
    }

    fun previous() {
        val mediaController = controller ?: return
        val count = mediaController.mediaItemCount
        if (count == 0) return
        val current = mediaController.currentMediaItemIndex.coerceAtLeast(0)
        val target = when {
            current > 0 -> current - 1
            repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE -> count - 1
            else -> return
        }
        clearErrorState()
        mediaController.seekTo(target, 0L)
        mediaController.play()
        publish()
        saveState()
    }

    /** Переход к треку очереди по индексу (экран плеера): с начала и с воспроизведением. */
    fun selectQueueItem(index: Int) {
        val mediaController = controller ?: return
        val count = mediaController.mediaItemCount
        if (index !in 0 until count) return
        clearErrorState()
        mediaController.seekTo(index, 0L)
        mediaController.play()
        publish()
        saveState()
    }

    /** Переключает режим повтора: выкл -> вся очередь -> один трек (likes/альбомы/плейлисты/история). */
    fun cycleRepeat() {
        if (!kind.supportsRepeatShuffle) return
        val mediaController = controller ?: return
        repeatMode = repeatMode.next()
        mediaController.setRepeatMode(repeatMode.toExoRepeatMode())
        publish()
        saveState()
    }

    /**
     * Перемешивание (likes/альбомы/плейлисты/история): вкл — текущий трек остаётся первым, остальные
     * случайно; выкл — исходный порядок очереди, текущий трек не меняется.
     */
    fun toggleShuffle() {
        if (!kind.supportsRepeatShuffle) return
        val mediaController = controller ?: return
        val currentTrack = queue.getOrNull(currentIndex) ?: return
        val position = mediaController.currentPosition.coerceAtLeast(0L)
        val wasPlaying = mediaController.playWhenReady
        val newQueue: List<Track>
        val newIndex: Int
        if (!shuffleEnabled) {
            newQueue = shuffledAroundCurrent(
                currentTrack,
                originalQueue.filterNot { it.id == currentTrack.id },
                random
            )
            newIndex = 0
        } else {
            newQueue = originalQueue
            newIndex = originalQueue.indexOfFirst { it.id == currentTrack.id }.takeIf { it >= 0 } ?: 0
        }
        shuffleEnabled = !shuffleEnabled
        queue = newQueue
        currentIndex = newIndex
        clearErrorState()
        mediaController.setMediaItems(newQueue.map(::toMediaItem), newIndex, position)
        mediaController.setRepeatMode(repeatMode.toExoRepeatMode())
        mediaController.prepare()
        mediaController.playWhenReady = wasPlaying
        publish()
        saveState()
    }

    /** Остановить воспроизведение и очистить сохранённое состояние (выход из аккаунта). */
    fun stopAndClear() {
        pendingAction = null
        clearErrorState()
        val mediaController = controller
        mediaController?.stop()
        mediaController?.clearMediaItems()
        queue = emptyList()
        originalQueue = emptyList()
        kind = QueueKind.OTHER
        source = null
        shuffleEnabled = false
        repeatMode = RepeatMode.OFF
        currentIndex = 0
        lastPlayedTrackId = null
        stateStore.clear()
        publish()
    }

    fun saveState() {
        if (queue.isEmpty()) return
        val mediaController = controller
        val position = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val mcIndex = mediaController?.currentMediaItemIndex ?: -1
        val index = if (mcIndex in queue.indices) mcIndex else currentIndex.coerceIn(0, queue.lastIndex)
        stateStore.save(
            SavedPlayerState(
                queue = queue,
                originalQueue = originalQueue.ifEmpty { queue },
                index = index,
                positionMs = position,
                repeatMode = repeatMode,
                shuffleEnabled = shuffleEnabled,
                kind = kind,
                source = source
            )
        )
    }

    private fun restoreSavedState(mediaController: MediaController) {
        if (mediaController.mediaItemCount > 0) return
        val saved = stateStore.load() ?: return
        if (saved.queue.isEmpty()) return
        queue = saved.queue
        originalQueue = saved.originalQueue.ifEmpty { saved.queue }
        kind = saved.kind
        source = saved.source
        shuffleEnabled = saved.shuffleEnabled
        repeatMode = saved.repeatMode
        currentIndex = saved.index.coerceIn(0, queue.lastIndex)
        mediaController.setMediaItems(
            queue.map(::toMediaItem),
            currentIndex,
            saved.positionMs.coerceAtLeast(0L)
        )
        mediaController.setRepeatMode(repeatMode.toExoRepeatMode())
        mediaController.prepare()
        mediaController.playWhenReady = false
        publish()
    }

    private fun startProgress() {
        progressJob?.cancel()
        progressJob = scope.launch {
            var ticks = 0
            while (isActive) {
                publish()
                val mediaController = controller
                if (mediaController != null && mediaController.isPlaying) {
                    ticks += 1
                    if (ticks >= 4) {
                        ticks = 0
                        saveState()
                    }
                } else {
                    ticks = 0
                }
                delay(500)
            }
        }
    }

    private fun handlePlayerError(error: PlaybackException) {
        val mediaController = controller ?: return
        val reason = describePlaybackError(error.errorCode, error)
        val mcIndex = mediaController.currentMediaItemIndex
        val index = if (mcIndex in queue.indices) {
            mcIndex
        } else {
            currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        }
        val track = queue.getOrNull(index)
        consecutiveErrors += 1
        val limitReached = isErrorLimitReached(consecutiveErrors)
        val nextIndex = if (limitReached) null else nextIndexAfterError(index, queue.size, repeatMode)
        if (limitReached || nextIndex == null) {
            errorClearJob?.cancel()
            errorMessage = playbackStoppedMessage(reason, afterSeries = limitReached)
            mediaController.pause()
            publish()
            return
        }
        if (!mediaController.playWhenReady) {
            // Воспроизведение не запущено пользователем (пауза, восстановление после
            // перезапуска): не начинаем следующий трек сами, только объясняем ошибку.
            errorClearJob?.cancel()
            errorMessage = unavailableReasonMessage(track?.title, reason)
            publish()
            return
        }
        showTransientError(unavailableTrackMessage(track?.title))
        mediaController.seekTo(nextIndex, 0L)
        mediaController.prepare()
        mediaController.play()
        publish()
    }

    private fun showTransientError(message: String) {
        errorClearJob?.cancel()
        errorMessage = message
        errorClearJob = scope.launch {
            delay(SKIP_MESSAGE_VISIBLE_MS)
            if (errorMessage == message) {
                errorMessage = null
                publish()
            }
        }
    }

    /** Сообщает о треке, который начал играть (P10-01 — локальная история воспроизведения). */
    private fun reportPlayedTrack() {
        val mediaController = controller ?: return
        if (!mediaController.isPlaying) return
        val index = mediaController.currentMediaItemIndex
        val track = queue.getOrNull(index) ?: return
        if (track.id == lastPlayedTrackId) return
        lastPlayedTrackId = track.id
        onTrackPlayed?.invoke(track)
    }

    private fun clearErrorState() {
        errorClearJob?.cancel()
        errorClearJob = null
        errorMessage = null
        consecutiveErrors = 0
    }

    private fun publish() {
        val mediaController = controller
        if (mediaController == null) {
            _state.value = PlayerState(connected = false)
            return
        }
        val mcIndex = mediaController.currentMediaItemIndex
        val index = if (mcIndex in queue.indices) {
            mcIndex
        } else {
            currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        }
        currentIndex = index
        val duration = mediaController.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: queue.getOrNull(index)?.durationMs
            ?: 0L
        _state.value = PlayerState(
            connected = true,
            currentTrack = queue.getOrNull(index),
            queue = queue,
            currentIndex = index,
            isPlaying = mediaController.isPlaying,
            isBuffering = mediaController.playbackState == Player.STATE_BUFFERING,
            positionMs = mediaController.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            repeatMode = repeatMode,
            shuffleEnabled = shuffleEnabled,
            kind = kind,
            error = errorMessage,
            source = source ?: defaultQueueSource(kind)
        )
    }

    private fun toMediaItem(track: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(trackUri(track.id, qualityProvider().wire))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .apply { track.coverUri?.let { setArtworkUri(it.toUri()) } }
                    .build()
            )
            .build()
}

/**
 * Очередь Волны после применения новых настроек: текущий трек остаётся первым,
 * далее — свежая порция без дублей и без повтора текущего трека.
 */
internal fun refreshedWaveQueue(current: Track?, fresh: List<Track>): List<Track> {
    val result = ArrayList<Track>(fresh.size + 1)
    if (current != null) result.add(current)
    val known = result.mapTo(mutableSetOf()) { it.id }
    fresh.forEach { track -> if (known.add(track.id)) result.add(track) }
    return result
}

private fun RepeatMode.toExoRepeatMode(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
}
