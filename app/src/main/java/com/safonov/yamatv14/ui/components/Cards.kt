@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.safonov.yamatv14.ui.components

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.safonov.yamatv14.ui.theme.Yam

@Composable
private fun cardColors() = CardDefaults.colors(
    containerColor = Yam.Surface,
    focusedContainerColor = Yam.SurfaceHigh
)

@Composable
private fun cardBorder(shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(14.dp)) =
    CardDefaults.border(
        border = Border(
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            shape = shape
        ),
        focusedBorder = Border(
            border = BorderStroke(3.dp, Yam.Accent),
            shape = shape
        )
    )

@Composable
fun SidebarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        colors = CardDefaults.colors(
            containerColor = if (selected) Yam.SurfaceHigh else Color.Transparent,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.02f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(0.dp, Color.Transparent),
                shape = RoundedCornerShape(12.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = RoundedCornerShape(12.dp)
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Yam.Accent else Yam.TextSecondary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = if (selected) Yam.TextPrimary else Yam.TextSecondary,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
fun BigActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(112.dp),
        shape = CardDefaults.shape(RoundedCornerShape(18.dp)),
        colors = cardColors(),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = cardBorder(RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(Yam.Accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Yam.Accent, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.width(22.dp))
            Column {
                Text(
                    text = title,
                    color = Yam.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = Yam.TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

val DemoCardWidth = 176.dp
val DemoCardHeight = 212.dp

/** Первая позиция полосы: стрелка + «Все» — открывает отдельный экран со всем списком. */
@Composable
fun SeeAllCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Все"
) {
    Card(
        onClick = onClick,
        modifier = modifier.width(DemoCardWidth).height(DemoCardHeight),
        shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
        colors = cardColors(),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = cardBorder()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = Yam.TextSecondary,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun DemoCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    coverUri: String? = null
) {
    Card(
        onClick = onClick,
        modifier = modifier.width(DemoCardWidth).height(DemoCardHeight),
        shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
        colors = cardColors(),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = cardBorder()
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Yam.Accent.copy(alpha = 0.30f), Yam.SurfaceHigh)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (coverUri != null) {
                    CoverImage(coverUri)
                } else {
                    Text(
                        text = title.take(1),
                        color = Yam.TextPrimary,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                color = Yam.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = Yam.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TrackListItem(
    title: String,
    artist: String,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    coverUri: String? = null
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(72.dp),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        colors = cardColors(),
        scale = CardDefaults.scale(focusedScale = 1.01f),
        border = cardBorder(RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Yam.Accent.copy(alpha = 0.30f), Yam.SurfaceHigh)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (coverUri != null) {
                    CoverImage(coverUri)
                } else {
                    Text(
                        text = title.take(1),
                        color = Yam.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    color = Yam.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = artist,
                    color = Yam.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Обложка на месте буквенной заглушки: размеры и скругление задаёт вызывающий контейнер. */
@Composable
private fun CoverImage(uri: String) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(uri)
            .crossfade(true)
            .size(480)
            .build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun SectionInputStub(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
        colors = cardColors(),
        // Полноширинное поле не масштабируем: иначе при фокусе оно вылезает за экран и на сайдбар.
        scale = CardDefaults.scale(focusedScale = 1f),
        border = cardBorder()
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = Yam.TextSecondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, color = Yam.TextSecondary, fontSize = 16.sp)
        }
    }
}
