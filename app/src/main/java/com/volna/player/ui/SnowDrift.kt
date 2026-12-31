package com.volna.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.imageResource
import com.volna.player.R
import com.volna.player.ui.theme.rememberSystemAnimationsOn
import com.volna.player.ui.theme.rememberWinterEnabled
import kotlinx.coroutines.isActive
import kotlin.math.exp
import kotlin.random.Random

private data class DriftBump(val pos: Float, val width: Float, val height: Float)

/**
 * Снежный сугроб на кромке плашки. Снег падает и понемногу копится
 * горбинками, но не выше заданной высоты. Текстура растровая, слой не
 * ловит нажатия. Когда [active] выключен, сугроб просто остаётся на месте.
 */
@Composable
fun SnowDrift(
    active: Boolean,
    modifier: Modifier = Modifier,
    seed: Int = 1,
) {
    val enabled = rememberWinterEnabled()
    if (!enabled) return
    val animOn = rememberSystemAnimationsOn()
    val texture = ImageBitmap.imageResource(R.drawable.snow_drift)
    val bumps = remember(seed) {
        val rnd = Random(seed)
        List(7) {
            DriftBump(
                pos = rnd.nextFloat(),
                width = 0.055f + rnd.nextFloat() * 0.075f,
                height = 0.45f + rnd.nextFloat() * 0.55f,
            )
        }
    }
    var level by remember(seed) { mutableFloatStateOf(if (animOn) 0f else 0.55f) }

    LaunchedEffect(active, animOn) {
        if (!animOn || !active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                // Полный сугроб примерно за 45 секунд, дальше высота не растёт.
                level = (level + dt / 45f).coerceAtMost(1f)
            }
        }
    }

    Canvas(modifier) {
        if (level <= 0.01f) return@Canvas
        val w = size.width
        val h = size.height
        val base = h * 0.34f * level
        val path = Path()
        path.moveTo(0f, h)
        val steps = 56
        for (i in 0..steps) {
            val fx = i.toFloat() / steps
            var sum = 0f
            for (b in bumps) {
                val dx = (fx - b.pos) / b.width
                sum += b.height * exp(-dx * dx)
            }
            val bump = (sum / 2.1f).coerceAtMost(1f)
            val top = h - base - h * 0.62f * level * bump
            path.lineTo(w * fx, top.coerceIn(0f, h))
        }
        path.lineTo(w, h)
        path.close()
        val brush = ShaderBrush(ImageShader(texture, TileMode.Repeated, TileMode.Repeated))
        clipPath(path) {
            drawRect(
                brush = brush,
                topLeft = Offset.Zero,
                size = Size(w, h),
            )
        }
    }
}
