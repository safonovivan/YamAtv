package com.safonov.yamatv14.data.lyrics

import java.net.URLEncoder
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Ключ подписи запроса текстов из Android-приложения Яндекс Музыки (подтверждён по dex). */
internal const val LYRICS_SIGN_KEY = "p93jhgh689SBReK6ghtw62"

/** Подпись запроса текстов (P14-01): Base64(HMAC-SHA256(ключ, "{trackId}{timeStamp}")). */
internal fun lyricsSign(trackId: String, timeStampSec: Long): String {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(LYRICS_SIGN_KEY.toByteArray(Charsets.UTF_8), "HmacSHA256"))
    val digest = mac.doFinal((trackId + timeStampSec).toByteArray(Charsets.UTF_8))
    return Base64.getEncoder().encodeToString(digest)
}

/** Путь запроса синхронного текста трека: LRC, длительность трека, метка времени и подпись. */
internal fun lyricsPath(trackId: String, durationMs: Long, timeStampSec: Long): String {
    val sign = URLEncoder.encode(lyricsSign(trackId, timeStampSec), "UTF-8")
    return "/tracks/$trackId/lyrics?format=LRC&durationMs=${durationMs.coerceAtLeast(0L)}" +
        "&timeStamp=$timeStampSec&sign=$sign"
}
