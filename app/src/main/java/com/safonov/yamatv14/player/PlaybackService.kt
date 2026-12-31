package com.safonov.yamatv14.player

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionResult
import com.safonov.yamatv14.AppContainer
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.settings.AudioQuality
import com.safonov.yamatv14.data.settings.CacheLimitStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * Фоновый плеер (Media3): MediaSessionService + ExoPlayer. Ссылка на поток получается
 * лениво через [com.safonov.yamatv14.data.stream.StreamResolver] по id трека из URI
 * `yamatv://track/{id}`; прочитанные данные пишутся в аудио-кэш [SimpleCache]
 * (≤ выбранного объёма 0,5–2 ГБ, [CacheLimitStore], LRU) и повторно берутся из него. Пока трек играет,
 * следующий трек очереди предзагружается в кэш целиком; при паузе, остановке или
 * смене трека предзагрузка отменяется.
 *
 * Медиа-кнопки (пульт, гарнитура, Bluetooth, уведомление-плеер) обрабатываются через
 * [MediaSession.Callback]: Next/Prev идут через [PlayerController], чтобы Next в Волне
 * отправлял feedback `skip` и подгружал следующую порцию, а повтор/перемешивание работали
 * так же, как кнопки в приложении. Play/Pause/Stop передаются стандартному обработчику
 * Media3 (ExoPlayer), аудиофокус и becoming-noisy — настройками ExoPlayer.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var cache: SimpleCache? = null
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null
    private var databaseProvider: StandaloneDatabaseProvider? = null
    private var lastCacheLimitMb: Int = CacheLimitStore.DEFAULT_LIMIT_MB
    private var lastAudioQuality: AudioQuality = AudioQuality.AUTO
    private var cacheLimitJob: Job? = null
    private var qualityJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prefetchJob: Job? = null
    private var prefetchTrackId: String? = null
    @Volatile
    private var prefetchDataSource: DataSource? = null

    private val appContainer: AppContainer
        get() = (application as YamAtvApp).container

    override fun onCreate() {
        super.onCreate()
        val container = appContainer

        lastCacheLimitMb = container.cacheLimit.limitMb.value
        lastAudioQuality = container.audioQuality.quality.value
        // Эквалайзер (P15-01): контроллер применяет настройки к процессору в тракте ExoPlayer.
        runCatching { container.equalizer }
        cache = createCache(lastCacheLimitMb)
        val player = createPlayer(cache)

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(MediaSessionCallback())
            .build()

        // P9-04 (вариант B): смена объёма кэша применяется сразу — пересоздаём SimpleCache
        // и ExoPlayer под той же MediaSession, сохраняя очередь, позицию и повтор.
        cacheLimitJob = serviceScope.launch {
            container.cacheLimit.limitMb.collect { limitMb ->
                if (limitMb != lastCacheLimitMb) {
                    lastCacheLimitMb = limitMb
                    recreatePlayerForCacheLimit()
                }
            }
        }

        // P10-02: смена качества применяется сразу — Uri треков (и ключ кэша) получают
        // новое качество, StreamResolver выбирает поток по нему; кэш остаётся общим,
        // поэтому варианты разного качества не подменяют друг друга.
        qualityJob = serviceScope.launch {
            container.audioQuality.quality.collect { quality ->
                if (quality != lastAudioQuality) {
                    lastAudioQuality = quality
                    recreatePlayerForQuality()
                }
            }
        }
    }

    private fun createCache(limitMb: Int): SimpleCache? {
        val provider = StandaloneDatabaseProvider(this)
        databaseProvider = provider
        return runCatching {
            SimpleCache(
                AudioCache.directory(this),
                LeastRecentlyUsedCacheEvictor(AudioCache.limitBytes(limitMb)),
                provider
            )
        }.getOrNull()
    }

    private fun releaseCache() {
        runCatching { cache?.release() }
        cache = null
        cacheDataSourceFactory = null
        runCatching { databaseProvider?.close() }
        databaseProvider = null
    }

    private fun createPlayer(audioCache: SimpleCache?): ExoPlayer {
        val container = appContainer
        val upstream = OkHttpDataSource.Factory(OkHttpClient())
        val resolving = ResolvingDataSource.Factory(upstream) { dataSpec ->
            val trackId = dataSpec.uri.lastPathSegment
                ?: throw IOException("Некорректный адрес трека")
            val qualityWire = dataSpec.uri.getQueryParameter("q")
                ?.takeIf { it.isNotBlank() } ?: AudioQuality.AUTO.wire
            // Качество в URI: резолвер и кэш обязаны знать, какой вариант запрошен.
            val url = container.streamResolver.resolveBlocking(trackId, AudioQuality.fromWire(qualityWire))
            dataSpec.buildUpon()
                .setUri(url)
                .setKey("yamatv-track-$trackId-q-$qualityWire")
                .build()
        }
        val cacheFactory = audioCache?.let { audioCache ->
            CacheDataSource.Factory()
                .setCache(audioCache)
                .setUpstreamDataSourceFactory(resolving)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }
        cacheDataSourceFactory = cacheFactory
        val playbackDataSource: DataSource.Factory = cacheFactory ?: resolving

        // P15-01: свой эквалайзер в аудиотракте ExoPlayer вместо системного аудиоэффекта.
        val player = ExoPlayer.Builder(this, EqualizerRenderersFactory(this, container.equalizerProcessor))
            .setMediaSourceFactory(DefaultMediaSourceFactory(playbackDataSource))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                updatePrefetch(player)
            }
        })
        return player
    }

    private fun recreatePlayerForCacheLimit() {
        val session = mediaSession ?: return
        val oldPlayer = session.player
        val items = ArrayList<MediaItem>(oldPlayer.mediaItemCount)
        for (index in 0 until oldPlayer.mediaItemCount) {
            items.add(oldPlayer.getMediaItemAt(index))
        }
        val index = oldPlayer.currentMediaItemIndex.coerceAtLeast(0)
        val position = oldPlayer.currentPosition.coerceAtLeast(0L)
        val playWhenReady = oldPlayer.playWhenReady
        val repeatMode = oldPlayer.repeatMode

        cancelPrefetch()
        // Старый SimpleCache держит блокировку каталога до release(), поэтому сначала
        // освобождаем старый плеер и кэш, затем создаём новые.
        runCatching { oldPlayer.release() }
        releaseCache()
        val newCache = createCache(lastCacheLimitMb)
        cache = newCache
        val newPlayer = createPlayer(newCache)
        if (items.isNotEmpty()) {
            newPlayer.setMediaItems(items, index.coerceIn(0, items.lastIndex), position)
            newPlayer.setRepeatMode(repeatMode)
            newPlayer.prepare()
            newPlayer.playWhenReady = playWhenReady
        }
        session.setPlayer(newPlayer)
    }

    /**
     * Применяет новое качество к уже играющей очереди: пересоздаёт ExoPlayer под той же
     * MediaSession с новыми Uri треков (качество в URI), сохраняя очередь, позицию,
     * повтор и playWhenReady. Кэш SimpleCache не пересоздаётся — ключи разные.
     */
    private fun recreatePlayerForQuality() {
        val session = mediaSession ?: return
        val oldPlayer = session.player
        if (oldPlayer.mediaItemCount == 0) return
        val items = ArrayList<MediaItem>(oldPlayer.mediaItemCount)
        for (index in 0 until oldPlayer.mediaItemCount) {
            val item = oldPlayer.getMediaItemAt(index)
            val currentUri = item.localConfiguration?.uri?.toString()
            val trackId = item.mediaId.takeIf { it.isNotBlank() }
                ?: currentUri?.substringAfterLast('/')?.substringBefore('?')
                ?: continue
            items.add(item.buildUpon().setUri(trackUri(trackId, lastAudioQuality.wire)).build())
        }
        if (items.isEmpty()) return
        val index = oldPlayer.currentMediaItemIndex.coerceIn(0, items.lastIndex)
        val position = oldPlayer.currentPosition.coerceAtLeast(0L)
        val playWhenReady = oldPlayer.playWhenReady
        val repeatMode = oldPlayer.repeatMode

        cancelPrefetch()
        runCatching { oldPlayer.release() }
        val newPlayer = createPlayer(cache)
        newPlayer.setMediaItems(items, index, position)
        newPlayer.setRepeatMode(repeatMode)
        newPlayer.prepare()
        newPlayer.playWhenReady = playWhenReady
        session.setPlayer(newPlayer)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    /** Внешние команды и медиа-кнопки (пульт, гарнитура, Bluetooth, уведомление-плеер). */
    private inner class MediaSessionCallback : MediaSession.Callback {
        override fun onPlayerCommandRequest(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommand: Int
        ): Int = when (playerCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                requestExternalNext()
                SessionResult.RESULT_ERROR_NOT_SUPPORTED
            }
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                requestExternalPrevious()
                SessionResult.RESULT_ERROR_NOT_SUPPORTED
            }
            else -> SessionResult.RESULT_SUCCESS
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                ?: return false
            if (event.action != KeyEvent.ACTION_DOWN) return false
            return when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    requestExternalNext()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    requestExternalPrevious()
                    true
                }
                else -> false
            }
        }
    }

    /**
     * Next с медиа-кнопки или уведомления: в Волне — feedback `skip`, переход к следующему
     * треку (в конце очереди — добор порции) и подгрузка следующей порции заранее; в
     * остальных очередях — обычный next из [PlayerController] (повтор и шаффл учитываются).
     */
    private fun requestExternalNext() {
        val playerController = appContainer.player
        val state = playerController.state.value
        if (state.queue.isEmpty()) return
        if (state.kind != QueueKind.WAVE && state.kind != QueueKind.ROTOR) {
            playerController.next()
            return
        }
        serviceScope.launch {
            val current = playerController.state.value.currentTrack ?: return@launch
            if (state.kind == QueueKind.WAVE) runCatching { appContainer.repository.waveSkip(current.id) }
            val latest = playerController.state.value
            if (latest.currentIndex < latest.queue.lastIndex) {
                playerController.next()
            } else {
                val fresh = runCatching {
                    if (state.kind == QueueKind.ROTOR) appContainer.repository.rotorMore()
                    else appContainer.repository.waveMore()
                }.getOrNull().orEmpty()
                if (fresh.isNotEmpty()) {
                    playerController.appendTracks(fresh)
                    playerController.next()
                }
            }
            preloadWaveIfNearEnd()
        }
    }

    private fun requestExternalPrevious() {
        val playerController = appContainer.player
        if (playerController.state.value.queue.isEmpty()) return
        playerController.previous()
    }

    /** Подгрузка следующей порции Волны, когда до конца очереди осталось не больше 2 треков. */
    private suspend fun preloadWaveIfNearEnd() {
        // Даём MediaController обновить состояние после перехода, затем смотрим позицию в очереди.
        delay(WAVE_STATE_SETTLE_MS)
        val playerController = appContainer.player
        val state = playerController.state.value
        if ((state.kind != QueueKind.WAVE && state.kind != QueueKind.ROTOR) || state.queue.isEmpty()) return
        if (state.queue.lastIndex - state.currentIndex > WAVE_PRELOAD_THRESHOLD) return
        val fresh = runCatching {
            if (state.kind == QueueKind.ROTOR) appContainer.repository.rotorMore()
            else appContainer.repository.waveMore()
        }.getOrNull().orEmpty()
        if (fresh.isNotEmpty()) playerController.appendTracks(fresh)
    }

    /** Предзагрузка активна только во время воспроизведения: на паузе/остановке отменяется. */
    private fun updatePrefetch(player: Player) {
        val factory = cacheDataSourceFactory
        val nextTrackId = if (factory != null && player.playWhenReady && player.isPlaying) {
            val index = nextIndexForPrefetch(
                player.currentMediaItemIndex,
                player.mediaItemCount,
                player.repeatMode.toRepeatMode()
            )
            index?.let { mediaIndex ->
                player.getMediaItemAt(mediaIndex).mediaId.takeIf(String::isNotBlank)
            }
        } else {
            null
        }
        if (nextTrackId == null) {
            if (prefetchJob != null || prefetchTrackId != null) cancelPrefetch()
            return
        }
        if (prefetchTrackId == nextTrackId && prefetchJob?.isActive == true) return
        cancelPrefetch()
        prefetchTrackId = nextTrackId
        val qualityWire = appContainer.audioQuality.quality.value.wire
        prefetchJob = serviceScope.launch(Dispatchers.IO) { prefetch(factory!!, nextTrackId, qualityWire) }
    }

    /** Читает следующий трек через тот же CacheDataSource: данные ложатся в кэш целиком. */
    private suspend fun prefetch(factory: CacheDataSource.Factory, trackId: String, qualityWire: String) {
        val dataSpec = DataSpec.Builder().setUri(trackUri(trackId, qualityWire)).build()
        val dataSource = factory.createDataSource()
        prefetchDataSource = dataSource
        runCatching {
            dataSource.open(dataSpec)
            val buffer = ByteArray(PREFETCH_BUFFER_BYTES)
            while (currentCoroutineContext().isActive) {
                if (dataSource.read(buffer, 0, buffer.size) == C.RESULT_END_OF_INPUT) break
            }
        }
        runCatching { dataSource.close() }
        if (prefetchDataSource === dataSource) prefetchDataSource = null
    }

    private fun cancelPrefetch() {
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchTrackId = null
        prefetchDataSource?.let { dataSource -> runCatching { dataSource.close() } }
        prefetchDataSource = null
    }

    override fun onDestroy() {
        cancelPrefetch()
        cacheLimitJob?.cancel()
        cacheLimitJob = null
        qualityJob?.cancel()
        qualityJob = null
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        releaseCache()
        super.onDestroy()
    }

    private companion object {
        const val PREFETCH_BUFFER_BYTES = 64 * 1024
        const val WAVE_PRELOAD_THRESHOLD = 2
        const val WAVE_STATE_SETTLE_MS = 500L
    }
}

/**
 * P15-01: фабрика рендеров с нашим эквалайзером в аудиотракте — [DefaultAudioSink] получает
 * [EqualizerAudioProcessor] первым в цепочке (затем стандартные silence skipping и Sonic).
 */
private class EqualizerRenderersFactory(
    context: Context,
    private val processor: EqualizerAudioProcessor
) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setAudioProcessors(arrayOf<AudioProcessor>(processor))
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .build()
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    else -> RepeatMode.OFF
}
