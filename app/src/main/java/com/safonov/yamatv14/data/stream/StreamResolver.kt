package com.safonov.yamatv14.data.stream

import com.safonov.yamatv14.data.api.NetworkClient
import com.safonov.yamatv14.data.api.StreamVariant
import com.safonov.yamatv14.data.api.YandexApi
import com.safonov.yamatv14.data.settings.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Превращает id трека в воспроизводимый URL: `download-info` -> XML-дескриптор
 * (`host`, `path`, `ts`, `s`) -> `md5(salt + path без ведущего "/" + s)`,
 * ссылка `/get-{codec}/{hash}/{ts}{path}`. Ссылки кэшируются в памяти на [URL_TTL_MS]
 * отдельно для каждого качества ([AudioQuality]).
 */
class StreamResolver(
    private val api: YandexApi,
    private val tokenProvider: () -> String?,
    private val network: NetworkClient = NetworkClient(),
    private val qualityProvider: () -> AudioQuality = { AudioQuality.AUTO }
) {
    // Качество передаётся и через URI трека (см. PlaybackService), поэтому
    // один и тот же резолвер корректно работает при смене настройки.
    private data class Cached(val url: String, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun resolve(trackId: String, quality: AudioQuality = qualityProvider()): String =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val key = "$trackId:${quality.wire}"
            cache[key]?.takeIf { it.expiresAt > now }?.let { return@withContext it.url }

            val token = tokenProvider() ?: throw IOException("Нет токена авторизации")
            val variants = api.downloadInfo(token, trackId)
            val variant = chooseStreamVariant(variants, quality)
                ?: throw IOException("Для трека нет доступного потока")
            val xml = fetchXml(variant.downloadInfoUrl)
            val url = buildStreamUrl(xml, variant.codec)
                ?: throw IOException("Не удалось построить ссылку на поток")

            cache[key] = Cached(url, now + URL_TTL_MS)
            url
        }

    fun resolveBlocking(trackId: String, quality: AudioQuality = qualityProvider()): String =
        runBlocking(Dispatchers.IO) { resolve(trackId, quality) }

    /** Сбрасывает кэш ссылок (например, при смене настроек качества). */
    fun invalidate() {
        cache.clear()
    }

    private suspend fun fetchXml(url: String): String =
        network.execute(network.newRequest(url, token = null).get().build())

    companion object {
        const val SALT = "XGRlBW9FXlekgbPrRHuSiA"
        const val URL_TTL_MS = 5 * 60 * 1000L
        private val SUPPORTED_CODECS = setOf("aac", "mp3")

        /**
         * Выбирает не-preview вариант aac/mp3 по качеству: Авто — максимальный битрейт
         * (при равенстве — aac); Высокое/Стандарт/Эконом — максимальный битрейт не выше
         * 320/192/96 кбит/с, а если таких нет — самый лёгкий вариант из доступных.
         */
        fun chooseStreamVariant(
            variants: List<StreamVariant>,
            quality: AudioQuality = AudioQuality.AUTO
        ): StreamVariant? {
            val playable = variants.filter {
                !it.preview && it.codec.lowercase() in SUPPORTED_CODECS
            }
            val pool = playable.ifEmpty {
                variants.filter { !it.preview }.ifEmpty { variants }
            }
            if (pool.isEmpty()) return null
            if (quality == AudioQuality.AUTO) {
                return pool.sortedWith(preferHighBitrate()).first()
            }
            val ceiling = when (quality) {
                AudioQuality.HIGH -> 320
                AudioQuality.STANDARD -> 192
                AudioQuality.ECONOMY -> 96
                AudioQuality.AUTO -> Int.MAX_VALUE
            }
            val within = pool.filter { it.bitrateKbps in 1..ceiling }
            return if (within.isNotEmpty()) {
                within.sortedWith(preferHighBitrate()).first()
            } else {
                pool.sortedWith(preferLowBitrate()).first()
            }
        }

        private fun preferHighBitrate() =
            compareByDescending<StreamVariant> { it.bitrateKbps }
                .thenBy { if (it.codec.equals("aac", ignoreCase = true)) 0 else 1 }

        private fun preferLowBitrate() =
            compareBy<StreamVariant> { if (it.bitrateKbps > 0) it.bitrateKbps else Int.MAX_VALUE }
                .thenBy { if (it.codec.equals("aac", ignoreCase = true)) 0 else 1 }

        /** Строит ссылку на поток из XML download-info; null, если не хватает тегов. */
        fun buildStreamUrl(xml: String, codec: String): String? {
            val host = xmlTag(xml, "host") ?: return null
            val path = xmlTag(xml, "path") ?: return null
            val ts = xmlTag(xml, "ts") ?: return null
            val salt = xmlTag(xml, "s") ?: return null
            val hash = md5(SALT + path.removePrefix("/") + salt)
            val base = if (host.startsWith("http")) host else "https://$host"
            return "$base/get-${codec.lowercase()}/$hash/$ts$path"
        }

        internal fun xmlTag(xml: String, name: String): String? =
            Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
                .find(xml)
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        internal fun md5(input: String): String =
            MessageDigest.getInstance("MD5")
                .digest(input.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
