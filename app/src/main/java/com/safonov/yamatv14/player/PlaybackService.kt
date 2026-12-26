package com.safonov.yamatv14.player

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.safonov.yamatv14.YamAtvApp
import okhttp3.OkHttpClient
import java.io.IOException

/**
 * Фоновый плеер (Media3): MediaSessionService + ExoPlayer. Ссылка на поток получается
 * лениво через [com.safonov.yamatv14.data.stream.StreamResolver] по id трека из URI `yamatv://track/{id}`.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as YamAtvApp).container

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

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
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

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
