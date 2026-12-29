@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.safonov.yamatv14.ui.update

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.update.UpdateManager
import com.safonov.yamatv14.data.update.UpdateRelease
import com.safonov.yamatv14.data.update.UpdateState
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam
import java.util.Locale

private const val SLOT_UPDATE_DIALOG = "overlay:update"
private const val KEY_UPDATE_PRIMARY = "update:primary"
private const val KEY_UPDATE_SECONDARY = "update:secondary"

private data class UpdateDialogAction(
    val text: String,
    val key: String,
    val onClick: () -> Unit
)

/**
 * Диалог автообновления (как AutoUpdateDialog в book-receipts): доступна новая версия →
 * скачать и установить / позже; загрузка с прогрессом; готово → системный установщик
 * (при необходимости — разрешение «неизвестных источников» и автоустановка после возврата);
 * ошибка → повторить / позже.
 */
@Composable
fun AutoUpdateDialog(
    manager: UpdateManager,
    release: UpdateRelease,
    state: UpdateState,
    coordinator: FocusCoordinator,
    onStartDownload: (UpdateRelease) -> Unit,
    onDismiss: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    var installError by remember(release.versionName) { mutableStateOf<String?>(null) }
    var installerLaunched by remember(release.versionName) { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val current = manager.state.value
        if (current is UpdateState.Ready &&
            current.release.versionName == release.versionName &&
            canRequestPackageInstalls(context)
        ) {
            val error = launchInstaller(context, current.file)
            if (error == null) {
                installerLaunched = true
                onFinished()
            } else {
                installError = error
            }
        }
    }

    fun installReady(ready: UpdateState.Ready) {
        if (installerLaunched) return
        if (canRequestPackageInstalls(context)) {
            val error = launchInstaller(context, ready.file)
            if (error == null) {
                installerLaunched = true
                onFinished()
            } else {
                installError = error
            }
        } else {
            installError = null
            runCatching { permissionLauncher.launch(unknownSourcesSettingsIntent(context)) }
                .onFailure { installError = "Не удалось открыть настройки разрешения" }
        }
    }

    // Скачано и проверено: если разрешение уже есть — сразу открываем системный установщик.
    LaunchedEffect(state) {
        val current = state
        if (current is UpdateState.Ready &&
            current.release.versionName == release.versionName &&
            canRequestPackageInstalls(context)
        ) {
            installReady(current)
        }
    }

    BackHandler(enabled = true) { onDismiss() }

    val title: String
    val message: String
    val messageIsError: Boolean
    val actions: List<UpdateDialogAction>
    var progressBytes = 0L
    var progressTotal = -1L

    when (state) {
        is UpdateState.Available -> {
            title = "Доступно обновление ${release.versionName}"
            message = "Вышла новая версия приложения. Скачать и установить сейчас?"
            messageIsError = false
            actions = listOf(
                UpdateDialogAction("Скачать и установить", KEY_UPDATE_PRIMARY, onClick = {
                    installError = null
                    installerLaunched = false
                    onStartDownload(release)
                }),
                UpdateDialogAction("Позже", KEY_UPDATE_SECONDARY, onClick = onDismiss)
            )
        }
        is UpdateState.Downloading -> {
            title = "Загрузка обновления ${release.versionName}"
            message = ""
            messageIsError = false
            progressBytes = state.bytes
            progressTotal = state.total
            actions = listOf(UpdateDialogAction("Скрыть", KEY_UPDATE_PRIMARY, onClick = onDismiss))
        }
        is UpdateState.Ready -> {
            title = "Обновление ${release.versionName}"
            val canInstall = canRequestPackageInstalls(context)
            message = when {
                installError != null -> installError.orEmpty()
                canInstall -> "Скачано и проверено. Открываем установщик…"
                else -> "Скачано и проверено. Нужно разрешение на установку из этого приложения."
            }
            messageIsError = installError != null
            actions = when {
                !canInstall -> listOf(
                    UpdateDialogAction("Разрешить", KEY_UPDATE_PRIMARY, onClick = { installReady(state) }),
                    UpdateDialogAction("Позже", KEY_UPDATE_SECONDARY, onClick = onDismiss)
                )
                installError != null -> listOf(
                    UpdateDialogAction("Повторить", KEY_UPDATE_PRIMARY, onClick = {
                        installError = null
                        installReady(state)
                    }),
                    UpdateDialogAction("Позже", KEY_UPDATE_SECONDARY, onClick = onDismiss)
                )
                else -> listOf(UpdateDialogAction("Позже", KEY_UPDATE_PRIMARY, onClick = onDismiss))
            }
        }
        is UpdateState.Failed -> {
            title = "Не удалось скачать обновление"
            message = state.message
            messageIsError = true
            actions = listOf(
                UpdateDialogAction("Повторить", KEY_UPDATE_PRIMARY, onClick = {
                    installError = null
                    installerLaunched = false
                    manager.download(release)
                }),
                UpdateDialogAction("Позже", KEY_UPDATE_SECONDARY, onClick = onDismiss)
            )
        }
        else -> {
            title = "Обновление ${release.versionName}"
            message = ""
            messageIsError = false
            actions = listOf(UpdateDialogAction("Позже", KEY_UPDATE_PRIMARY, onClick = onDismiss))
        }
    }

    val actionKeys = actions.map { it.key }
    val primaryKey = actionKeys.firstOrNull() ?: KEY_UPDATE_PRIMARY
    LaunchedEffect(primaryKey) {
        coordinator.request(primaryKey)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .onPreviewKeyEvent { event ->
                handleUpdateDialogDpad(event, coordinator, actionKeys)
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(760.dp)
                .background(Yam.Surface, RoundedCornerShape(18.dp))
                .padding(horizontal = 32.dp, vertical = 28.dp)
        ) {
            Text(
                text = title,
                color = Yam.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            if (state is UpdateState.Downloading) {
                val total = progressTotal
                val fraction = if (total > 0L) {
                    (progressBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(8.dp)
                            .background(Yam.Accent, RoundedCornerShape(4.dp))
                    )
                }
                Spacer(Modifier.height(10.dp))
                val sizeText = if (total > 0L) {
                    "${formatMegabytes(progressBytes)} из ${formatMegabytes(total)} МБ"
                } else {
                    formatMegabytes(progressBytes) + " МБ"
                }
                Text(
                    text = "Скачиваем обновление… $sizeText",
                    color = Yam.TextSecondary,
                    fontSize = 15.sp
                )
            } else {
                Text(
                    text = message,
                    color = if (messageIsError) Yam.Love else Yam.TextSecondary,
                    fontSize = 15.sp
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                actions.forEach { action ->
                    UpdateDialogButton(
                        text = action.text,
                        key = action.key,
                        coordinator = coordinator,
                        onClick = action.onClick
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateDialogButton(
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
            .focusTarget(key = key, slot = SLOT_UPDATE_DIALOG, coordinator = coordinator),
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
            modifier = Modifier.fillMaxHeight().padding(horizontal = 22.dp),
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

private fun handleUpdateDialogDpad(
    event: KeyEvent,
    coordinator: FocusCoordinator,
    keys: List<String>
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val current = coordinator.currentKey
    return when (event.key) {
        Key.DirectionUp, Key.DirectionDown -> true
        Key.DirectionLeft -> {
            val index = keys.indexOf(current)
            if (index > 0) coordinator.focusNow(keys[index - 1])
            true
        }
        Key.DirectionRight -> {
            val index = keys.indexOf(current)
            if (index >= 0 && index < keys.lastIndex) coordinator.focusNow(keys[index + 1])
            true
        }
        else -> false
    }
}

private fun formatMegabytes(bytes: Long): String =
    String.format(Locale("ru"), "%.1f", bytes / (1024.0 * 1024.0))
