package com.safonov.yamatv14.data.trends

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendsParserTest {

    private val skeleton = """
        {
          "id": "mobile_popular",
          "title": "Тренды",
          "blocks": [
            {
              "id": "TABS_BLOCK",
              "type": "TABS",
              "data": {
                "tabs": [
                  {
                    "id": "mobile_popular_tab",
                    "title": "Тренды",
                    "blocks": [
                      {"id": "mixes", "type": "MIXES", "data": {"title": "Подборки", "source": {"uri": "/landing/block/mixes"}}},
                      {"id": "raspakovka_result", "type": "SPECIAL", "data": {"source": {"uri": "/landing/block/special/raspakovka_result"}}},
                      {"id": "ALL_albums_with_videoshots", "type": "EDITORIAL_COMPILATION", "data": {"title": "Альбомы с видеошотами", "source": {"uri": "/landing/block/editorial/compilation/ALL_albums_with_videoshots"}}},
                      {"id": "ConcertsTop_mobile", "type": "CONCERTS_TOP", "data": {"title": "Топ концертов", "source": {"uri": "/concerts/landing/top"}}},
                      {"id": "editors_playlists", "type": "EDITORIAL_COMPILATION", "data": {"title": "Редакция лайкает", "description": "Новинки", "source": {"uri": "/landing/block/editorial/compilation/editors_playlists"}}}
                    ]
                  }
                ],
                "selectedTabIndex": 0
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun skeleton_flattensTabs_skipsTitleless_andExcludesConcertAndVideoshotsBlocks() {
        val blocks = parseTrendsSkeleton(skeleton)
        assertEquals(listOf("mixes", "editors_playlists"), blocks.map { it.id })
        val mixes = blocks.first()
        assertEquals("MIXES", mixes.type)
        assertEquals("Подборки", mixes.title)
        assertEquals("/landing/block/mixes", mixes.sourceUri)
        val editors = blocks.last()
        assertEquals("Редакция лайкает", editors.title)
        assertEquals("Новинки", editors.description)
        assertEquals("/landing/block/editorial/compilation/editors_playlists", editors.sourceUri)
    }

    @Test
    fun isExcludedTrendsBlock_excludesOnlyConcertTopAndVideoshots() {
        assertTrue(isExcludedTrendsBlock(TrendsBlock("ConcertsTop_mobile", "CONCERTS_TOP", "Топ концертов")))
        assertTrue(isExcludedTrendsBlock(TrendsBlock("ALL_albums_with_videoshots", "EDITORIAL_COMPILATION", "Альбомы с видеошотами")))
        assertEquals(false, isExcludedTrendsBlock(TrendsBlock("editors_playlists", "EDITORIAL_COMPILATION", "Редакция лайкает")))
    }

    @Test
    fun items_parsesPlaylistCard() {
        val body = """
            {"items":[{"type":"liked_playlist_item","data":{"playlist":{"uid":653503978,"kind":1714,"title":"Плейлист Нади","cover":{"uri":"avatars.yandex.net/get-music-user-playlist/11407514/653503978.1714.52369/%%?1786444252369"},"trackCount":12},"likesCount":1620}}]}
        """.trimIndent()
        val items = parseTrendsItems(body)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals(TrendsItemKind.PLAYLIST, item.kind)
        assertEquals("playlist:653503978:1714", item.id)
        assertEquals("Плейлист Нади", item.title)
        assertEquals("12 треков", item.subtitle)
        assertEquals(653503978L, item.ownerUid)
        assertEquals(1714, item.playlistKind)
        assertEquals(
            "https://avatars.yandex.net/get-music-user-playlist/11407514/653503978.1714.52369/600x600?1786444252369",
            item.coverUri
        )
    }

    @Test
    fun items_parsesArtistCard() {
        val body = """
            {"items":[{"type":"artist_item","data":{"artist":{"id":23147165,"name":"onda andar","cover":{"uri":"avatars.yandex.net/get-music-content/15682289/deb891c6.p.23147165/%%"}}}}]}
        """.trimIndent()
        val items = parseTrendsItems(body)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals(TrendsItemKind.ARTIST, item.kind)
        assertEquals("artist:23147165", item.id)
        assertEquals("onda andar", item.title)
        assertEquals("Исполнитель", item.subtitle)
    }

    @Test
    fun items_parsesMixCard() {
        val body = """
            {"items":[{"type":"mix","data":{"id":"spring","title":"Весенняя","covers":["avatars.yandex.net/get-music-misc/49997/mixes.covers.opPKqEiaeD5Q5x2w4O/%%"]}}]}
        """.trimIndent()
        val items = parseTrendsItems(body)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals(TrendsItemKind.MIX, item.kind)
        assertEquals("mix:spring", item.id)
        assertEquals("Весенняя", item.title)
        assertEquals("Подборка", item.subtitle)
    }

    @Test
    fun items_ignoresUnknownItemTypes() {
        val body = """
            {"items":[{"type":"banner_item","data":{"title":"Что-то"}},{"type":"liked_playlist_item","data":{"playlist":{"uid":1,"kind":2,"title":"Ок"}}}]}
        """.trimIndent()
        val items = parseTrendsItems(body)
        assertEquals(1, items.size)
        assertEquals("Ок", items.first().title)
    }

    @Test
    fun items_parsesPlaylistItemFromEntitiesEndpoint() {
        val body = """
            {"items":[{"type":"playlist_item","data":{"playlist":{"uid":106946022,"kind":1019,"title":"От Санта-Клауса","cover":{"uri":"avatars.yandex.net/get-music-user-playlist/11418140/106946022.1019.10749/%%?1796377310749"}},"trailer":{"available":true}}}]}
        """.trimIndent()
        val items = parseTrendsItems(body)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals(TrendsItemKind.PLAYLIST, item.kind)
        assertEquals("playlist:106946022:1019", item.id)
        assertEquals("От Санта-Клауса", item.title)
        assertEquals(106946022L, item.ownerUid)
        assertEquals(1019, item.playlistKind)
    }

    @Test
    fun items_parsesMixCardWithDeeplink() {
        val body = """
            {"items":[{"type":"mix","data":{"id":"spring","title":"Весенняя","action":{"weblink":"/tag/spring","deeplink":"yandexmusic://tag/spring"},"covers":["avatars.yandex.net/get-music-misc/49997/mixes.covers.opPKqEiaeD5Q5x2w4O/%%"]}}]}
        """.trimIndent()
        val item = parseTrendsItems(body).single()
        assertEquals(TrendsItemKind.MIX, item.kind)
        assertEquals("yandexmusic://tag/spring", item.deeplink)
    }

    @Test
    fun items_parsesMixCardItemWithObjectCovers() {
        val body = """
            {"items":[{"type":"mix_card_item","data":{"id":"newyear","title":"Новый год","action":{"weblink":"/tag/newyear","deeplink":"yandexmusic://tag/newyear"},"covers":[{"uri":"avatars.yandex.net/get-music-misc/2413828/mixes.covers.fli5YnKIo3vsVYhFYM/%%","color":"#276e9c"}]}}]}
        """.trimIndent()
        val item = parseTrendsItems(body).single()
        assertEquals(TrendsItemKind.MIX, item.kind)
        assertEquals("mix:newyear", item.id)
        assertEquals("Новый год", item.title)
        assertEquals("yandexmusic://tag/newyear", item.deeplink)
        assertEquals(
            "https://avatars.yandex.net/get-music-misc/2413828/mixes.covers.fli5YnKIo3vsVYhFYM/600x600",
            item.coverUri
        )
    }

    @Test
    fun items_parsesResultWrappedBlockAndTrackCountFromData() {
        val body = """
            {"invocationInfo":{},"result":{"items":[{"type":"liked_playlist_item","data":{"playlist":{"uid":139954184,"kind":1580,"title":"Генеральная весенняя уборка","cover":{"uri":"music-avatars.music.yandex.net/get-music-user-playlist/11300361/139954184.1580.37573/%%"}},"likesCount":69517,"trackCount":127}}]}}
        """.trimIndent()
        val item = parseTrendsItems(body).single()
        assertEquals(TrendsItemKind.PLAYLIST, item.kind)
        assertEquals("playlist:139954184:1580", item.id)
        assertEquals("Генеральная весенняя уборка", item.title)
        assertEquals("127 треков", item.subtitle)
    }

    @Test
    fun mixLink_routesByDeeplink() {
        assertEquals(
            TrendsMixLink.Skeleton("music_moods", fallbackTag = "moods"),
            parseTrendsMixLink("yandexmusic://metatags/moods")
        )
        assertEquals(TrendsMixLink.Tag("spring"), parseTrendsMixLink("yandexmusic://tag/spring"))
        assertEquals(
            TrendsMixLink.Promo("5f5f63dacbeb9a3e919dda3f"),
            parseTrendsMixLink("yandexmusic://post/5f5f63dacbeb9a3e919dda3f")
        )
        assertEquals(TrendsMixLink.Skeleton("music_moods"), parseTrendsMixLink("/landing/music_moods"))
        assertEquals(TrendsMixLink.Unsupported, parseTrendsMixLink(""))
        assertEquals(TrendsMixLink.Unsupported, parseTrendsMixLink("yandexmusic://unknown/x"))
    }

    @Test
    fun promo_parsesAlbumsFromFeedPromotion() {
        val body = """
            {"result":{"promoId":"5f5f63dacbeb9a3e919dda3f","title":"Альбомы с эксклюзивными комментариями","heading":"Подборка альбомов","albums":[{"id":45137508,"title":"Попкорн","year":2026,"coverUri":"avatars.yandex.net/get-music-content/16154377/086c9216.a.45137508-2/%%","artists":[{"name":"Антон Завьялов"}]}],"tags":[]}}
        """.trimIndent()
        val block = parseTrendsPromo(body) ?: error("block is null")
        assertEquals("promo_5f5f63dacbeb9a3e919dda3f", block.id)
        assertEquals("Подборка альбомов", block.title)
        val item = block.items.single()
        assertEquals(TrendsItemKind.ALBUM, item.kind)
        assertEquals("album:45137508", item.id)
        assertEquals("Антон Завьялов · 2026", item.subtitle)
    }

    @Test
    fun promo_unwrapsAlbumWrappersFromAuthorizedResponse() {
        val body = """
            {"result":{"promoId":"5f5f63dacbeb9a3e919dda3f","heading":"Подборка альбомов","albums":[{"album":{"id":45137508,"title":"Попкорн","year":2026,"coverUri":"avatars.yandex.net/get-music-content/16154377/086c9216.a.45137508-2/%%","artists":[{"name":"Антон Завьялов"}]}}]}}
        """.trimIndent()
        val block = parseTrendsPromo(body) ?: error("block is null")
        val item = block.items.single()
        assertEquals(TrendsItemKind.ALBUM, item.kind)
        assertEquals("album:45137508", item.id)
        assertEquals("Попкорн", item.title)
        assertEquals("Антон Завьялов · 2026", item.subtitle)
    }
}
