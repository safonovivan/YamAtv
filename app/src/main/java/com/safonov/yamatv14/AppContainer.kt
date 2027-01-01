package com.safonov.yamatv14

import android.content.Context
import com.safonov.yamatv14.data.api.YandexApi
import com.safonov.yamatv14.data.auth.AuthStore
import com.safonov.yamatv14.data.history.PlayHistoryStore
import com.safonov.yamatv14.data.history.SearchHistoryStore
import com.safonov.yamatv14.data.repo.MusicRepository
import com.safonov.yamatv14.data.rotor.RotorCatalog
import com.safonov.yamatv14.data.settings.AudioQuality
import com.safonov.yamatv14.data.settings.AudioQualityStore
import com.safonov.yamatv14.data.settings.CacheLimitStore
import com.safonov.yamatv14.data.settings.EqualizerStore
import com.safonov.yamatv14.data.settings.HistoryLimitStore
import com.safonov.yamatv14.data.settings.RotorSelectionStore
import com.safonov.yamatv14.data.settings.RowLimitStore
import com.safonov.yamatv14.data.settings.WaveModeStore
import com.safonov.yamatv14.data.stream.StreamResolver
import com.safonov.yamatv14.data.update.UpdateManager
import com.safonov.yamatv14.player.EqualizerAudioProcessor
import com.safonov.yamatv14.player.EqualizerController
import com.safonov.yamatv14.player.LyricsController
import com.safonov.yamatv14.player.PlayerController
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val focus = FocusCoordinator()
    var authStore: AuthStore = AuthStore(appContext)
    val api = YandexApi()
    val searchHistory = SearchHistoryStore(appContext)
    val playHistory = PlayHistoryStore(appContext)
    val historyLimit = HistoryLimitStore(appContext)
    val rowLimit = RowLimitStore(appContext)
    val cacheLimit = CacheLimitStore(appContext)
    val audioQuality = AudioQualityStore(appContext)
    val waveMode = WaveModeStore(appContext)
    val rotorSelection = RotorSelectionStore(appContext)
    val rotorCatalog = RotorCatalog(appContext)
    val equalizerStore = EqualizerStore(appContext)
    /** Процессор эквалайзера (P15-01): один на приложение, живёт в аудиотракте ExoPlayer. */
    val equalizerProcessor = EqualizerAudioProcessor()
    val equalizer: EqualizerController by lazy {
        EqualizerController(equalizerProcessor, equalizerStore)
    }
    /** Тексты песен (P14-01): синхронный LRC по кнопке «Текст», кэш в памяти на сеанс. */
    val lyrics: LyricsController by lazy {
        LyricsController(appScope) { track ->
            val token = authStore.getToken()
            if (token.isNullOrBlank()) null else api.lyrics(token, track.id, track.durationMs)
        }
    }
    val updateManager = UpdateManager(appContext, appScope)
    val repository: MusicRepository by lazy { MusicRepository(api, authStore) }
    val streamResolver: StreamResolver by lazy {
        StreamResolver(
            api = api,
            tokenProvider = { authStore.getToken() },
            qualityProvider = { audioQuality.quality.value }
        )
    }
    val player: PlayerController by lazy {
        PlayerController(
            context = appContext,
            onTrackPlayed = { track ->
                val uid = authStore.getAccount()?.uid ?: 0L
                if (uid > 0) playHistory.record(uid, track, historyLimit.limit.value)
            },
            qualityProvider = { audioQuality.quality.value }
        )
    }
}
