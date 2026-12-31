package com.volna.player.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.volna.player.data.SettingsStore
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Палитры «Волны»: тёплые тёмные тона вечернего окна и мягкие светлые. */
data class VolnaPalette(
    val id: String,
    val name: String,
    val bg: Long,
    val bg2: Long,
    val bg3: Long,
    val text: Long,
    val muted: Long,
    val accent: Long,
    val light: Boolean = false,
)

val VolnaPalettes: List<VolnaPalette> = listOf(
    // Пять пар: сверху тёмная, снизу светлая.
    VolnaPalette("graphite", "Тёмно-синяя", 0xFF0D131A, 0xFF141C26, 0xFF1D2834, 0xFFF0E9DD, 0xFF9AA5B1, 0xFFE3B36A),
    VolnaPalette("dark", "Тёмно-красная", 0xFF151010, 0xFF1C1515, 0xFF281D1C, 0xFFF1E7E2, 0xFFA39490, 0xFFD9786E),
    VolnaPalette("olive", "Тёмно-зелёная", 0xFF0F1411, 0xFF151C17, 0xFF1D2820, 0xFFEBE8DC, 0xFF95A090, 0xFFD5B15E),
    VolnaPalette("rose", "Тёмно-розовая", 0xFF151012, 0xFF1D1518, 0xFF291C21, 0xFFF2E8E8, 0xFFA8959B, 0xFFDD9494),
    VolnaPalette("lilac", "Тёмно-лиловая", 0xFF121118, 0xFF181722, 0xFF211F2E, 0xFFEEE9F2, 0xFF9D97AE, 0xFFB5A4D6),
    // Светлые варианты тех же пар: тёплая бумага вместо холодного белого.
    VolnaPalette("light-blue", "Светло-синяя", 0xFFF2EEE6, 0xFFFBF8F1, 0xFFE7E0D4, 0xFF23201B, 0xFF6B6559, 0xFFA8681C, light = true),
    VolnaPalette("light", "Светло-красная", 0xFFF5F0E8, 0xFFFCF9F3, 0xFFEADFD4, 0xFF261F1A, 0xFF71665C, 0xFFB34E3C, light = true),
    VolnaPalette("light-green", "Светло-зелёная", 0xFFF0F2E8, 0xFFF9FAF2, 0xFFE1E6D5, 0xFF22251C, 0xFF666B58, 0xFF6F7F35, light = true),
    VolnaPalette("light-rose", "Светло-розовая", 0xFFF6EEEC, 0xFFFDF8F6, 0xFFEBDDD9, 0xFF2A211E, 0xFF756661, 0xFFB25A66, light = true),
    VolnaPalette("light-lilac", "Светло-лиловая", 0xFFF3EFF6, 0xFFFBF8FD, 0xFFE6E0ED, 0xFF251F2E, 0xFF6B6377, 0xFF7E6AA8, light = true),
)

/** Точка и номер волны при смене темы (доли экрана 0..1). */
object ThemeReveal {
    var x by mutableFloatStateOf(0.5f)
    var y by mutableFloatStateOf(0.5f)
    var version by mutableIntStateOf(0)

    fun trigger(px: Float, py: Float) {
        x = px.coerceIn(0f, 1f)
        y = py.coerceIn(0f, 1f)
        version++
    }
}

private data class ThemeWave(
    val startNanos: Long,
    val to: VolnaPalette,
    val x: Float,
    val y: Float,
)

private const val WAVE_MS = 1100L
private val WAVE_NANOS = WAVE_MS * 1_000_000L

@Composable
fun VolnaTheme(content: @Composable () -> Unit) {
    val themeId by SettingsStore.theme.collectAsState()
    val revealVersion = ThemeReveal.version
    val targetP = VolnaPalettes.firstOrNull { it.id == themeId } ?: VolnaPalettes.first()

    // Палитра «под низом». Когда все волны дошли до края, она становится новой.
    var basePalette by remember { mutableStateOf(targetP) }
    val waves = remember { mutableStateListOf<ThemeWave>() }
    var frameNanos by remember { mutableLongStateOf(0L) }
    var firstTheme by remember { mutableStateOf(true) }
    var lastWaveTheme by remember { mutableStateOf(themeId) }

    // Цвета интерфейса едут вслед за волной; при быстром переключении
    // animateColorAsState плавно перехватывает текущее значение.
    val waveSpec = tween<Color>(1150, easing = FastOutSlowInEasing)
    val bg2 by animateColorAsState(Color(targetP.bg2), waveSpec, label = "bg2")
    val bg3 by animateColorAsState(Color(targetP.bg3), waveSpec, label = "bg3")
    val text by animateColorAsState(Color(targetP.text), waveSpec, label = "text")
    val muted by animateColorAsState(Color(targetP.muted), waveSpec, label = "muted")
    val accent by animateColorAsState(Color(targetP.accent), waveSpec, label = "accent")

    LaunchedEffect(themeId, revealVersion) {
        if (firstTheme) {
            firstTheme = false
            basePalette = targetP
            lastWaveTheme = themeId
            waves.clear()
            return@LaunchedEffect
        }
        // Повторное нажатие той же темы не запускает ещё одну волну.
        if (themeId == lastWaveTheme) return@LaunchedEffect
        lastWaveTheme = themeId
        waves.add(
            ThemeWave(
                startNanos = System.nanoTime(),
                to = targetP,
                x = ThemeReveal.x,
                y = ThemeReveal.y,
            ),
        )
    }

    // Один общий кадровый цикл: старые волны продолжают идти, даже если
    // пользователь уже нажал следующую тему.
    LaunchedEffect(waves.size) {
        if (waves.isEmpty()) return@LaunchedEffect
        while (true) {
            withFrameNanos { frameNanos = it }
            val now = System.nanoTime()
            var lastFull = -1
            for (i in waves.indices) {
                if (now - waves[i].startNanos >= WAVE_NANOS) lastFull = i
            }
            if (lastFull >= 0) {
                basePalette = waves[lastFull].to
                repeat(lastFull + 1) { waves.removeAt(0) }
            }
            if (waves.isEmpty()) break
        }
    }

    val colors = if (targetP.light) {
        lightColorScheme(
            primary = Color(targetP.accent),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(targetP.bg3),
            onPrimaryContainer = text,
            background = Color.Transparent,
            onBackground = text,
            surface = bg2,
            onSurface = text,
            surfaceVariant = bg3,
            onSurfaceVariant = muted,
            secondary = muted,
            error = Color(0xFFB3261E),
        )
    } else {
        darkColorScheme(
            primary = Color(targetP.accent),
            onPrimary = Color(0xFF1A130A),
            primaryContainer = bg3,
            onPrimaryContainer = text,
            background = Color.Transparent,
            onBackground = text,
            surface = bg2,
            onSurface = text,
            surfaceVariant = bg3,
            onSurfaceVariant = muted,
            secondary = muted,
            error = Color(0xFFE57373),
        )
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(basePalette.bg))
            val now = if (frameNanos > 0L) frameNanos else System.nanoTime()
            val maxR = hypot(size.width.toDouble(), size.height.toDouble()).toFloat() * 1.08f
            val wavePath = Path()
            for (wave in waves) {
                val p = ((now - wave.startNanos).toFloat() / WAVE_NANOS)
                    .coerceIn(0f, 1f)
                if (p <= 0f) continue
                val cx = wave.x * size.width
                val cy = wave.y * size.height
                val r = (p * maxR).coerceAtLeast(1f)
                // Неровный край — это и есть «волна», а не ровный круг.
                val path = wavePath
                path.reset()
                val steps = 48
                val phase = p * 10f
                for (i in 0..steps) {
                    val a = i.toFloat() / steps * 2f * PI.toFloat()
                    val wobble = 1f + 0.022f * sin(a * 6f + phase)
                    val rr = r * wobble
                    val px = cx + cos(a) * rr
                    val py = cy + sin(a) * rr
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, color = Color(wave.to.bg))
                if (p < 0.995f) {
                    drawPath(
                        path = path,
                        color = Color(wave.to.accent).copy(alpha = 0.35f * (1f - p)),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            // Мягкое тёплое пятно света сверху, как от гирлянды в комнате.
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        Color(basePalette.accent).copy(alpha = if (basePalette.light) 0.05f else 0.07f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = size.height * 0.42f,
                ),
            )
        }
        WinterDecor(Modifier.fillMaxSize())
        MaterialTheme(
            colorScheme = colors,
            content = content,
        )
    }
}
