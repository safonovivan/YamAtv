package com.safonov.yamatv14.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

/** Радиус размытия фона-обложки (dp), как в эталоне. */
private const val BACKDROP_BLUR_DP = 50

/**
 * Размер уменьшенной копии обложки (px по большей стороне) для фолбэка размытия на Android 11
 * и ниже: копия растягивается на весь экран, билинейное растяжение даёт эффект размытия.
 */
internal const val BACKDROP_SMALL_SIZE_PX = 32

/**
 * Фон-обложка экрана плеера и караоке (P16-01): размытие 50 dp, прозрачность 0.5 и
 * затемняющий градиент.
 *
 * На Android 12+ (API 31+) — настоящий `Modifier.blur` (RenderEffect). На Android 11 и ниже
 * (ATV10 — Android 10, API 29) `Modifier.blur` не работает (RenderEffect появился в API 31),
 * поэтому рисуется сильно уменьшенная копия обложки (32 px), растянутая на весь экран:
 * билинейное растяжение даёт эффект размытия.
 */
@Composable
fun CoverBackdrop(coverUri: String?, modifier: Modifier = Modifier) {
    if (coverUri == null) return
    val context = LocalContext.current
    val supportsRenderEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(modifier.fillMaxSize()) {
        val request = ImageRequest.Builder(context)
            .data(coverUri)
            .crossfade(true)
            .apply {
                if (!supportsRenderEffect) size(BACKDROP_SMALL_SIZE_PX)
            }
            .build()
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (supportsRenderEffect) {
                        Modifier.blur(BACKDROP_BLUR_DP.dp)
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer { alpha = 0.5f }
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(colors = listOf(Color(0x33000000), Color(0x99000000)))
                )
        )
    }
}
