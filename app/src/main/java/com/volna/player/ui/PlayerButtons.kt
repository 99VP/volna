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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.volna.player.R
import kotlinx.coroutines.launch
import kotlin.math.PI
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
            modifier = Modifier.size(24.dp).scale(scale.value),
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
            modifier = Modifier.size(24.dp).offset(y = offset.value.dp),
            tint = if (disliked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SimilarButton(
    animating: Boolean,
    highlighted: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        SimilarStars(
            animating = animating,
            highlighted = highlighted,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun SimilarStars(
    animating: Boolean,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val phase = remember { Animatable(0f) }
    LaunchedEffect(animating) {
        if (animating) {
            while (true) {
                phase.snapTo(0f)
                phase.animateTo(1f, tween(1350, easing = LinearEasing))
            }
        } else {
            phase.snapTo(0f)
        }
    }
    val color = if (highlighted) Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier) {
        val centers = listOf(
            Offset(size.width * 0.47f, size.height * 0.36f),
            Offset(size.width * 0.78f, size.height * 0.72f),
            Offset(size.width * 0.22f, size.height * 0.72f),
        )
        val radii = listOf(size.width * 0.27f, size.width * 0.16f, size.width * 0.16f)
        for (i in 0..2) {
            val local = ((phase.value - i / 3f + 1f) % 1f) / 0.33f
            val scale = if (animating && local <= 1f) {
                1f + 0.38f * sin(local * PI).toFloat()
            } else {
                1f
            }
            val center = centers[i]
            withTransform({ scale(scale, scale, pivot = center) }) {
                drawPath(sparkle(center, radii[i]), color)
            }
        }
    }
}

private fun sparkle(center: Offset, radius: Float): Path {
    val inner = radius * 0.28f
    return Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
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
            painterResource(if (added) R.drawable.ic_playlist_added else R.drawable.ic_playlist_add),
            contentDescription = "В плейлист",
            modifier = Modifier.size(24.dp),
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
                modifier = Modifier.size(24.dp),
            )
            downloaded -> Icon(
                painterResource(R.drawable.ic_download_done),
                contentDescription = "Скачано",
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
            else -> Icon(
                painterResource(R.drawable.ic_download),
                contentDescription = "Скачать",
                modifier = Modifier.size(24.dp),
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
            tween(1500, easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "download-progress",
    )
    Canvas(modifier) {
        val unit = size.width / 24f
        val barTop = 18f * unit
        val barBottom = 20f * unit
        val barLeft = 5f * unit
        val barRight = 19f * unit

        // Цикл: плавный вход сверху -> касание полосы и короткая пауза ->
        // погружение за полосу -> скрытая пауза. Затем всё повторяется.
        val touch = 2f * unit
        val hiddenBelow = 16f * unit
        val hiddenAbove = -18f * unit
        val dy = when {
            progress < 0.40f -> {
                val t = (progress / 0.40f).coerceIn(0f, 1f)
                val ease = 1f - (1f - t) * (1f - t)
                hiddenAbove + (touch - hiddenAbove) * ease
            }
            progress < 0.50f -> touch
            progress < 0.80f -> {
                val t = ((progress - 0.50f) / 0.30f).coerceIn(0f, 1f)
                val ease = t * t * (3f - 2f * t)
                touch + (hiddenBelow - touch) * ease
            }
            else -> hiddenBelow
        }

        // Геометрия как у ic_download: стрелка не меняет размер и форму.
        clipRect(0f, 0f, size.width, barTop) {
            drawPath(
                Path().apply {
                    moveTo(19f * unit, 9f * unit + dy)
                    lineTo(15f * unit, 9f * unit + dy)
                    lineTo(15f * unit, 3f * unit + dy)
                    lineTo(9f * unit, 3f * unit + dy)
                    lineTo(9f * unit, 9f * unit + dy)
                    lineTo(5f * unit, 9f * unit + dy)
                    lineTo(12f * unit, 16f * unit + dy)
                    close()
                },
                color,
            )
        }

        // Полоса постоянная: не двигается и не меняет толщину.
        drawRect(
            color = color.copy(alpha = 0.75f),
            topLeft = Offset(barLeft, barTop),
            size = Size(barRight - barLeft, barBottom - barTop),
        )
    }
}

@Composable
fun AnimatedSkipButton(
    forward: Boolean,
    onClick: () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    IconButton(
        onClick = {
            onClick()
            scope.launch {
                offset.snapTo(0f)
                offset.animateTo(
                    if (forward) 4f else -4f,
                    tween(90, easing = FastOutSlowInEasing),
                )
                offset.animateTo(
                    0f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 500f),
                )
            }
        },
    ) {
        Icon(
            painterResource(if (forward) R.drawable.ic_next else R.drawable.ic_prev),
            contentDescription = if (forward) "Следующий" else "Предыдущий",
            modifier = Modifier.size(34.dp).offset(x = offset.value.dp),
        )
    }
}

@Composable
fun ShuffleButton(
    active: Boolean,
    onClick: () -> Unit,
) {
    val unfold by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "shuffle-unfold",
    )
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    IconButton(onClick = onClick) {
        Canvas(Modifier.size(24.dp)) {
            val unit = size.width / 24f
            val center = Offset(size.width / 2f, size.height / 2f)
            val row = 4.0f * unit
            val length = 21.65f * unit
            val half = length / 2f
            val startX = center.x - kotlin.math.sqrt(half * half - row * row)
            val maxAngle = (
                kotlin.math.atan2(row, center.x - startX) * 180.0 / PI
                ).toFloat()

            // Начала стрелок закреплены слева. Двигаются только концы:
            // в покое стрелки параллельны, при включении разворачиваются
            // вокруг своих начал и пересекаются ровно по центру.
            drawUnfoldArrow(
                color = color,
                start = Offset(startX, center.y - row),
                length = length,
                angle = maxAngle * unfold,
            )
            drawUnfoldArrow(
                color = color,
                start = Offset(startX, center.y + row),
                length = length,
                angle = -maxAngle * unfold,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawUnfoldArrow(
    color: Color,
    start: Offset,
    length: Float,
    angle: Float,
) {
    val rad = angle * PI / 180.0
    val end = Offset(
        start.x + (kotlin.math.cos(rad) * length).toFloat(),
        start.y + (kotlin.math.sin(rad) * length).toFloat(),
    )
    val ux = (end.x - start.x) / length
    val uy = (end.y - start.y) / length
    val head = 5.2.dp.toPx()
    val half = 2.8.dp.toPx()
    val base = Offset(end.x - ux * head, end.y - uy * head)
    drawLine(
        color = color,
        start = start,
        end = base,
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Butt,
    )
    val px = -uy * half
    val py = ux * half
    drawPath(
        Path().apply {
            moveTo(end.x, end.y)
            lineTo(base.x + px, base.y + py)
            lineTo(base.x - px, base.y - py)
            close()
        },
        color,
    )
}
