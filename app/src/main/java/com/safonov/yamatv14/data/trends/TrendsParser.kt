package com.safonov.yamatv14.data.trends

import com.safonov.yamatv14.data.model.Track
import org.json.JSONArray
import org.json.JSONObject

/** Лента экрана «Тренды» (блок скелетона `/landing/skeleton/mobile_popular`). */
data class TrendsBlock(
    val id: String,
    val type: String,
    val title: String,
    val description: String? = null,
    val sourceUri: String? = null,
    val items: List<TrendsItem> = emptyList()
)

enum class TrendsItemKind { PLAYLIST, ALBUM, ARTIST, MIX, TRACK }

/** Карточка внутри ленты «Трендов». */
data class TrendsItem(
    val id: String,
    val kind: TrendsItemKind,
    val title: String,
    val subtitle: String = "",
    val coverUri: String? = null,
    val ownerUid: Long = 0L,
    val playlistKind: Int = 0,
    val albumId: String = "",
    val track: Track? = null,
    /** `action.deeplink` карточки-подборки (MIX): `yandexmusic://metatags/...`, `tag/...`, `post/...`. */
    val deeplink: String = ""
)

/** Блок экрана подборки (микса): полоса карточек с заголовком. */
data class TrendsMixBlock(
    val id: String,
    val title: String,
    val items: List<TrendsItem> = emptyList(),
    /** `source.uri` блока скелетона (для полного списка по `?count=`); у промо-поста null. */
    val sourceUri: String? = null
)

/** Куда ведёт карточка-подборка (`action.deeplink`). */
sealed class TrendsMixLink {
    /** Скелетон `/landing/skeleton/{id}`; [fallbackTag] — блок метатега, если скелетона нет. */
    data class Skeleton(val id: String, val fallbackTag: String? = null) : TrendsMixLink()

    /** Тег: сначала скелетон `tag_{id}`, иначе `/landing-blocks/metatags/{id}/playlists`. */
    data class Tag(val id: String) : TrendsMixLink()

    /** Редакционный пост: `GET /feed/promotions/{id}`. */
    data class Promo(val id: String) : TrendsMixLink()

    object Unsupported : TrendsMixLink()
}

internal const val TRENDS_SKELETON_PATH = "/landing/skeleton/mobile_popular"
internal const val TRENDS_EXCLUDED_TYPE = "CONCERTS_TOP"
internal const val TRENDS_EXCLUDED_ID = "ALL_albums_with_videoshots"
internal const val TRENDS_TYPE_MIXES = "MIXES"
internal const val TRENDS_TYPE_SKELETON_MIX_METATAG_PREFIX = "music_"
/** Сколько элементов запрашивать для полного списка полосы подборки (`?count=`; без него — превью из 8). */
internal const val TRENDS_MIX_BLOCK_ALL_COUNT = 100
/** «Подборки музыки» вкладки «Тренды» лендинга `main`: `/landing/block/mixes/mixes_music`. */
internal const val TRENDS_MIXES_MUSIC_PATH = "/landing/block/mixes/mixes_music"

/**
 * Разбор `action.deeplink` карточки-подборки:
 * `yandexmusic://metatags/moods` → скелетон `music_moods`,
 * `yandexmusic://tag/spring` → тег `spring`, `yandexmusic://post/{id}` → промо-пост.
 */
internal fun parseTrendsMixLink(deeplink: String): TrendsMixLink {
    val raw = deeplink.trim()
    if (raw.isEmpty()) return TrendsMixLink.Unsupported
    var path = if (raw.contains("://")) raw.substringAfter("://") else raw
    path = path.trim('/')
    // Веб-ссылка с хостом (`music.yandex.ru/tag/spring`) — отбрасываем домен.
    if (path.substringBefore('/').contains('.')) {
        path = path.substringAfter('/', "")
    }
    val parts = path.split('/').filter { it.isNotBlank() }
    if (parts.isEmpty()) return TrendsMixLink.Unsupported
    return when (parts[0]) {
        "metatags" -> parts.getOrNull(1)?.let { name ->
            TrendsMixLink.Skeleton("$TRENDS_TYPE_SKELETON_MIX_METATAG_PREFIX$name", fallbackTag = name)
        } ?: TrendsMixLink.Unsupported
        "tag" -> parts.getOrNull(1)?.let { TrendsMixLink.Tag(it) } ?: TrendsMixLink.Unsupported
        "post" -> parts.getOrNull(1)?.let { TrendsMixLink.Promo(it) } ?: TrendsMixLink.Unsupported
        "landing" -> parts.getOrNull(1)?.let { TrendsMixLink.Skeleton(it) } ?: TrendsMixLink.Unsupported
        else -> TrendsMixLink.Unsupported
    }
}

/** Исключённые ленты «Трендов»: «Топ концертов» и «Альбомы с видеошотами». */
internal fun isExcludedTrendsBlock(block: TrendsBlock): Boolean =
    block.type == TRENDS_EXCLUDED_TYPE || block.id == TRENDS_EXCLUDED_ID

/**
 * Разбор скелетона «Трендов»: TABS → вкладки → ленты.
 * Служебные блоки без заголовка (SPECIAL, DYNAMIC_BANNER) пропускаются,
 * исключённые ленты отбрасываются.
 */
internal fun parseTrendsSkeleton(body: String): List<TrendsBlock> {
    val root = JSONObject(body)
    val result = mutableListOf<TrendsBlock>()
    root.optJSONArray("blocks")?.objects()?.forEach { collectTrendBlocks(it, result) }
    return result.filterNot(::isExcludedTrendsBlock)
}

private fun collectTrendBlocks(block: JSONObject, out: MutableList<TrendsBlock>) {
    val type = block.optString("type")
    val data = block.optJSONObject("data")
    if (type == "TABS") {
        data?.optJSONArray("tabs")?.objects()?.forEach { tab ->
            tab.optJSONArray("blocks")?.objects()?.forEach { collectTrendBlocks(it, out) }
        }
        return
    }
    val id = block.optString("id")
    val title = data?.optString("title")?.trim().orEmpty()
    if (id.isBlank() || title.isEmpty()) return
    out += TrendsBlock(
        id = id,
        type = type,
        title = title,
        description = data?.optString("description")?.trim()?.takeIf { it.isNotBlank() },
        sourceUri = data?.optJSONObject("source")?.optString("uri")?.takeIf { it.isNotBlank() }
    )
}

/** Разбор содержимого ленты: `{items:[{type,data}]}` или `{result:{items:[...]}}` → карточки. */
internal fun parseTrendsItems(body: String): List<TrendsItem> {
    val root = JSONObject(body)
    val items = root.optJSONArray("items")
        ?: root.optJSONObject("result")?.optJSONArray("items")
        ?: return emptyList()
    return items.objects().mapNotNull(::parseTrendsItem)
}

/** Разбор редакционного поста (`GET /feed/promotions/{id}`): альбомы/плейлисты/исполнители. */
internal fun parseTrendsPromo(body: String): TrendsMixBlock? {
    val result = JSONObject(body).optJSONObject("result") ?: return null
    val promoId = result.optString("promoId").trim()
    val heading = result.optString("heading").trim()
    val title = heading.ifEmpty { result.optString("title").trim() }
    val items = mutableListOf<TrendsItem>()
    // У авторизованного запроса элементы массива бывают обёрнуты: {"album": {...}}, {"playlist": {...}}.
    result.optJSONArray("albums")?.objects()?.forEach { raw ->
        parseAlbumObject(raw.optJSONObject("album") ?: raw)?.let { items += it }
    }
    result.optJSONArray("playlists")?.objects()?.forEach { playlist ->
        parsePlaylistObject(playlist.optJSONObject("playlist") ?: playlist)?.let { items += it }
    }
    result.optJSONArray("artists")?.objects()?.forEach { artist ->
        parseArtistObject(artist.optJSONObject("artist") ?: artist)?.let { items += it }
    }
    return TrendsMixBlock(
        id = "promo_${promoId.ifBlank { title }}",
        title = title.ifEmpty { "Подборка" },
        items = items
    )
}

private fun parseTrendsItem(obj: JSONObject): TrendsItem? {
    val type = obj.optString("type").lowercase()
    val data = obj.optJSONObject("data") ?: return null
    return when {
        type.contains("playlist") -> parsePlaylistCard(data)
        type.contains("artist") -> parseArtistCard(data)
        type == "mix" || type == "mix_card_item" -> parseMixCard(data)
        type.contains("album") -> parseAlbumCard(data)
        type.contains("track") -> parseTrackCard(data)
        else -> null
    }
}

private fun parsePlaylistCard(data: JSONObject): TrendsItem? {
    val playlist = data.optJSONObject("playlist") ?: return null
    return parsePlaylistObject(playlist, extraTrackCount = data.optInt("trackCount", 0))
}

private fun parsePlaylistObject(playlist: JSONObject, extraTrackCount: Int = 0): TrendsItem? {
    val title = playlist.optString("title").trim().takeIf { it.isNotEmpty() } ?: return null
    val uid = playlist.optLong("uid", 0L).takeIf { it > 0L }
        ?: playlist.optJSONObject("owner")?.optLong("uid", 0L)
        ?: 0L
    val kind = playlist.optInt("kind", 0)
    if (uid <= 0L || kind <= 0) return null
    val cover = playlist.optJSONObject("cover")?.optString("uri")
        ?.takeIf { it.isNotBlank() }
        ?: playlist.optString("coverUri").takeIf { it.isNotBlank() }
    val count = playlist.optInt("trackCount", 0).takeIf { it > 0 } ?: extraTrackCount
    return TrendsItem(
        id = "playlist:$uid:$kind",
        kind = TrendsItemKind.PLAYLIST,
        title = title,
        subtitle = tracksCountLabel(count),
        coverUri = coverUrl(cover),
        ownerUid = uid,
        playlistKind = kind
    )
}

private fun parseArtistCard(data: JSONObject): TrendsItem? {
    val artist = data.optJSONObject("artist") ?: return null
    return parseArtistObject(artist)
}

private fun parseArtistObject(artist: JSONObject): TrendsItem? {
    val id = artist.optString("id").takeIf { it.isNotBlank() } ?: return null
    val name = artist.optString("name").trim().takeIf { it.isNotEmpty() } ?: return null
    val cover = artist.optJSONObject("cover")?.optString("uri")
    return TrendsItem(
        id = "artist:$id",
        kind = TrendsItemKind.ARTIST,
        title = name,
        subtitle = "Исполнитель",
        coverUri = coverUrl(cover)
    )
}

private fun parseMixCard(data: JSONObject): TrendsItem? {
    val id = data.optString("id").takeIf { it.isNotBlank() } ?: return null
    val title = data.optString("title").trim().takeIf { it.isNotEmpty() } ?: return null
    // `mix` — covers строками, `mix_card_item` («Подборки музыки») — объектами `{uri,color}`.
    val covers = data.optJSONArray("covers")
    val firstCover = covers?.opt(0)
    val cover = when (firstCover) {
        is JSONObject -> firstCover.optString("uri").takeIf { it.isNotBlank() }
        is String -> firstCover.takeIf { it.isNotBlank() }
        else -> null
    }
    val action = data.optJSONObject("action")
    val deeplink = action?.optString("deeplink")?.takeIf { it.isNotBlank() }
        ?: action?.optString("weblink")?.takeIf { it.isNotBlank() }
        ?: ""
    return TrendsItem(
        id = "mix:$id",
        kind = TrendsItemKind.MIX,
        title = title,
        subtitle = "Подборка",
        coverUri = coverUrl(cover),
        deeplink = deeplink
    )
}

private fun parseAlbumCard(data: JSONObject): TrendsItem? {
    val album = data.optJSONObject("album") ?: return null
    return parseAlbumObject(album)
}

private fun parseAlbumObject(album: JSONObject): TrendsItem? {
    val id = album.optString("id").takeIf { it.isNotBlank() } ?: return null
    val title = album.optString("title").trim().takeIf { it.isNotEmpty() } ?: return null
    val artist = album.optJSONArray("artists")?.objects()
        ?.mapNotNull { it.optString("name").takeIf { name -> name.isNotBlank() } }
        ?.joinToString(", ").orEmpty()
    val year = album.optInt("year", 0)
    val subtitle = listOf(artist, if (year > 0) year.toString() else "")
        .filter { it.isNotBlank() }
        .joinToString(" · ")
        .ifBlank { "Альбом" }
    val cover = album.optString("coverUri").takeIf { it.isNotBlank() }
        ?: album.optJSONObject("cover")?.optString("uri")
    return TrendsItem(
        id = "album:$id",
        kind = TrendsItemKind.ALBUM,
        title = title,
        subtitle = subtitle,
        coverUri = coverUrl(cover),
        albumId = id
    )
}

private fun parseTrackCard(data: JSONObject): TrendsItem? {
    val trackObj = data.optJSONObject("track") ?: data
    val id = trackObj.optString("id").takeIf { it.isNotBlank() } ?: return null
    val title = trackObj.optString("title").trim().takeIf { it.isNotEmpty() } ?: return null
    val artist = trackObj.optJSONArray("artists")?.objects()
        ?.mapNotNull { it.optString("name").takeIf { name -> name.isNotBlank() } }
        ?.joinToString(", ").orEmpty()
    val albumObj = trackObj.optJSONArray("albums")?.objects()?.firstOrNull()
    val cover = trackObj.optString("coverUri").takeIf { it.isNotBlank() }
        ?: albumObj?.optString("coverUri")?.takeIf { it.isNotBlank() }
        ?: albumObj?.optJSONObject("cover")?.optString("uri")
    val track = Track(
        id = id,
        title = title,
        artist = artist.ifBlank { "Неизвестный исполнитель" },
        durationMs = trackObj.optLong("durationMs", 0L),
        coverUri = coverUrl(cover)
    )
    return TrendsItem(
        id = "track:$id",
        kind = TrendsItemKind.TRACK,
        title = track.title,
        subtitle = track.artist,
        coverUri = track.coverUri,
        track = track
    )
}

private fun tracksCountLabel(count: Int): String {
    if (count <= 0) return ""
    val mod10 = count % 10
    val mod100 = count % 100
    val word = when {
        mod10 == 1 && mod100 != 11 -> "трек"
        mod10 in 2..4 && mod100 !in 12..14 -> "трека"
        else -> "треков"
    }
    return "$count $word"
}

private fun coverUrl(uri: String?): String? {
    val value = uri?.takeIf { it.isNotBlank() && it != "null" } ?: return null
    val sized = value.replace("%%", "600x600")
    return if (sized.startsWith("http")) sized else "https://$sized"
}

private fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }
