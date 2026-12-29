package com.safonov.yamatv14.ui.navigation

import com.safonov.yamatv14.data.auth.AuthAccount
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsEntryTest {

    private fun account(uid: Long) = AuthAccount(
        uid = uid,
        login = "user$uid",
        hasPlus = false,
        plusKnown = true
    )

    @Test
    fun settingsEntry_opensFromFirstAccountCircle() {
        val accounts = listOf(account(101), account(202))
        assertEquals("settings:account:101", AppSection.SETTINGS.entryFocusKey(accounts))
    }

    @Test
    fun settingsEntry_withoutAccounts_fallsBackToAddButton() {
        assertEquals("settings:account:add", AppSection.SETTINGS.entryFocusKey(emptyList()))
    }

    @Test
    fun otherSections_keepFirstFocusKey() {
        assertEquals("home:wave", AppSection.HOME.entryFocusKey(listOf(account(101))))
        assertEquals("trends:first", AppSection.TRENDS.entryFocusKey(emptyList()))
        assertEquals("search:input", AppSection.SEARCH.entryFocusKey(listOf(account(101))))
    }
}
