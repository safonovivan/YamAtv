@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.model.WaveDiversity
import com.safonov.yamatv14.data.model.WaveLanguage
import com.safonov.yamatv14.data.model.WaveMood
import com.safonov.yamatv14.data.model.WaveTuning
import com.safonov.yamatv14.data.rotor.RotorTheme
import com.safonov.yamatv14.data.rotor.pickRandomRotorThemes
import com.safonov.yamatv14.data.settings.RotorSelection
import com.safonov.yamatv14.data.settings.WaveMode
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam

private const val SLOT_WAVE_DIALOG = "overlay:wave"
private const val KEY_APPLY = "wave:apply"

private const val KEY_ROTOR_CLASSIC = "rotor:classic"
private const val KEY_ROTOR_PINNED = "rotor:pinned"
private const val ROTOR_RANDOM_COUNT = 10
private const val ROTOR_CHIP_WIDTH = 390

private fun optionKey(group: String, wire: String): String = "wave:$group:$wire"
private fun rotorRandomKey(index: Int): String = "rotor:r:$index"

/**
 * Диалог «Настройки Волны» (P9-02, P10-06).
 * В режиме «Классика» — разнообразие/настроение/язык + «Применить».
 * В режиме «Ротор» — список тем: «Классика волны» (постоянно), закреплённый чип
 * (до ручного изменения) и случайные темы, список генерируется при каждом открытии.
 */
@Composable
fun WaveTuningDialog(
    tuning: WaveTuning,
    error: String?,
    mode: WaveMode,
    rotorSelection: RotorSelection,
    rotorThemes: List<RotorTheme>,
    coordinator: FocusCoordinator,
    onApply: (WaveTuning) -> Unit,
    onSelectClassic: () -> Unit,
    onSelectRotorTheme: (RotorTheme) -> Unit,
    onClearError: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center
    ) {
        if (mode == WaveMode.ROTOR) {
            RotorWaveDialogContent(
                error = error,
                selection = rotorSelection,
                catalog = rotorThemes,
                coordinator = coordinator,
                onSelectClassic = onSelectClassic,
                onSelectRotorTheme = onSelectRotorTheme,
                onClearError = onClearError
            )
        } else {
            ClassicWaveDialogContent(
                tuning = tuning,
                error = error,
                coordinator = coordinator,
                onApply = onApply,
                onClearError = onClearError
            )
        }
    }
}

@Composable
private fun ClassicWaveDialogContent(
    tuning: WaveTuning,
    error: String?,
    coordinator: FocusCoordinator,
    onApply: (WaveTuning) -> Unit,
    onClearError: () -> Unit
) {
    val rows = remember {
        listOf(
            WaveDiversity.entries.map { optionKey("diversity", it.wire) },
            WaveMood.entries.map { optionKey("mood", it.wire) },
            WaveLanguage.entries.map { optionKey("language", it.wire) }
        )
    }
    var pending by remember(tuning) { mutableStateOf(tuning) }
    val initialKey = remember { optionKey("diversity", tuning.diversity.wire) }
    val applyReturnKey = optionKey("language", pending.language.wire)
    LaunchedEffect(Unit) {
        coordinator.request(initialKey)
        onClearError()
    }

    Column(
        modifier = Modifier
            .background(Yam.Surface, RoundedCornerShape(18.dp))
            .padding(horizontal = 32.dp, vertical = 26.dp)
            .onPreviewKeyEvent { event ->
                handleWaveDpad(event, coordinator, rows, KEY_APPLY, applyReturnKey)
            }
    ) {
        Text(
            text = "Настройки Волны",
            color = Yam.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Выберите параметры и нажмите «Применить». Back — без изменений.",
            color = Yam.TextSecondary,
            fontSize = 14.sp
        )
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(text = error, color = Yam.Love, fontSize = 14.sp)
        }
        Spacer(Modifier.height(18.dp))
        TuningRow(
            title = "Разнообразие",
            group = "diversity",
            options = WaveDiversity.entries,
            selected = pending.diversity,
            wireOf = { it.wire },
            labelOf = { it.label },
            coordinator = coordinator,
            onSelect = {
                pending = pending.copy(diversity = it)
                onClearError()
            }
        )
        Spacer(Modifier.height(14.dp))
        TuningRow(
            title = "Настроение",
            group = "mood",
            options = WaveMood.entries,
            selected = pending.mood,
            wireOf = { it.wire },
            labelOf = { it.label },
            coordinator = coordinator,
            onSelect = {
                pending = pending.copy(mood = it)
                onClearError()
            }
        )
        Spacer(Modifier.height(14.dp))
        TuningRow(
            title = "Язык",
            group = "language",
            options = WaveLanguage.entries,
            selected = pending.language,
            wireOf = { it.wire },
            labelOf = { it.label },
            coordinator = coordinator,
            onSelect = {
                pending = pending.copy(language = it)
                onClearError()
            }
        )
        Spacer(Modifier.height(20.dp))
        // Без fillMaxWidth: иначе диалог растягивается на всю ширину экрана (P9-02).
        Row(modifier = Modifier.align(Alignment.End)) {
            DialogActionButton(
                text = "Применить",
                key = KEY_APPLY,
                coordinator = coordinator,
                onClick = { onApply(pending) }
            )
        }
    }
}

private data class RotorDialogItem(
    val key: String,
    val title: String,
    val selected: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun RotorWaveDialogContent(
    error: String?,
    selection: RotorSelection,
    catalog: List<RotorTheme>,
    coordinator: FocusCoordinator,
    onSelectClassic: () -> Unit,
    onSelectRotorTheme: (RotorTheme) -> Unit,
    onClearError: () -> Unit
) {
    // Список генерируется заново при каждом открытии диалога (remember живёт, пока диалог в композиции).
    val pinned = selection.pinned
    val randomThemes = remember(catalog, pinned?.seeds) {
        pickRandomRotorThemes(
            catalog = catalog,
            count = ROTOR_RANDOM_COUNT,
            excludeSeeds = setOfNotNull(pinned?.seeds)
        )
    }
    val classicSelected = selection.classicSelected || pinned == null
    val items = buildList {
        add(
            RotorDialogItem(
                key = KEY_ROTOR_CLASSIC,
                title = "Классика волны",
                selected = classicSelected,
                onClick = onSelectClassic
            )
        )
        if (pinned != null) {
            add(
                RotorDialogItem(
                    key = KEY_ROTOR_PINNED,
                    title = pinned.title,
                    selected = !selection.classicSelected,
                    onClick = { onSelectRotorTheme(pinned) }
                )
            )
        }
        randomThemes.forEachIndexed { index, theme ->
            add(
                RotorDialogItem(
                    key = rotorRandomKey(index),
                    title = theme.title,
                    selected = false,
                    onClick = { onSelectRotorTheme(theme) }
                )
            )
        }
    }
    val itemRows = remember(items) { items.chunked(2) }
    val rows = remember(itemRows) { itemRows.map { row -> row.map { it.key } } }
    val initialKey = if (pinned != null && !selection.classicSelected) KEY_ROTOR_PINNED else KEY_ROTOR_CLASSIC
    LaunchedEffect(Unit) {
        coordinator.request(initialKey)
        onClearError()
    }

    Column(
        modifier = Modifier
            .background(Yam.Surface, RoundedCornerShape(18.dp))
            .padding(horizontal = 32.dp, vertical = 26.dp)
            .onPreviewKeyEvent { event ->
                handleWaveDpad(event, coordinator, rows, applyKey = null, applyReturnKey = initialKey)
            }
    ) {
        Text(
            text = "Настройки Волны",
            color = Yam.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Темы Ротора: выберите тему — она закрепится и зазвучит. Список обновляется при каждом открытии.",
            color = Yam.TextSecondary,
            fontSize = 14.sp
        )
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(text = error, color = Yam.Love, fontSize = 14.sp)
        }
        Spacer(Modifier.height(16.dp))
        if (randomThemes.isEmpty()) {
            Text(
                text = if (catalog.isEmpty()) "Загрузка списка тем…" else "Темы не найдены",
                color = Yam.TextSecondary,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(10.dp))
        }
        itemRows.forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { item ->
                    RotorChip(
                        text = item.title,
                        selected = item.selected,
                        key = item.key,
                        coordinator = coordinator,
                        onClick = item.onClick
                    )
                }
            }
        }
    }
}

@Composable
private fun RotorChip(
    text: String,
    selected: Boolean,
    key: String,
    coordinator: FocusCoordinator,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .width(ROTOR_CHIP_WIDTH.dp)
            .heightIn(min = 48.dp)
            .focusTarget(key = key, slot = SLOT_WAVE_DIALOG, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = if (selected) Yam.Accent.copy(alpha = 0.22f) else Yam.SurfaceHigh,
            focusedContainerColor = if (selected) Yam.Accent.copy(alpha = 0.32f) else Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) Yam.Accent else Color.White.copy(alpha = 0.12f)
                ),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (selected) Yam.TextPrimary else Yam.TextSecondary,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DialogActionButton(
    text: String,
    key: String,
    coordinator: FocusCoordinator,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .height(48.dp)
            .focusTarget(key = key, slot = SLOT_WAVE_DIALOG, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Accent.copy(alpha = 0.22f),
            focusedContainerColor = Yam.Accent.copy(alpha = 0.36f)
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = Yam.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun <T> TuningRow(
    title: String,
    group: String,
    options: List<T>,
    selected: T,
    wireOf: (T) -> String,
    labelOf: (T) -> String,
    coordinator: FocusCoordinator,
    onSelect: (T) -> Unit
) {
    Column {
        Text(
            text = title,
            color = Yam.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { option ->
                TuningChip(
                    text = labelOf(option),
                    selected = option == selected,
                    key = optionKey(group, wireOf(option)),
                    coordinator = coordinator,
                    onClick = { onSelect(option) }
                )
            }
        }
    }
}

@Composable
private fun TuningChip(
    text: String,
    selected: Boolean,
    key: String,
    coordinator: FocusCoordinator,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .height(48.dp)
            .focusTarget(key = key, slot = SLOT_WAVE_DIALOG, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = if (selected) Yam.Accent.copy(alpha = 0.22f) else Yam.SurfaceHigh,
            focusedContainerColor = if (selected) Yam.Accent.copy(alpha = 0.32f) else Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) Yam.Accent else Color.White.copy(alpha = 0.12f)
                ),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (selected) Yam.TextPrimary else Yam.TextSecondary,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

private fun handleWaveDpad(
    event: KeyEvent,
    coordinator: FocusCoordinator,
    rows: List<List<String>>,
    applyKey: String?,
    applyReturnKey: String
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val current = coordinator.currentKey ?: return false
    if (applyKey != null && current == applyKey) {
        return when (event.key) {
            Key.DirectionUp -> {
                coordinator.focusNow(applyReturnKey)
                true
            }
            Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> true
            else -> false
        }
    }
    var rowIndex = -1
    var colIndex = -1
    rows.forEachIndexed { r, keys ->
        val c = keys.indexOf(current)
        if (c >= 0) {
            rowIndex = r
            colIndex = c
        }
    }
    if (rowIndex < 0) return false
    return when (event.key) {
        Key.DirectionLeft -> {
            if (colIndex > 0) coordinator.focusNow(rows[rowIndex][colIndex - 1])
            true
        }
        Key.DirectionRight -> {
            if (colIndex < rows[rowIndex].lastIndex) coordinator.focusNow(rows[rowIndex][colIndex + 1])
            true
        }
        Key.DirectionUp -> {
            if (rowIndex > 0) {
                val target = rows[rowIndex - 1]
                coordinator.focusNow(target[colIndex.coerceAtMost(target.lastIndex)])
            }
            true
        }
        Key.DirectionDown -> {
            if (rowIndex < rows.lastIndex) {
                val target = rows[rowIndex + 1]
                coordinator.focusNow(target[colIndex.coerceAtMost(target.lastIndex)])
            } else if (applyKey != null) {
                coordinator.focusNow(applyKey)
            }
            true
        }
        else -> false
    }
}
