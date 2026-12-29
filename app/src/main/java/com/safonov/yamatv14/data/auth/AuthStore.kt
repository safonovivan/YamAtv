package com.safonov.yamatv14.data.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AuthAccount(
    val uid: Long,
    val login: String,
    val hasPlus: Boolean,
    val plusKnown: Boolean,
    val avatarUrl: String? = null
)

/** Снимок аккаунтов и активного аккаунта для UI; [revision] меняется при любом обновлении. */
data class AuthState(
    val accounts: List<AuthAccount> = emptyList(),
    val activeUid: Long? = null,
    val revision: Long = 0L
) {
    val activeAccount: AuthAccount?
        get() = activeUid?.let { id -> accounts.firstOrNull { it.uid == id } } ?: accounts.firstOrNull()
}

internal const val MAX_AUTH_ACCOUNTS = 3

/** Запись аккаунта вместе с токеном; наружу токен не отдаётся (только через [AuthStore.getToken]). */
internal data class StoredAuthAccount(val token: String, val account: AuthAccount)

internal fun encodeStoredAccounts(accounts: List<StoredAuthAccount>): String {
    val arr = JSONArray()
    accounts.forEach { stored ->
        val account = stored.account
        arr.put(
            JSONObject()
                .put("token", stored.token)
                .put("uid", account.uid)
                .put("login", account.login)
                .put("hasPlus", account.hasPlus)
                .put("plusKnown", account.plusKnown)
                .apply { account.avatarUrl?.takeIf { it.isNotBlank() }?.let { put("avatarUrl", it) } }
        )
    }
    return arr.toString()
}

internal fun decodeStoredAccounts(json: String?): List<StoredAuthAccount> {
    if (json.isNullOrBlank()) return emptyList()
    val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    val result = ArrayList<StoredAuthAccount>()
    val seenUid = HashSet<Long>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val token = o.optString("token").takeIf { it.isNotBlank() && it != "null" } ?: continue
        val uid = o.optLong("uid", 0L)
        if (uid <= 0 || !seenUid.add(uid)) continue
        val login = o.optString("login").takeIf { it.isNotBlank() && it != "null" } ?: "Яндекс Аккаунт"
        val avatar = o.optString("avatarUrl").takeIf { it.isNotBlank() && it != "null" }
        result += StoredAuthAccount(
            token = token,
            account = AuthAccount(
                uid = uid,
                login = login,
                hasPlus = o.optBoolean("hasPlus", false),
                plusKnown = o.optBoolean("plusKnown", false),
                avatarUrl = avatar
            )
        )
    }
    return result
}

/**
 * Добавляет новый аккаунт или обновляет существующий с тем же uid (новый токен).
 * Возвращает null, если достигнут лимит [MAX_AUTH_ACCOUNTS] и это новый аккаунт.
 */
internal fun addOrUpdateStoredAccount(
    accounts: List<StoredAuthAccount>,
    token: String,
    account: AuthAccount,
    max: Int = MAX_AUTH_ACCOUNTS
): List<StoredAuthAccount>? {
    if (token.isBlank() || account.uid <= 0) return null
    val existing = accounts.indexOfFirst { it.account.uid == account.uid }
    return when {
        existing >= 0 -> accounts.toMutableList().also { it[existing] = StoredAuthAccount(token, account) }
        accounts.size >= max -> null
        else -> accounts + StoredAuthAccount(token, account)
    }
}

internal fun removeStoredAccount(accounts: List<StoredAuthAccount>, uid: Long): List<StoredAuthAccount> =
    accounts.filterNot { it.account.uid == uid }

/** Активный uid: текущий, если он ещё есть в списке, иначе первый оставшийся (или null). */
internal fun resolveActiveUid(accounts: List<StoredAuthAccount>, current: Long?): Long? {
    if (current != null && accounts.any { it.account.uid == current }) return current
    return accounts.firstOrNull()?.account?.uid
}

/**
 * Несколько аккаунтов (до [MAX_AUTH_ACCOUNTS]) с токенами в EncryptedSharedPreferences (Keystore).
 * Запасного варианта с открытым файлом нет: при недоступности или повреждении хранилища
 * приложение не падает, токен не сохраняется, пользователь видит понятное сообщение.
 */
class AuthStore(context: Context, forceUnavailable: Boolean = false) {

    private val appContext = context.applicationContext
    private var prefs: SharedPreferences? = null
    val initError: String?
    private var pendingNotice: String? = null

    private var accounts: List<StoredAuthAccount> = emptyList()
    private var activeUid: Long? = null
    private var pendingToken: String? = null
    private var revision = 0L

    private val _state = MutableStateFlow(AuthState())
    val state: StateFlow<AuthState> = _state.asStateFlow()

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
                loadFromStorage()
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

    private fun loadFromStorage() {
        val storage = prefs ?: return
        runCatching {
            if (storage.contains(KEY_ACCOUNTS)) {
                accounts = decodeStoredAccounts(storage.getString(KEY_ACCOUNTS, null))
                activeUid = storage.getLong(KEY_ACTIVE_UID, -1L).takeIf { it > 0L }
                pendingToken = storage.getString(KEY_PENDING_TOKEN, null)?.takeIf { it.isNotBlank() }
                activeUid = resolveActiveUid(accounts, activeUid)
                persistAccounts()
            } else {
                migrateLegacy(storage)
            }
        }.onFailure { pendingNotice = MSG_READ_FAILED }
        publish()
    }

    /** Миграция старого одиночного формата (token/uid/login/plus/plus_known) в список аккаунтов. */
    private fun migrateLegacy(storage: SharedPreferences) {
        val token = storage.getString(KEY_LEGACY_TOKEN, null)?.takeIf { it.isNotBlank() }
        if (token == null) {
            accounts = emptyList()
            activeUid = null
            pendingToken = storage.getString(KEY_PENDING_TOKEN, null)?.takeIf { it.isNotBlank() }
            return
        }
        val uid = storage.getLong(KEY_LEGACY_UID, 0L)
        val login = storage.getString(KEY_LEGACY_LOGIN, null)?.takeIf { it.isNotBlank() }
        if (uid > 0L && login != null) {
            val account = AuthAccount(
                uid = uid,
                login = login,
                hasPlus = storage.getBoolean(KEY_LEGACY_PLUS, false),
                plusKnown = storage.getBoolean(KEY_LEGACY_PLUS_KNOWN, false)
            )
            accounts = listOf(StoredAuthAccount(token, account))
            activeUid = uid
            pendingToken = null
        } else {
            accounts = emptyList()
            activeUid = null
            pendingToken = token
        }
        persistAccounts()
        runCatching {
            storage.edit()
                .remove(KEY_LEGACY_TOKEN)
                .remove(KEY_LEGACY_UID)
                .remove(KEY_LEGACY_LOGIN)
                .remove(KEY_LEGACY_PLUS)
                .remove(KEY_LEGACY_PLUS_KNOWN)
                .apply()
        }
    }

    private fun persistAccounts(): Boolean {
        val storage = prefs ?: return false
        return runCatching {
            val editor = storage.edit()
                .putString(KEY_ACCOUNTS, encodeStoredAccounts(accounts))
            val uid = activeUid
            if (uid != null && uid > 0L) editor.putLong(KEY_ACTIVE_UID, uid) else editor.remove(KEY_ACTIVE_UID)
            val pending = pendingToken
            if (pending != null) editor.putString(KEY_PENDING_TOKEN, pending) else editor.remove(KEY_PENDING_TOKEN)
            editor.commit()
        }.getOrDefault(false)
    }

    private fun publish() {
        revision += 1
        _state.value = AuthState(
            accounts = accounts.map { it.account },
            activeUid = activeUid,
            revision = revision
        )
    }

    private fun activeStored(): StoredAuthAccount? =
        activeUid?.let { id -> accounts.firstOrNull { it.account.uid == id } } ?: accounts.firstOrNull()

    fun getAccounts(): List<AuthAccount> = accounts.map { it.account }

    fun getActiveUid(): Long? = activeStored()?.account?.uid

    fun getAccount(): AuthAccount? = activeStored()?.account

    /** Токен активного аккаунта; пока аккаунт не завершён после входа — токен ожидающего входа. */
    fun getToken(): String? =
        activeStored()?.token?.takeIf { it.isNotBlank() } ?: pendingToken?.takeIf { it.isNotBlank() }

    fun getPendingToken(): String? = pendingToken?.takeIf { it.isNotBlank() }

    /** Временное хранение токена до получения профиля (вход или добавление аккаунта). */
    fun storePendingToken(token: String): Boolean {
        if (token.isBlank()) return false
        val previous = pendingToken
        pendingToken = token
        if (!persistAccounts()) {
            pendingToken = previous
            return false
        }
        return pendingToken == token
    }

    fun clearPendingToken() {
        if (pendingToken == null) return
        pendingToken = null
        persistAccounts()
    }

    /**
     * Завершает вход: сохраняет токен и профиль, делает аккаунт активным.
     * false — превышен лимит аккаунтов (или данные некорректны).
     */
    fun completeLogin(token: String, account: AuthAccount): Boolean {
        val updated = addOrUpdateStoredAccount(accounts, token, account) ?: return false
        val previousAccounts = accounts
        val previousActive = activeUid
        val previousPending = pendingToken
        accounts = updated
        activeUid = account.uid
        pendingToken = null
        if (!persistAccounts()) {
            accounts = previousAccounts
            activeUid = previousActive
            pendingToken = previousPending
            return false
        }
        publish()
        return true
    }

    /** Обновляет логин/подписку/аватар активного аккаунта, не меняя токен. */
    fun updateActiveAccount(account: AuthAccount): Boolean {
        val stored = activeStored() ?: return false
        if (stored.account.uid != account.uid) return false
        val updated = accounts.map {
            if (it.account.uid == account.uid) it.copy(account = account) else it
        }
        val previous = accounts
        accounts = updated
        if (!persistAccounts()) {
            accounts = previous
            return false
        }
        publish()
        return true
    }

    /** Переключение активного аккаунта без выхода из остальных. */
    fun setActiveAccount(uid: Long): Boolean {
        if (accounts.none { it.account.uid == uid }) return false
        if (activeUid == uid) return true
        val previous = activeUid
        activeUid = uid
        if (!persistAccounts()) {
            activeUid = previous
            return false
        }
        publish()
        return true
    }

    /**
     * Выход из выбранного аккаунта: удаляет его токен и данные; если он был активным,
     * активным становится первый из оставшихся (при наличии).
     */
    fun removeAccount(uid: Long): Boolean {
        if (accounts.none { it.account.uid == uid }) return false
        val previousAccounts = accounts
        val previousActive = activeUid
        val remaining = removeStoredAccount(accounts, uid)
        accounts = remaining
        activeUid = resolveActiveUid(remaining, if (activeUid == uid) null else activeUid)
        if (!persistAccounts()) {
            accounts = previousAccounts
            activeUid = previousActive
            return false
        }
        publish()
        return true
    }

    /** Полная очистка хранилища (выход из всех аккаунтов). */
    fun clear() {
        val storage = prefs ?: return
        accounts = emptyList()
        activeUid = null
        pendingToken = null
        val cleared = runCatching { storage.edit().clear().commit() }.getOrDefault(false)
        if (!cleared) {
            runCatching { appContext.deleteSharedPreferences(PREFS_NAME) }
        }
        publish()
    }

    private companion object {
        const val PREFS_NAME = "auth_secure"
        const val KEY_ACCOUNTS = "accounts"
        const val KEY_ACTIVE_UID = "active_uid"
        const val KEY_PENDING_TOKEN = "pending_token"
        const val KEY_LEGACY_TOKEN = "token"
        const val KEY_LEGACY_UID = "uid"
        const val KEY_LEGACY_LOGIN = "login"
        const val KEY_LEGACY_PLUS = "plus"
        const val KEY_LEGACY_PLUS_KNOWN = "plus_known"
        const val MSG_UNAVAILABLE =
            "Защищённое хранилище недоступно. Вход невозможен: токен не сохраняется в открытом виде."
        const val MSG_CORRUPT = "Хранилище входа было повреждено. Войдите снова."
        const val MSG_READ_FAILED = "Не удалось прочитать защищённое хранилище. Войдите снова."
    }
}
