@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.safonov.yamatv14.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

/** Ширина поджата так, чтобы в полосе Главной помещались 4 карточки. */
val SidebarWidth = 160.dp

@Composable
fun Sidebar(
    selected: AppSection,
    coordinator: FocusCoordinator,
    onSelect: (AppSection) -> Unit
) {
    Column(
        modifier = Modifier
            .width(SidebarWidth)
            .fillMaxHeight()
            .background(Yam.Surface.copy(alpha = 0.55f))
            .padding(horizontal = 6.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "YAM",
            color = Yam.Accent,
            fontSize = 24.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(start = 10.dp)
        )
        Text(
            text = "ATV14",
            color = Yam.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 11.dp, bottom = 12.dp)
        )

        AppSection.entries.filter { it.inSidebar }.forEach { section ->
            SidebarItem(
                icon = section.icon,
                label = section.label,
                selected = selected == section,
                onClick = { onSelect(section) },
                modifier = Modifier.focusTarget(
                    key = "sidebar:${section.id}",
                    slot = "sidebar",
                    coordinator = coordinator
                )
            )
        }

        Spacer(Modifier.weight(1f))
        Text(
            text = "Яндекс Музыка\nнеофициальный клиент",
            color = Color(0xFF6D7280),
            fontSize = 10.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}
