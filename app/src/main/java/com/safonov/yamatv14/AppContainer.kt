package com.safonov.yamatv14

import android.content.Context
import com.safonov.yamatv14.data.api.YandexApi
import com.safonov.yamatv14.data.auth.AuthStore
import com.safonov.yamatv14.data.history.SearchHistoryStore
import com.safonov.yamatv14.data.repo.MusicRepository
import com.safonov.yamatv14.data.update.UpdateRepository
import com.safonov.yamatv14.ui.focus.FocusCoordinator

class AppContainer(context: Context) {
    val focus = FocusCoordinator()
    var authStore: AuthStore = AuthStore(context.applicationContext)
    val api = YandexApi()
    val searchHistory = SearchHistoryStore(context.applicationContext)
    val updates = UpdateRepository()
    val repository: MusicRepository by lazy { MusicRepository(api, authStore) }
}
