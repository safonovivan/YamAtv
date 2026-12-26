package com.safonov.yamatv14.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

data class AuthAccount(
    val uid: Long,
    val login: String,
    val hasPlus: Boolean,
    val plusKnown: Boolean
)

/**
 * Токен и данные аккаунта хранятся только в EncryptedSharedPreferences (Keystore).
 * Запасного варианта с открытым файлом нет: при недоступности или повреждении хранилища
 * приложение не падает, токен не сохраняется, пользователь видит понятное сообщение.
 */
class AuthStore(context: Context, forceUnavailable: Boolean = false) {

    private val appContext = context.applicationContext
    private var prefs: SharedPreferences? = null
    val initError: String?
    private var pendingNotice: String? = null

    init {
        if (forceUnavailable) {
            initError = MSG_UNAVAILABLE
        } else {
            val opened = openStorage()
            if (opened == null) {
                initError = MSG_UNAVAILABLE
            } else {
                prefs = opened
                initError = null
            }
        }
    }

    private fun openStorage(): SharedPreferences? {
        val first = runCatching { createPrefs() }.getOrNull()
        if (first != null) return first
        // Одна попытка восстановления: удаляем только зашифрованный файл auth_secure и создаём заново.
        val file = File(appContext.dataDir, "shared_prefs/$PREFS_NAME.xml")
        if (file.exists()) {
            runCatching { appContext.deleteSharedPreferences(PREFS_NAME) }
            val second = runCatching { createPrefs() }.getOrNull()
            if (second != null) {
                pendingNotice = MSG_CORRUPT
                return second
            }
        }
        return null
    }

    private fun createPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun takeNotice(): String? {
        val notice = pendingNotice
        pendingNotice = null
        return notice
    }

    fun getToken(): String? {
        val storage = prefs ?: return null
        return runCatching {
            storage.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
        }.getOrElse {
            pendingNotice = MSG_READ_FAILED
            null
        }
    }

    fun saveToken(token: String): Boolean {
        val storage = prefs ?: return false
        val saved = runCatching {
            storage.edit()
                .clear()
                .putString(KEY_TOKEN, token)
                .commit()
        }.getOrDefault(false)
        return saved && getToken() == token
    }

    fun getAccount(): AuthAccount? {
        val storage = prefs ?: return null
        return runCatching {
            val login = storage.getString(KEY_LOGIN, null)?.takeIf { it.isNotBlank() }
            if (login == null) {
                null
            } else {
                AuthAccount(
                    uid = storage.getLong(KEY_UID, 0L),
                    login = login,
                    hasPlus = storage.getBoolean(KEY_PLUS, false),
                    plusKnown = storage.getBoolean(KEY_PLUS_KNOWN, false)
                )
            }
        }.getOrNull()
    }

    fun saveAccount(account: AuthAccount) {
        val storage = prefs ?: return
        runCatching {
            storage.edit()
                .putLong(KEY_UID, account.uid)
                .putString(KEY_LOGIN, account.login)
                .putBoolean(KEY_PLUS, account.hasPlus)
                .putBoolean(KEY_PLUS_KNOWN, account.plusKnown)
                .apply()
        }
    }

    fun clear() {
        val storage = prefs ?: return
        val cleared = runCatching { storage.edit().clear().commit() }.getOrDefault(false)
        if (!cleared) {
            runCatching { appContext.deleteSharedPreferences(PREFS_NAME) }
        }
    }

    private companion object {
        const val PREFS_NAME = "auth_secure"
        const val KEY_TOKEN = "token"
        const val KEY_UID = "uid"
        const val KEY_LOGIN = "login"
        const val KEY_PLUS = "plus"
        const val KEY_PLUS_KNOWN = "plus_known"
        const val MSG_UNAVAILABLE =
            "Защищённое хранилище недоступно. Вход невозможен: токен не сохраняется в открытом виде."
        const val MSG_CORRUPT = "Хранилище входа было повреждено. Войдите снова."
        const val MSG_READ_FAILED = "Не удалось прочитать защищённое хранилище. Войдите снова."
    }
}
