package com.safonov.yamatv14.player

import androidx.media3.common.PlaybackException
import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.UnauthorizedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PlaybackErrorsTest {

    @Test
    fun describePlaybackError_networkByCode() {
        assertEquals(
            "Нет подключения к интернету. Проверьте сеть.",
            describePlaybackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, null)
        )
        assertEquals(
            "Нет подключения к интернету. Проверьте сеть.",
            describePlaybackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, null)
        )
    }

    @Test
    fun describePlaybackError_knownNetworkMessages() {
        assertEquals(
            "Нет подключения к интернету. Проверьте сеть.",
            describePlaybackError(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                ApiException("Нет подключения к интернету. Проверьте сеть.")
            )
        )
        assertEquals(
            "Сервер не ответил вовремя. Попробуйте ещё раз.",
            describePlaybackError(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                ApiException("Сервер не ответил вовремя. Попробуйте ещё раз.")
            )
        )
        assertEquals(
            "Сервер Яндекс Музыки временно недоступен. Попробуйте позже.",
            describePlaybackError(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                ApiException("Сервер Яндекс Музыки временно недоступен. Попробуйте позже.", 503)
            )
        )
        assertEquals(
            "Нет подключения к интернету. Проверьте сеть.",
            describePlaybackError(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                RuntimeException("Source error", ApiException("Нет подключения к интернету. Проверьте сеть."))
            )
        )
    }

    @Test
    fun describePlaybackError_unauthorized() {
        assertEquals(
            "Сессия истекла. Войдите снова.",
            describePlaybackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, UnauthorizedException())
        )
        assertEquals(
            "Сессия истекла. Войдите снова.",
            describePlaybackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException("HTTP 401"))
        )
        assertEquals(
            "Сессия истекла. Войдите снова.",
            describePlaybackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException("Нет токена авторизации"))
        )
    }

    @Test
    fun describePlaybackError_resolverMessages() {
        assertEquals(
            "Для трека нет доступного потока.",
            describePlaybackError(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                IOException("Для трека нет доступного потока")
            )
        )
        assertEquals(
            "Не удалось построить ссылку на поток.",
            describePlaybackError(
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                IOException("Не удалось построить ссылку на поток")
            )
        )
    }

    @Test
    fun describePlaybackError_codesForHttpParsingAndDecoding() {
        assertEquals(
            "Сервер вернул ошибку при загрузке потока.",
            describePlaybackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, null)
        )
        assertEquals(
            "Не удалось прочитать поток.",
            describePlaybackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, null)
        )
        assertEquals(
            "Формат трека не поддерживается.",
            describePlaybackError(PlaybackException.ERROR_CODE_DECODING_FAILED, null)
        )
        assertEquals(
            "Формат трека не поддерживается.",
            describePlaybackError(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, null)
        )
        assertEquals(
            "Не удалось загрузить поток.",
            describePlaybackError(PlaybackException.ERROR_CODE_UNSPECIFIED, null)
        )
    }

    @Test
    fun nextIndexAfterError_forwardAndWrapOnlyForRepeatAll() {
        assertEquals(1, nextIndexAfterError(0, 3, RepeatMode.OFF))
        assertEquals(2, nextIndexAfterError(1, 3, RepeatMode.ONE))
        assertNull(nextIndexAfterError(2, 3, RepeatMode.OFF))
        assertNull(nextIndexAfterError(2, 3, RepeatMode.ONE))
        assertEquals(0, nextIndexAfterError(2, 3, RepeatMode.ALL))
        assertNull(nextIndexAfterError(0, 1, RepeatMode.ALL))
        assertNull(nextIndexAfterError(0, 0, RepeatMode.ALL))
    }

    @Test
    fun errorLimitReached_atThreeConsecutiveErrors() {
        assertFalse(isErrorLimitReached(0))
        assertFalse(isErrorLimitReached(2))
        assertTrue(isErrorLimitReached(3))
        assertTrue(isErrorLimitReached(4))
        assertEquals(3, MAX_CONSECUTIVE_PLAYBACK_ERRORS)
    }

    @Test
    fun userMessages_includeTrackTitleAndReason() {
        assertEquals("Трек «Песня» недоступен — пропущен", unavailableTrackMessage("Песня"))
        assertEquals("Трек недоступен — пропущен", unavailableTrackMessage(null))
        assertEquals("Трек недоступен — пропущен", unavailableTrackMessage("  "))
        assertEquals(
            "Не удалось воспроизвести треки. Нет подключения к интернету. Проверьте сеть.",
            playbackStoppedMessage("Нет подключения к интернету. Проверьте сеть.", afterSeries = true)
        )
        assertEquals(
            "Не удалось воспроизвести трек. Для трека нет доступного потока.",
            playbackStoppedMessage("Для трека нет доступного потока.", afterSeries = false)
        )
        assertEquals(
            "Трек «Песня» недоступен. Нет подключения к интернету. Проверьте сеть.",
            unavailableReasonMessage("Песня", "Нет подключения к интернету. Проверьте сеть.")
        )
        assertEquals("Трек недоступен. Ошибка.", unavailableReasonMessage(null, "Ошибка."))
    }
}
