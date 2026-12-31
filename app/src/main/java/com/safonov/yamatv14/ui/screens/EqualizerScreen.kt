@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.settings.EqualizerSettings
import com.safonov.yamatv14.data.settings.levelDbLabel
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

internal const val EQUALIZER_FIRST_KEY = "equalizer:first"
private const val KEY_EQUALIZER_PRESET = "equalizer:preset"
private const val SLOT_EQUALIZER = "content:equalizer"

private fun equalizerBandKey(index: Int): String = "equalizer:band:$index"

/**
 * Экран «Эквалайзер» (P10-04 → P15-01): включение/выключение, пресеты и 10 ручных полос.
 * Все действия идут через [EqualizerController] — это собственный эквалайзер в тракте ExoPlayer.
 */
@Composable
fun EqualizerScreen(
    coordinator: FocusCoordinator,
    viewModel: EqualizerViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf(EQUALIZER_FIRST_KEY),
            coordinator = coordinator,
            listState = listState
        )
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = RowPadding)) {
                    Text(
                        text = AppSection.EQUALIZER.label,
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.supported) {
                            "Пресеты и ручная настройка полос"
                        } else {
                            "Системный звуковой эффект недоступен"
                        },
                        color = Yam.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            if (!state.supported) {
                item(key = "unsupported") {
                    EqualizerLevelCard(
                        title = state.error ?: "Эквалайзер не поддерживается на этом устройстве",
                        value = "",
                        onClick = {},
                        onLeft = {},
                        onRight = {},
                        valueWidth = 0.dp,
                        modifier = Modifier
                            .padding(horizontal = RowPadding)
                            .focusTarget(
                                key = EQUALIZER_FIRST_KEY,
                                slot = SLOT_EQUALIZER,
                                coordinator = coordinator,
                                exitsLeft = true
                            )
                    )
                }
            } else {
                item(key = "enabled") {
                    Column {
                        EqualizerLevelCard(
                            title = "Эквалайзер",
                            value = if (state.enabled) "Вкл" else "Выкл",
                            onClick = { viewModel.toggleEnabled() },
                            // Стрелки на верхней карточке не используются: Left — выход в сайдбар
                            // (exitsLeft), переключение — только по OK.
                            onLeft = {},
                            onRight = {},
                            valueWidth = 80.dp,
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = EQUALIZER_FIRST_KEY,
                                    slot = SLOT_EQUALIZER,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "OK — включить / выключить",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                }
                item(key = "preset") {
                    Column {
                        val presetLabel = if (
                            state.preset == EqualizerSettings.PRESET_CUSTOM ||
                            state.presetNames.isEmpty()
                        ) {
                            "Свой"
                        } else {
                            state.presetNames.getOrElse(state.preset) { "Свой" }
                        }
                        EqualizerLevelCard(
                            title = "Пресет",
                            value = presetLabel,
                            onClick = { viewModel.nextPreset() },
                            onLeft = { viewModel.shiftPreset(-1) },
                            onRight = { viewModel.shiftPreset(1) },
                            valueWidth = 150.dp,
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                // Без exitsLeft: Left/Right меняют пресет (R-086); в сайдбар —
                                // Left с верхней карточки «Эквалайзер».
                                .focusTarget(
                                    key = KEY_EQUALIZER_PRESET,
                                    slot = SLOT_EQUALIZER,
                                    coordinator = coordinator
                                )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "◀ ▶ — выбрать пресет, OK — следующий",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                }
                itemsIndexed(
                    state.bands,
                    key = { index, _ -> equalizerBandKey(index) }
                ) { index, band ->
                    EqualizerLevelCard(
                        title = band.label,
                        value = levelDbLabel(band.levelMillibel),
                        onClick = { viewModel.resetBand(index) },
                        onLeft = { viewModel.shiftBand(index, -1) },
                        onRight = { viewModel.shiftBand(index, 1) },
                        valueWidth = 110.dp,
                        modifier = Modifier
                            .padding(horizontal = RowPadding)
                            // Без exitsLeft: Left/Right меняют уровень полосы (R-086).
                            .focusTarget(
                                key = equalizerBandKey(index),
                                slot = SLOT_EQUALIZER,
                                coordinator = coordinator
                            )
                    )
                }
                item(key = "bandsHint") {
                    Text(
                        text = "◀ ▶ — уровень полосы ±0,1 дБ, OK — сброс полосы к 0 дБ",
                        color = Yam.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = RowPadding)
                    )
                }
            }
        }
    }
}

@Composable
private fun EqualizerLevelCard(
    title: String,
    value: String,
    onClick: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    valueWidth: Dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onLeft()
                        true
                    }
                    Key.DirectionRight -> {
                        onRight()
                        true
                    }
                    else -> false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (valueWidth > 0.dp) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = Yam.TextSecondary,
                    modifier = Modifier.size(28.dp)
                )
                Box(
                    modifier = Modifier.width(valueWidth),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = value,
                        color = Yam.Accent,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Yam.TextSecondary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}
