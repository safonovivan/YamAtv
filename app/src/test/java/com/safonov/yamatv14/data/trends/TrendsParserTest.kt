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
}
