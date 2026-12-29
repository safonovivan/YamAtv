package com.safonov.yamatv14

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.safonov.yamatv14.data.auth.AuthStore
import com.safonov.yamatv14.ui.AppRoot
import com.safonov.yamatv14.ui.theme.YamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) {
            // Только debug: хуки для проверки 401 и недоступности Keystore.
            val container = (application as YamAtvApp).container
            if (intent?.getBooleanExtra(DEBUG_KEYSTORE_FAIL, false) == true) {
                container.authStore = AuthStore(this, forceUnavailable = true)
            }
            intent?.getStringExtra(DEBUG_FAKE_TOKEN)
                ?.takeIf { it.isNotBlank() }
                ?.let { token ->
                    container.authStore.storePendingToken(token)
                }
        }
        setContent {
            YamTheme {
                AppRoot()
            }
        }
    }

    private companion object {
        const val DEBUG_FAKE_TOKEN = "debug_fake_token"
        const val DEBUG_KEYSTORE_FAIL = "debug_keystore_fail"
    }
}
