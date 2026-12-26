package com.safonov.yamatv14.ui.focus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

data class FocusRequest(val key: String, val id: Long, val fallback: String? = null)

/**
 * Единый владелец фокуса: помнит последний элемент каждой зоны (slot),
 * знает состав зон, умеет запросить фокус на focusKey и перевести его синхронно.
 */
class FocusCoordinator {
    private val requesters = mutableMapOf<String, FocusRequester>()
    private val memory = mutableMapOf<String, String>()
    private val slotMembers = mutableMapOf<String, LinkedHashSet<String>>()
    private val leftExitKeys = mutableSetOf<String>()
    private var requestCounter = 0L

    var currentKey: String? = null
        private set

    var pending by mutableStateOf<FocusRequest?>(null)
        private set

    fun attach(key: String, slot: String, requester: FocusRequester) {
        requesters[key] = requester
        slotMembers.getOrPut(slot) { LinkedHashSet() }.add(key)
    }

    fun detach(key: String, slot: String, requester: FocusRequester) {
        if (requesters[key] === requester) {
            requesters.remove(key)
            slotMembers[slot]?.remove(key)
        }
        if (currentKey == key) currentKey = null
    }

    fun requester(key: String): FocusRequester? = requesters[key]
    fun isAttached(key: String?): Boolean = key != null && requesters.containsKey(key)
    fun firstAttached(slot: String): String? = slotMembers[slot]?.firstOrNull()

    fun registerLeftExit(key: String) { leftExitKeys += key }
    fun unregisterLeftExit(key: String) { leftExitKeys -= key }
    fun isLeftExit(key: String?): Boolean = key != null && key in leftExitKeys

    fun onFocused(slot: String, key: String) {
        memory[slot] = key
        currentKey = key
    }

    fun onBlurred(key: String) {
        if (currentKey == key) currentKey = null
    }

    fun remember(slot: String, key: String) { memory[slot] = key }
    fun recall(slot: String): String? = memory[slot]

    /** Синхронный перевод фокуса: только если элемент уже в композиции. */
    fun focusNow(key: String?): Boolean {
        val requester = key?.let { requesters[it] } ?: return false
        return runCatching { requester.requestFocus() }.isSuccess
    }

    fun request(key: String?, fallback: String? = null) {
        if (key.isNullOrBlank()) return
        requestCounter += 1
        pending = FocusRequest(key, requestCounter, fallback)
    }

    fun consume(request: FocusRequest) {
        if (pending == request) pending = null
    }

    /** Сброс памяти фокуса при выходе из аккаунта: новый вход начинается с чистой Главной. */
    fun reset() {
        memory.clear()
        currentKey = null
        pending = null
    }
}

/**
 * Помечает фокусируемый элемент: регистрирует FocusRequester, запоминает
 * последний фокус в зоне slot и (опционально) разрешает выход в сайдбар по Left.
 */
@Composable
fun Modifier.focusTarget(
    key: String,
    slot: String,
    coordinator: FocusCoordinator,
    exitsLeft: Boolean = false
): Modifier {
    val requester = remember(key) { FocusRequester() }
    DisposableEffect(key) {
        coordinator.attach(key, slot, requester)
        if (exitsLeft) coordinator.registerLeftExit(key)
        onDispose {
            coordinator.detach(key, slot, requester)
            if (exitsLeft) coordinator.unregisterLeftExit(key)
        }
    }
    return this
        .focusRequester(requester)
        .onFocusChanged { state ->
            if (state.isFocused) coordinator.onFocused(slot, key) else coordinator.onBlurred(key)
        }
}

/**
 * Обрабатывает отложенные запросы фокуса: сначала пробует сразу (для уже существующих
 * элементов — без кадра задержки), затем ждёт появления элемента в композиции.
 */
@Composable
fun FocusRequestHost(coordinator: FocusCoordinator) {
    val pending = coordinator.pending
    LaunchedEffect(pending?.id) {
        val request = pending ?: return@LaunchedEffect
        var target = awaitRequester(coordinator, request.key, 30)
        if (target == null && request.fallback != null) {
            target = awaitRequester(coordinator, request.fallback, 10)
        }
        if (target != null) {
            var ok = runCatching { target.requestFocus() }.isSuccess
            var attempts = 0
            while (!ok && attempts < 3) {
                withFrameNanos { }
                ok = runCatching { target.requestFocus() }.isSuccess
                attempts += 1
            }
        }
        coordinator.consume(request)
    }
}

private suspend fun awaitRequester(
    coordinator: FocusCoordinator,
    key: String,
    maxFrames: Int
): FocusRequester? {
    var requester = coordinator.requester(key)
    var frames = 0
    while (requester == null && frames < maxFrames) {
        withFrameNanos { }
        frames += 1
        requester = coordinator.requester(key)
    }
    return requester
}
