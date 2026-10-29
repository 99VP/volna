package com.volna.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.volna.player.R
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AnimatedLikeButton(
    isFavorite: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val active = MaterialTheme.colorScheme.onSurface
    IconButton(
        enabled = enabled,
        onClick = {
            onClick()
            scope.launch {
                scale.snapTo(1f)
                scale.animateTo(1.34f, tween(80, easing = FastOutSlowInEasing))
                scale.animateTo(0.92f, tween(70))
                scale.animateTo(1.1f, tween(70))
                scale.animateTo(1f, tween(60))
            }
        },
    ) {
        Icon(
            painterResource(if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
            contentDescription = "В избранное",
            modifier = Modifier.size(22.dp).scale(scale.value),
            tint = if (isFavorite) active else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun AnimatedDislikeButton(
    disliked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    IconButton(
        enabled = enabled,
        onClick = {
            onClick()
            scope.launch {
                offset.snapTo(0f)
                offset.animateTo(-9f, tween(90, easing = FastOutSlowInEasing))
                offset.animateTo(
                    0f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 500f),
                )
            }
        },
    ) {
        Icon(
            painterResource(R.drawable.ic_dislike),
            contentDescription = "Не нравится",
            modifier = Modifier.size(22.dp).offset(y = offset.value.dp),
            tint = if (disliked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SimilarButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painterResource(R.drawable.ic_similar),
            contentDescription = "Похожие",
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun AnimatedPlaylistButton(
    added: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painterResource(if (added) R.drawable.ic_check else R.drawable.ic_queue_add),
            contentDescription = "В плейлист",
            modifier = Modifier.size(22.dp),
            tint = if (added) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun AnimatedDownloadButton(
    downloading: Boolean,
    downloaded: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        when {
            downloading -> DownloadingGlyph(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            downloaded -> Icon(
                painterResource(R.drawable.ic_download_done),
                contentDescription = "Скачано",
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
            else -> Icon(
                painterResource(R.drawable.ic_download),
                contentDescription = "Скачать",
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DownloadingGlyph(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "download")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(900, easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "download-progress",
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val barY = h * 0.52f
        drawLine(
            color = color.copy(alpha = 0.35f),
            start = Offset(w * 0.25f, barY),
            end = Offset(w * 0.75f, barY),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val travel = h * 1.25f
        val y = h * 1.12f - travel * progress
        val alpha = when {
            progress < 0.12f -> progress / 0.12f
            progress > 0.88f -> (1f - progress) / 0.12f
            else -> 1f
        }.coerceIn(0f, 1f)
        val arrowColor = color.copy(alpha = alpha)
        drawLine(
            color = arrowColor,
            start = Offset(w / 2f, y - 5.dp.toPx()),
            end = Offset(w / 2f, y + 4.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val head = Path().apply {
            moveTo(w / 2f, y + 6.dp.toPx())
            lineTo(w / 2f - 3.5.dp.toPx(), y + 1.5.dp.toPx())
            lineTo(w / 2f + 3.5.dp.toPx(), y + 1.5.dp.toPx())
            close()
        }
        drawPath(head, arrowColor)
    }
}

@Composable
fun AnimatedShuffleButton(
    active: Boolean,
    onClick: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }
    val cross by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "shuffle-cross",
    )
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    IconButton(
        onClick = {
            onClick()
            scope.launch {
                rotation.snapTo(0f)
                rotation.animateTo(360f, tween(430, easing = FastOutSlowInEasing))
            }
        },
    ) {
        Canvas(Modifier.size(24.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val angle = cross * 24f
            withTransform({ rotate(rotation.value, center) }) {
                withTransform({ rotate(angle, center) }) {
                    drawArrow(color, 3.5f.dp.toPx(), 19.5f.dp.toPx(), center.y - (1f - cross) * 4.5f.dp.toPx(), true)
                }
                withTransform({ rotate(-angle, center) }) {
                    drawArrow(color, 20.5f.dp.toPx(), 4.5f.dp.toPx(), center.y + (1f - cross) * 4.5f.dp.toPx(), false)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrow(
    color: Color,
    startX: Float,
    endX: Float,
    y: Float,
    pointRight: Boolean,
) {
    val head = 4.5.dp.toPx()
    drawLine(
        color = color,
        start = Offset(startX, y),
        end = Offset(if (pointRight) endX - head else endX + head, y),
        strokeWidth = 1.9.dp.toPx(),
        cap = StrokeCap.Round,
    )
    val path = Path().apply {
        if (pointRight) {
            moveTo(endX, y)
            lineTo(endX - head, y - head * 0.72f)
            lineTo(endX - head, y + head * 0.72f)
        } else {
            moveTo(endX, y)
            lineTo(endX + head, y - head * 0.72f)
            lineTo(endX + head, y + head * 0.72f)
        }
        close()
    }
    drawPath(path, color)
}
