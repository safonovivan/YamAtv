package com.safonov.yamatv14.player

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.safonov.yamatv14.YamAtvApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * Фоновый плеер (Media3): MediaSessionService + ExoPlayer. Ссылка на поток получается
 * лениво через [com.safonov.yamatv14.data.stream.StreamResolver] по id трека из URI
 * `yamatv://track/{id}`; прочитанные данные пишутся в аудио-кэш [SimpleCache]
 * (≤ [AudioCache.MAX_BYTES], LRU) и повторно берутся из него. Пока трек играет,
 * следующий трек очереди предзагружается в кэш целиком; при паузе, остановке или
 * смене трека предзагрузка отменяется.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var cache: SimpleCache? = null
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var prefetchJob: Job? = null
    private var prefetchTrackId: String? = null
    @Volatile
    private var prefetchDataSource: DataSource? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as YamAtvApp).container

        val audioCache = runCatching {
            SimpleCache(
                AudioCache.directory(this),
                LeastRecentlyUsedCacheEvictor(AudioCache.MAX_BYTES),
                StandaloneDatabaseProvider(this)
            )
        }.getOrNull()
        cache = audioCache

        val upstream = OkHttpDataSource.Factory(OkHttpClient())
        val resolving = ResolvingDataSource.Factory(upstream) { dataSpec ->
            val trackId = dataSpec.uri.lastPathSegment
                ?: throw IOException("Некорректный адрес трека")
            val url = container.streamResolver.resolveBlocking(trackId)
            dataSpec.buildUpon()
                .setUri(url)
                .setKey("yamatv-track-$trackId")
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

        val player = ExoPlayer.Builder(this)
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

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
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
        prefetchJob = serviceScope.launch(Dispatchers.IO) { prefetch(factory!!, nextTrackId) }
    }

    /** Читает следующий трек через тот же CacheDataSource: данные ложатся в кэш целиком. */
    private suspend fun prefetch(factory: CacheDataSource.Factory, trackId: String) {
        val dataSpec = DataSpec.Builder().setUri(trackUri(trackId)).build()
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
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        cache?.release()
        cache = null
        cacheDataSourceFactory = null
        super.onDestroy()
    }

    private companion object {
        const val PREFETCH_BUFFER_BYTES = 64 * 1024
    }
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    else -> RepeatMode.OFF
}
