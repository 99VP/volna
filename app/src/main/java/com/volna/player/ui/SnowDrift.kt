package com.volna.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import com.volna.player.R
import com.volna.player.data.SettingsStore
import com.volna.player.ui.theme.VolnaPalettes
import com.volna.player.ui.theme.rememberWinterEnabled
import kotlin.math.exp
import kotlin.random.Random

private data class DriftBump(val pos: Float, val width: Float, val height: Float)

/**
 * Сугроб снега на кромке плашки. Растёт вверх от нижнего края canvas,
 * поэтому рисуется над целью (bottom канваса совпадает с верхом плашки).
 * Высота задаётся общим [level] от 0 до 1, поэтому при появлении
 * мини-плеера снег переезжает на него с тем же накопленным слоем.
 */
@Composable
fun SnowDrift(
    level: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
    seed: Int = 1,
    onTap: () -> Unit = {},
) {
    val enabled = rememberWinterEnabled()
    if (!enabled) return
    val themeId by SettingsStore.theme.collectAsState()
    val light = VolnaPalettes.firstOrNull { it.id == themeId }?.light == true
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
    val alpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(450),
        label = "driftAlpha",
    )

    val tapModifier = if (level > 0.02f) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(onTap = { onTap() })
        }
    } else {
        Modifier
    }
    Canvas(modifier.then(tapModifier).graphicsLayer { this.alpha = alpha }) {
        if (alpha <= 0.01f || level <= 0.01f) return@Canvas
        val w = size.width
        val h = size.height
        val base = h * 0.38f * level
        val bumpMax = h * 0.62f * level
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
            val top = (h - base - bumpMax * bump).coerceIn(0f, h)
            path.lineTo(w * fx, top)
        }
        path.lineTo(w, h)
        path.close()
        val brush = ShaderBrush(ImageShader(texture, TileMode.Repeated, TileMode.Repeated))
        clipPath(path) {
            drawRect(
                brush = brush,
                topLeft = Offset.Zero,
                size = Size(w, h),
                colorFilter = if (light) {
                    ColorFilter.tint(Color(0xFFB4C6D8), BlendMode.SrcAtop)
                } else {
                    null
                },
            )
        }
    }
}
