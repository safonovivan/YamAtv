package com.safonov.yamatv14.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.graphics.vector.ImageVector

enum class AppSection(
    val id: String,
    val label: String,
    val firstFocusKey: String,
    val icon: ImageVector,
    val inSidebar: Boolean = true
) {
    HOME("home", "Главная", "home:wave", Icons.Rounded.Home),
    TRENDS("trends", "Тренды", "trends:first", Icons.Rounded.TrendingUp),
    SEARCH("search", "Поиск", "search:input", Icons.Rounded.Search),
    HISTORY("history", "История", "history:first", Icons.Rounded.History),
    PLAYER("player", "Плеер", "player:playPause", Icons.Rounded.PlayCircle),
    EQUALIZER("equalizer", "Эквалайзер", "equalizer:first", Icons.Rounded.Tune),
    SETTINGS("settings", "Настройки", "settings:logout", Icons.Rounded.Settings),
    GENRES("genres", "Жанры", "genres:first", Icons.Rounded.GridView, inSidebar = false)
}
