package com.volna.player.ui.theme

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.volna.player.R
import com.volna.player.data.SettingsStore
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Зимние украшения включены и экран сейчас виден. */
@Composable
fun rememberWinterEnabled(): Boolean {
    val enabled by SettingsStore.decorations.collectAsState()
    val owner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return enabled && resumed
}

/** Системные анимации не отключены в настройках телефона. */
@Composable
fun rememberSystemAnimationsOn(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
}

private data class Flake(
    val x: Float,
    val phase: Float,
    val speed: Float,
    val sway: Float,
    val swayFreq: Float,
    val sizeDp: Float,
    val depth: Float,
    val alpha: Float,
)

/**
 * Фоновая зимняя сцена: реалистичная фотография еловых веток, тёплые
 * огоньки гирлянды и снег с глубиной. Рисуется под содержимым, поэтому
 * не перехватывает нажатия и не закрывает текст.
 */
@Composable
fun WinterDecor(modifier: Modifier = Modifier, snow: Boolean = true, top: Boolean = true) {
    val enabled = rememberWinterEnabled()
    if (!enabled) return
    val animOn = rememberSystemAnimationsOn()
    val branches = ImageBitmap.imageResource(R.drawable.winter_branches)
    val bokeh = ImageBitmap.imageResource(R.drawable.winter_bokeh)
    val soft = ImageBitmap.imageResource(R.drawable.snow_soft)
    val ring = ImageBitmap.imageResource(R.drawable.snow_bokeh)
    val glow = ImageBitmap.imageResource(R.drawable.light_glow)
    val flakes = remember {
        val rnd = Random(20261231)
        List(26) {
            val depth = rnd.nextFloat()
            Flake(
                x = rnd.nextFloat(),
                phase = rnd.nextFloat(),
                speed = 0.035f + depth * 0.11f + rnd.nextFloat() * 0.02f,
                sway = 10f + rnd.nextFloat() * 26f,
                swayFreq = 0.35f + rnd.nextFloat() * 0.7f,
                sizeDp = 3.5f + depth * 16f + rnd.nextFloat() * 4f,
                depth = depth,
                alpha = if (depth > 0.72f) 0.30f + rnd.nextFloat() * 0.16f
                else 0.35f + rnd.nextFloat() * 0.4f,
            )
        }
    }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animOn) {
        if (!animOn) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                time += dt
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val t = if (animOn) time else 4.2f

        if (top) {
            // Ветки: верхняя часть фотографии, мягко растворяющаяся в фон.
            val srcH = (branches.height * 0.60f).toInt().coerceAtLeast(1)
            val dstH = w * srcH / branches.width
            val topShift = -w * 0.02f
            drawImage(
                image = branches,
                srcOffset = IntOffset(0, 0),
                srcSize = IntSize(branches.width, srcH),
                dstOffset = IntOffset(0, topShift.toInt()),
                dstSize = IntSize(w.toInt(), dstH.toInt()),
                alpha = 0.92f,
            )
            // Тёплые огоньки гирлянды поверх веток.
            val bokehH = w * 0.22f
            val pulse = 0.62f + 0.10f * sin(t * 1.3f)
            drawImage(
                image = bokeh,
                dstOffset = IntOffset(0, (-w * 0.04f).toInt()),
                dstSize = IntSize(w.toInt(), (bokehH * 1.25f).toInt()),
                alpha = pulse,
                blendMode = BlendMode.Screen,
            )
            val lamps = 9
            val lampSize = 30.dp.toPx()
            for (i in 0 until lamps) {
                val fx = (i + 0.5f) / lamps
                val x = w * fx
                val y = w * 0.035f + sin(i * 1.9f + 0.4f) * w * 0.028f + w * 0.012f
                val twinkle = 0.30f + 0.22f * (0.5f + 0.5f * sin(t * (1.1f + i * 0.17f) + i * 1.3f))
                drawImage(
                    image = glow,
                    dstOffset = IntOffset((x - lampSize / 2f).toInt(), (y - lampSize / 2f).toInt()),
                    dstSize = IntSize(lampSize.toInt(), lampSize.toInt()),
                    alpha = twinkle,
                    blendMode = BlendMode.Screen,
                    colorFilter = ColorFilter.tint(Color(0xFFFFC574), BlendMode.SrcIn),
                )
            }
            // Тонкая тень под сценой, чтобы заголовок читался.
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    startY = dstH * 0.45f,
                    endY = dstH * 1.15f,
                ),
                topLeft = Offset(0f, dstH * 0.45f),
                size = androidx.compose.ui.geometry.Size(w, dstH * 0.7f),
            )
        }

        if (snow) {
            for (f in flakes) {
                val yy = ((f.phase + t * f.speed) % 1.15f - 0.08f) * h
                val xx = ((f.x + sin(t * f.swayFreq + f.phase * 6.283f) * f.sway / 360f) % 1f + 1f) % 1f * w
                val sz = f.sizeDp.dp.toPx()
                val img = if (f.depth in 0.35f..0.72f) ring else soft
                drawImage(
                    image = img,
                    dstOffset = IntOffset((xx - sz / 2f).toInt(), (yy - sz / 2f).toInt()),
                    dstSize = IntSize(sz.toInt().coerceAtLeast(1), sz.toInt().coerceAtLeast(1)),
                    alpha = f.alpha,
                    blendMode = BlendMode.Screen,
                )
            }
        }
    }
}
