@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.components.DemoItem
import com.safonov.yamatv14.ui.components.DemoRow
import com.safonov.yamatv14.ui.components.DemoRowData
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.history.HistoryScreen
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.search.SearchScreen
import com.safonov.yamatv14.ui.theme.Yam

private fun sectionRows(section: AppSection): List<DemoRowData> = emptyList()

private fun demoItems(label: String, count: Int): List<DemoItem> {
    val ids = listOf("first") + (2..count).map { "i$it" }
    return ids.mapIndexed { index, id -> DemoItem(id, "$label ${index + 1}", "Демо") }
}

@Composable
fun SectionScreen(
    section: AppSection,
    coordinator: FocusCoordinator,
    account: AuthAccount?,
    accountError: String?,
    onLogout: () -> Unit,
    accounts: List<AuthAccount> = listOfNotNull(account),
    onSelectAccount: (Long) -> Unit = {},
    onAddAccount: () -> Unit = {},
    onOpenSearchTrack: (Track, List<Track>, String) -> Unit = { _, _, _ -> },
    onOpenHistoryTrack: (Track, List<Track>, String) -> Unit = { _, _, _ -> },
    onOpenGenreFlow: (List<Track>, String, String) -> Unit = { _, _, _ -> },
    overlayOpen: Boolean = false,
    settingsResetSignal: Int = 0
) {
    when (section) {
        AppSection.SEARCH -> SearchScreen(
            coordinator = coordinator,
            onTrackClick = onOpenSearchTrack,
            backEnabled = !overlayOpen
        )
        AppSection.HISTORY -> HistoryScreen(
            coordinator = coordinator,
            uid = account?.uid ?: 0L,
            onTrackClick = onOpenHistoryTrack
        )
        AppSection.GENRES -> GenresScreen(
            coordinator = coordinator,
            onGenreStarted = onOpenGenreFlow
        )
        AppSection.EQUALIZER -> EqualizerScreen(coordinator = coordinator)
        AppSection.SETTINGS -> SettingsScreen(
            coordinator = coordinator,
            account = account,
            accounts = accounts,
            accountError = accountError,
            onLogout = onLogout,
            onSelectAccount = onSelectAccount,
            onAddAccount = onAddAccount,
            resetSignal = settingsResetSignal
        )
        else -> RowsScreen(section, coordinator)
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(Modifier.padding(horizontal = RowPadding)) {
        Text(
            text = title,
            color = Yam.TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = subtitle,
            color = Yam.TextSecondary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun RowsScreen(section: AppSection, coordinator: FocusCoordinator) {
    val slot = "content:${section.id}"
    val rows = remember(section) { sectionRows(section) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            SectionHeader(section.label, "Демо-раздел: проверка навигации и фокуса")
        }
        items(rows, key = { it.id }) { row ->
            DemoRow(
                title = row.title,
                items = row.items,
                rowKey = section.id,
                slot = slot,
                coordinator = coordinator
            )
        }
    }
}
