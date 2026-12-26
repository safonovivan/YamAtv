package com.safonov.yamatv14.data.stream

import com.safonov.yamatv14.data.api.NetworkClient
import com.safonov.yamatv14.data.api.StreamVariant
import com.safonov.yamatv14.data.api.YandexApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Превращает id трека в воспроизводимый URL: `download-info` -> XML-дескриптор
 * (`host`, `path`, `ts`, `s`) -> `md5(salt + path без ведущего "/" + s)`,
 * ссылка `/get-{codec}/{hash}/{ts}{path}`. Ссылки кэшируются в памяти на [URL_TTL_MS].
 */
class StreamResolver(
    private val api: YandexApi,
    private val tokenProvider: () -> String?,
    private val network: NetworkClient = NetworkClient()
) {
    private data class Cached(val url: String, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun resolve(trackId: String): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache[trackId]?.takeIf { it.expiresAt > now }?.let { return@withContext it.url }

        val token = tokenProvider() ?: throw IOException("Нет токена авторизации")
        val variants = api.downloadInfo(token, trackId)
        val variant = chooseStreamVariant(variants)
            ?: throw IOException("Для трека нет доступного потока")
        val xml = fetchXml(variant.downloadInfoUrl)
        val url = buildStreamUrl(xml, variant.codec)
            ?: throw IOException("Не удалось построить ссылку на поток")

        cache[trackId] = Cached(url, now + URL_TTL_MS)
        url
    }

    fun resolveBlocking(trackId: String): String = runBlocking(Dispatchers.IO) { resolve(trackId) }

    private suspend fun fetchXml(url: String): String =
        network.execute(network.newRequest(url, token = null).get().build())

    companion object {
        const val SALT = "XGRlBW9FXlekgbPrRHuSiA"
        const val URL_TTL_MS = 5 * 60 * 1000L
        private val SUPPORTED_CODECS = setOf("aac", "mp3")

        /** Выбирает не-preview вариант aac/mp3 с максимальным битрейтом (при равенстве — aac). */
        fun chooseStreamVariant(variants: List<StreamVariant>): StreamVariant? {
            val playable = variants.filter {
                !it.preview && it.codec.lowercase() in SUPPORTED_CODECS
            }
            return playable
                .sortedWith(
                    compareByDescending<StreamVariant> { it.bitrateKbps }
                        .thenBy { if (it.codec.equals("aac", ignoreCase = true)) 0 else 1 }
                )
                .firstOrNull()
                ?: variants.firstOrNull { !it.preview }
                ?: variants.firstOrNull()
        }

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
