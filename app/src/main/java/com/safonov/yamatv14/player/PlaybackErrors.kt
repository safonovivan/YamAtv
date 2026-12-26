package com.safonov.yamatv14.player

import androidx.media3.common.PlaybackException
import com.safonov.yamatv14.data.api.UnauthorizedException

/** Сколько ошибок подряд допускаем, прежде чем остановить воспроизведение очереди. */
internal const val MAX_CONSECUTIVE_PLAYBACK_ERRORS = 3

/** Сколько держится сообщение «Трек недоступен — пропущен» после автопропуска. */
internal const val SKIP_MESSAGE_VISIBLE_MS = 5_000L

/**
 * Понятный пользователю текст ошибки воспроизведения по коду PlaybackException и
 * сообщениям причины. Тип исключения через MediaSession может не передаться, но текст
 * сообщения сохраняется, поэтому известные тексты StreamResolver/NetworkClient
 * распознаём по содержимому.
 */
internal fun describePlaybackError(errorCode: Int, error: Throwable?): String {
    val chain = causeChain(error)
    val messages = chain.mapNotNull { it.message?.takeIf { message -> message.isNotBlank() } }
    if (chain.any { it is UnauthorizedException } ||
        messages.any { it.contains("HTTP 401") || it.contains("Нет токена авторизации") }
    ) {
        return "Сессия истекла. Войдите снова."
    }
    KNOWN_MESSAGES.firstOrNull { (needle, _) -> messages.any { it.contains(needle) } }
        ?.let { return it.second }
    return when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Нет подключения к интернету. Проверьте сеть."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
            "Сервер вернул ошибку при загрузке потока."
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Поток недоступен."
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Нет доступа к потоку."
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> "Не удалось прочитать поток."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Не удалось прочитать поток."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            "Формат трека не поддерживается."
        else -> "Не удалось загрузить поток."
    }
}

private val KNOWN_MESSAGES: List<Pair<String, String>> = listOf(
    "Нет подключения к интернету" to "Нет подключения к интернету. Проверьте сеть.",
    "Сервер не ответил вовремя" to "Сервер не ответил вовремя. Попробуйте ещё раз.",
    "Слишком много запросов" to "Слишком много запросов. Попробуйте позже.",
    "Доступ запрещён" to "Доступ запрещён.",
    "Запрошенные данные не найдены" to "Запрошенные данные не найдены.",
    "Сервер Яндекс Музыки временно недоступен" to "Сервер Яндекс Музыки временно недоступен. Попробуйте позже.",
    "Для трека нет доступного потока" to "Для трека нет доступного потока.",
    "Не удалось построить ссылку на поток" to "Не удалось построить ссылку на поток.",
    "Не удалось выполнить запрос" to "Не удалось выполнить запрос. Проверьте подключение.",
    "Неожиданный ответ сервера" to "Неожиданный ответ сервера."
)

private fun causeChain(error: Throwable?): List<Throwable> {
    val result = mutableListOf<Throwable>()
    val seen = mutableSetOf<Throwable>()
    var current = error
    while (current != null && seen.add(current)) {
        result += current
        current = current.cause
    }
    return result
}

/**
 * Следующий трек после ошибки: вперёд по очереди; на последнем треке — по кругу,
 * только если включён повтор «вся очередь»; иначе null (остановка с сообщением).
 */
internal fun nextIndexAfterError(currentIndex: Int, queueSize: Int, repeatMode: RepeatMode): Int? {
    if (queueSize <= 0) return null
    if (currentIndex + 1 < queueSize) return currentIndex + 1
    return if (repeatMode == RepeatMode.ALL && queueSize > 1) 0 else null
}

internal fun isErrorLimitReached(consecutiveErrors: Int): Boolean =
    consecutiveErrors >= MAX_CONSECUTIVE_PLAYBACK_ERRORS

/** Сообщение при автопропуске недоступного трека. */
internal fun unavailableTrackMessage(title: String?): String =
    if (!title.isNullOrBlank()) "Трек «${title.trim()}» недоступен — пропущен" else "Трек недоступен — пропущен"

/** Сообщение при остановке воспроизведения из-за ошибок. */
internal fun playbackStoppedMessage(reason: String, afterSeries: Boolean): String =
    if (afterSeries) "Не удалось воспроизвести треки. $reason" else "Не удалось воспроизвести трек. $reason"

/** Сообщение, если трек не запустился без автопропуска (пауза, восстановление). */
internal fun unavailableReasonMessage(title: String?, reason: String): String =
    if (!title.isNullOrBlank()) "Трек «${title.trim()}» недоступен. $reason" else "Трек недоступен. $reason"
