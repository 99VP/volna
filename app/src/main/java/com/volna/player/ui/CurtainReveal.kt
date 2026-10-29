package com.volna.player.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Раскрытие «шторкой»: линия едет вниз, строки проявляются под ней. */
@Composable
fun CurtainReveal(
    expanded: Boolean,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    if (count <= 0) return
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "history-curtain",
    )
    if (!expanded && progress == 0f) return
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier.clipToBounds()) {
        SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
            val width = constraints.maxWidth.coerceAtLeast(0)
            val placeables = (0 until count).map { i ->
                subcompose(i) { content(i) }
                    .map { it.measure(Constraints.fixedWidth(width)) }
            }
            val heights = placeables.map { list -> list.maxOfOrNull { it.height } ?: 0 }
            val total = heights.sum()
            val reveal = (progress * total).roundToInt().coerceIn(0, total)
            layout(width, reveal) {
                var y = 0
                for (i in placeables.indices) {
                    val h = heights[i]
                    if (h > 0 && y < reveal) {
                        val alpha = ((reveal - y).toFloat() / h).coerceIn(0f, 1f)
                        for (p in placeables[i]) {
                            p.placeWithLayer(0, y) {
                                this.alpha = alpha
                                translationY = (1f - alpha) * 14.dp.toPx()
                            }
                        }
                    }
                    y += h
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            if (progress > 0.005f && progress < 0.995f) {
                val y = size.height - 1.dp.toPx()
                drawLine(
                    color = accent,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                        startY = y - 18.dp.toPx(),
                        endY = y,
                    ),
                    topLeft = Offset(0f, y - 18.dp.toPx()),
                    size = Size(size.width, 18.dp.toPx()),
                )
            }
        }
    }
}
