package com.safonov.yamatv14.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountAvatarTest {

    @Test
    fun parseYandexAvatarUrl_buildsFromDefaultAvatarId() {
        val json = """{"login":"tester","default_avatar_id":"12345/abc","is_avatar_empty":false}"""
        assertEquals(
            "https://avatars.yandex.net/get-yapic/12345/abc/islands-200",
            parseYandexAvatarUrl(json)
        )
    }

    @Test
    fun parseYandexAvatarUrl_emptyOrInvalidReturnsNull() {
        assertNull(parseYandexAvatarUrl(null))
        assertNull(parseYandexAvatarUrl("not json"))
        assertNull(parseYandexAvatarUrl("""{"default_avatar_id":"123","is_avatar_empty":true}"""))
        assertNull(parseYandexAvatarUrl("""{"login":"tester"}"""))
    }

    @Test
    fun parseYandexAvatarUrl_fallsBackToAvatarUrl() {
        assertEquals(
            "https://avatars.yandex.net/get-yapic/777/islands-200",
            parseYandexAvatarUrl("""{"avatar_url":"https://avatars.yandex.net/get-yapic/777/islands-200"}""")
        )
        assertNull(parseYandexAvatarUrl("""{"avatar_url":"not-a-url"}"""))
    }
}
