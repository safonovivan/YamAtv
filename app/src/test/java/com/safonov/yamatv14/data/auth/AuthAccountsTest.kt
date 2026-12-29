package com.safonov.yamatv14.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthAccountsTest {

    private fun account(
        uid: Long,
        login: String,
        avatarUrl: String? = null
    ) = AuthAccount(uid, login, hasPlus = true, plusKnown = true, avatarUrl = avatarUrl)

    @Test
    fun encodeDecode_roundTripWithTokensAndAvatar() {
        val original = listOf(
            StoredAuthAccount("token-1", account(1, "first", "https://avatars.yandex.net/get-yapic/1/islands-200")),
            StoredAuthAccount("token-2", account(2, "second"))
        )
        val decoded = decodeStoredAccounts(encodeStoredAccounts(original))
        assertEquals(original, decoded)
    }

    @Test
    fun decodeStoredAccounts_skipsInvalidAndDuplicateUid() {
        val json = """
            [
              {"token":"t1","uid":1,"login":"a"},
              {"token":"","uid":2,"login":"b"},
              {"token":"t3","uid":0,"login":"c"},
              {"token":"t4","uid":1,"login":"dup"},
              {"token":"t5","uid":3,"login":"ok"}
            ]
        """.trimIndent()
        val decoded = decodeStoredAccounts(json)
        assertEquals(listOf(1L, 3L), decoded.map { it.account.uid })
        assertEquals("t5", decoded[1].token)
        assertTrue(decodeStoredAccounts(null).isEmpty())
        assertTrue(decodeStoredAccounts("not json").isEmpty())
    }

    @Test
    fun addOrUpdate_addsUpToLimitAndReplacesExisting() {
        val a1 = StoredAuthAccount("t1", account(1, "a"))
        val a2 = StoredAuthAccount("t2", account(2, "b"))
        val a3 = StoredAuthAccount("t3", account(3, "c"))

        val two = addOrUpdateStoredAccount(listOf(a1, a2), "t3", account(3, "c"))
        assertEquals(3, two?.size)

        val full = listOf(a1, a2, a3)
        assertNull(addOrUpdateStoredAccount(full, "t4", account(4, "d")))

        val updated = addOrUpdateStoredAccount(full, "new-token", account(2, "b-new", "https://a"))
        assertEquals(3, updated?.size)
        assertEquals("new-token", updated?.get(1)?.token)
        assertEquals("b-new", updated?.get(1)?.account?.login)
        assertEquals("https://a", updated?.get(1)?.account?.avatarUrl)

        assertNull(addOrUpdateStoredAccount(emptyList(), " ", account(1, "a")))
        assertNull(addOrUpdateStoredAccount(emptyList(), "t", account(0, "a")))
    }

    @Test
    fun removeAndResolveActive_picksFirstRemaining() {
        val accounts = listOf(
            StoredAuthAccount("t1", account(1, "a")),
            StoredAuthAccount("t2", account(2, "b")),
            StoredAuthAccount("t3", account(3, "c"))
        )
        val withoutActive = removeStoredAccount(accounts, 2)
        assertEquals(listOf(1L, 3L), withoutActive.map { it.account.uid })

        assertNull(resolveActiveUid(emptyList(), 2))
        assertEquals(1L, resolveActiveUid(withoutActive, 2))
        assertEquals(3L, resolveActiveUid(withoutActive, 3))
        assertEquals(1L, resolveActiveUid(withoutActive, null))
    }

    @Test
    fun authState_activeAccountFallsBackToFirst() {
        val accounts = listOf(account(1, "a"), account(2, "b"))
        assertEquals(2L, AuthState(accounts, activeUid = 2L).activeAccount?.uid)
        assertEquals(1L, AuthState(accounts, activeUid = 99L).activeAccount?.uid)
        assertNull(AuthState(emptyList(), activeUid = null).activeAccount)
        assertEquals(3, MAX_AUTH_ACCOUNTS)
    }
}
