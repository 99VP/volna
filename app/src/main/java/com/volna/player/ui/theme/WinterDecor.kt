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
import androidx.compose.ui.graphics.drawscope.rotate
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
    val spin: Float,
    val startAngle: Float,
)

/**
 * Снегопад с глубиной: снежинки из растровых снимков настоящих снежинок.
 * Дальние мелкие и чёткие, ближние крупные и размытые. Слой рисуется под
 * содержимым, не перехватывает нажатия и останавливается, когда экран скрыт.
 */
@Composable
fun WinterDecor(modifier: Modifier = Modifier) {
    val enabled = rememberWinterEnabled()
    if (!enabled) return
    val animOn = rememberSystemAnimationsOn()
    val themeId by SettingsStore.theme.collectAsState()
    val light = VolnaPalettes.firstOrNull { it.id == themeId }?.light == true
    val crystal = ImageBitmap.imageResource(R.drawable.snow_crystal)
    val crystalSoft = ImageBitmap.imageResource(R.drawable.snow_crystal_soft)
    val flakes = remember {
        val rnd = Random(20261231)
        List(28) {
            val depth = rnd.nextFloat()
            Flake(
                x = rnd.nextFloat(),
                phase = rnd.nextFloat(),
                speed = 0.035f + depth * 0.11f + rnd.nextFloat() * 0.02f,
                sway = 10f + rnd.nextFloat() * 26f,
                swayFreq = 0.35f + rnd.nextFloat() * 0.7f,
                sizeDp = 4.5f + depth * depth * 32f + rnd.nextFloat() * 5f,
                depth = depth,
                alpha = if (depth > 0.66f) 0.26f + rnd.nextFloat() * 0.16f
                else 0.45f + rnd.nextFloat() * 0.35f,
                spin = (rnd.nextFloat() - 0.5f) * 24f,
                startAngle = rnd.nextFloat() * 360f,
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

        for (f in flakes) {
            val yy = ((f.phase + t * f.speed) % 1.15f - 0.08f) * h
            val xx = ((f.x + sin(t * f.swayFreq + f.phase * 6.283f) * f.sway / 360f) % 1f + 1f) % 1f * w
            val sz = f.sizeDp.dp.toPx()
            val img = if (f.depth > 0.42f) crystalSoft else crystal
            val angle = f.startAngle + t * f.spin
            val left = (xx - sz / 2f).toInt()
            val top = (yy - sz / 2f).toInt()
            val px = sz.toInt().coerceAtLeast(1)
            rotate(degrees = angle, pivot = Offset(xx, yy)) {
                drawImage(
                    image = img,
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(px, px),
                    alpha = if (light) (f.alpha * 0.85f).coerceAtMost(1f) else f.alpha,
                    blendMode = if (light) BlendMode.SrcOver else BlendMode.Screen,
                    colorFilter = if (light) {
                        ColorFilter.tint(Color(0xFF6F8399), BlendMode.SrcIn)
                    } else {
                        null
                    },
                )
            }
        }
    }
}
