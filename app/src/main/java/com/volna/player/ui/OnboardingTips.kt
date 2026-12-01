package com.volna.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.volna.player.BuildConfig
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sqrt

internal object TipAnchors {
    val bottom = mutableStateMapOf<Int, Offset>()
    val stars = mutableStateOf<Offset?>(null)
}

private sealed interface TipTarget {
    data class Bottom(val index: Int) : TipTarget
    data object Stars : TipTarget
}

private data class Tip(
    val title: String,
    val text: String,
    val target: TipTarget,
)

private val TIPS = listOf(
    Tip(
        "Музыка",
        "Локальные треки, избранное и плейлисты.",
        TipTarget.Bottom(0),
    ),
    Tip(
        "Волна",
        "Подборка по твоему избранному.",
        TipTarget.Bottom(1),
    ),
    Tip(
        "Подбор",
        "Чарты и тренды — здесь.",
        TipTarget.Bottom(3),
    ),
    Tip(
        "Звёзды",
        "Подбор по треку — похожие песни.",
        TipTarget.Stars,
    ),
)

@Composable
fun OnboardingTips() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("volna_tips", android.content.Context.MODE_PRIVATE)
    }
    val build = BuildConfig.BUILD_ID.ifBlank { BuildConfig.VERSION_NAME }
    var visible by remember { mutableStateOf(false) }
    var index by remember { mutableIntStateOf(0) }
    var cardHeightPx by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }

    fun finish() {
        prefs.edit().putString("seen_build", build).apply()
        visible = false
    }

    fun advance() {
        if (index >= TIPS.lastIndex) finish() else index++
    }

    LaunchedEffect(Unit) {
        if (prefs.getString("seen_build", null) != build) {
            delay(650)
            visible = true
        }
    }

    if (!visible) return
    val tip = TIPS[index.coerceIn(0, TIPS.lastIndex)]
    val accent = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f))
            .pointerInput(Unit) {
                detectTapGestures { advance() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onHorizontalDrag = { _, amount -> drag += amount },
                    onDragEnd = { if (abs(drag) > 40f) finish() },
                    onDragCancel = { drag = 0f },
                )
            },
    ) {
        val fallback = with(density) {
            when (val target = tip.target) {
                is TipTarget.Bottom -> Offset(
                    (maxWidth * (target.index + 0.5f) / 5f).toPx(),
                    (maxHeight - 52.dp).toPx(),
                )
                TipTarget.Stars -> Offset(
                    (maxWidth * 0.5f).toPx(),
                    (maxHeight * 0.40f).toPx(),
                )
            }
        }
        val anchor = when (val target = tip.target) {
            is TipTarget.Bottom -> TipAnchors.bottom[target.index]
            TipTarget.Stars -> TipAnchors.stars.value
        } ?: fallback
        val targetX = with(density) { anchor.x.toDp() }
        val targetY = with(density) { anchor.y.toDp() }
        val corner = tip.target is TipTarget.Stars
        val cardWidth = minOf(
            maxWidth - 32.dp,
            if (corner) 260.dp else 340.dp,
        ).coerceAtLeast(200.dp)
        val cardHeight = with(density) { cardHeightPx.toDp() }
        val rawTop = if (corner) {
            96.dp
        } else {
            val above = targetY - cardHeight - 64.dp
            val below = targetY + 64.dp
            if (above >= 16.dp) {
                above
            } else {
                below.coerceAtMost(maxHeight - cardHeight - 16.dp)
            }
        }
        val cardTop = rawTop.coerceIn(
            16.dp,
            (maxHeight - cardHeight - 16.dp).coerceAtLeast(16.dp),
        )
        val cardLeft = if (corner) {
            16.dp
        } else {
            (targetX - cardWidth / 2).coerceIn(
                16.dp,
                (maxWidth - cardWidth - 16.dp).coerceAtLeast(16.dp),
            )
        }
        val cardRight = cardLeft + cardWidth
        val cardBottom = cardTop + cardHeight

        Canvas(Modifier.fillMaxSize()) {
            if (cardHeightPx == 0) return@Canvas
            val left = cardLeft.toPx()
            val right = cardRight.toPx()
            val top = cardTop.toPx()
            val bottom = cardBottom.toPx()
            val target = anchor

            // Anchor may sit behind the card; skip the arrow instead of drawing a broken one.
            if (target.x in left..right && target.y in top..bottom) return@Canvas

            // Closest point on the card outline, then tuck the start under the card.
            val edge = Offset(
                target.x.coerceIn(left, right),
                target.y.coerceIn(top, bottom),
            )
            val center = Offset((left + right) / 2f, (top + bottom) / 2f)
            val toCenterX = center.x - edge.x
            val toCenterY = center.y - edge.y
            val toCenter = sqrt(toCenterX * toCenterX + toCenterY * toCenterY)
            val start = if (toCenter > 0.5f) {
                val k = (12.dp.toPx().coerceAtMost(toCenter * 0.5f)) / toCenter
                Offset(edge.x + toCenterX * k, edge.y + toCenterY * k)
            } else {
                edge
            }

            val dx = target.x - start.x
            val dy = target.y - start.y
            val distance = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val ux = dx / distance
            val uy = dy / distance
            val nx = -uy
            val ny = ux
            // Bend towards the middle of the screen so the curl never hugs an edge.
            val side = if (target.x < size.width / 2f) -1f else 1f

            val gap = 12.dp.toPx().coerceAtMost(distance * 0.24f)
            val tip = Offset(target.x - ux * gap, target.y - uy * gap)
            val headLength = 12.dp.toPx()
                .coerceAtMost((distance - gap).coerceAtLeast(1f))
            val headHalf = headLength * 0.38f
            val base = Offset(
                tip.x - ux * headLength,
                tip.y - uy * headLength,
            )
            val shaftEnd = Offset(
                tip.x - ux * headLength * 0.72f,
                tip.y - uy * headLength * 0.72f,
            )
            val curl = 15.dp.toPx().coerceAtMost(distance * 0.18f)
            val c1 = Offset(
                start.x + ux * distance * 0.40f + nx * curl * side,
                start.y + uy * distance * 0.40f + ny * curl * side,
            )
            val c2 = Offset(
                shaftEnd.x - ux * distance * 0.30f,
                shaftEnd.y - uy * distance * 0.30f,
            )

            drawPath(
                path = Path().apply {
                    moveTo(start.x, start.y)
                    cubicTo(c1.x, c1.y, c2.x, c2.y, shaftEnd.x, shaftEnd.y)
                },
                color = accent,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawPath(
                path = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(base.x + nx * headHalf, base.y + ny * headHalf)
                    lineTo(base.x - nx * headHalf, base.y - ny * headHalf)
                    close()
                },
                color = accent,
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .offset(x = cardLeft, y = cardTop)
                .width(cardWidth)
                .onSizeChanged { cardHeightPx = it.height },
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tip.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${index + 1} из ${TIPS.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(tip.text, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { (index + 1f) / TIPS.size },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { finish() }) { Text("Пропустить") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { advance() }) {
                        Text(if (index >= TIPS.lastIndex) "Готово" else "Далее")
                    }
                }
            }
        }
    }
}
