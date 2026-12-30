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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import com.volna.player.data.SettingsStore
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Современные палитры «Волна» — глубокие тёмные и мягкие светлые тона. */
data class VolnaPalette(
    val id: String,
    val name: String,
    val bg: Long,
    val surface: Long,
    val surfaceVariant: Long,
    val text: Long,
    val textSecondary: Long,
    val accent: Long,
    val accentSecondary: Long,
    val success: Long,
    val warning: Long,
    val error: Long,
    val light: Boolean = false,
)

val VolnaPalettes: List<VolnaPalette> = listOf(
    // === Тёмные темы ===
    VolnaPalette(
        id = "abyss", name = "Бездна",
        bg = 0xFF0A0B10, surface = 0xFF13151C, surfaceVariant = 0xFF1B1E28,
        text = 0xFFE8EAED, textSecondary = 0xFF9AA0AA, accent = 0xFF7C9BFF,
        accentSecondary = 0xFF4A69D8, success = 0xFF4ADE80, warning = 0xFFFBBF24,
        error = 0xFFEF4444, light = false,
    ),
    VolnaPalette(
        id = "emerald", name = "Изумруд",
        bg = 0xFF051A14, surface = 0xFF0B281C, surfaceVariant = 0xFF103426,
        text = 0xFFE8F5EC, textSecondary = 0xFF86CFA2, accent = 0xFF34D399,
        accentSecondary = 0xFF10B981, success = 0xFF4ADE80, warning = 0xFFFBBF24,
        error = 0xFFEF4444, light = false,
    ),
    VolnaPalette(
        id = "crimson", name = "Кармин",
        bg = 0xFF1A0508, surface = 0xFF280B12, surfaceVariant = 0xFF34101A,
        text = 0xFFF5E8EC, textSecondary = 0xFFCF9AA6, accent = 0xFFF472B6,
        accentSecondary = 0xFFEC4899, success = 0xFF4ADE80, warning = 0xFFFBBF24,
        error = 0xFFEF4444, light = false,
    ),
    VolnaPalette(
        id = "violet", name = "Вишнёвая вилка",
        bg = 0xFF0F051A, surface = 0xFF1B0B28, surfaceVariant = 0xFF241034,
        text = 0xFFF2E8FF, textSecondary = 0xFFCFA2CF, accent = 0xFFC084FC,
        accentSecondary = 0xFFA855F7, success = 0xFF4ADE80, warning = 0xFFFBBF24,
        error = 0xFFEF4444, light = false,
    ),
    VolnaPalette(
        id = "slate", name = "Сланец",
        bg = 0xFF080B12, surface = 0xFF0F1520, surfaceVariant = 0xFF171F2C,
        text = 0xFFE2E8F0, textSecondary = 0xFF94A3B8, accent = 0xFF818CF8,
        accentSecondary = 0xFF6366F1, success = 0xFF4ADE80, warning = 0xFFFBBF24,
        error = 0xFFEF4444, light = false,
    ),
    // === Светлые темы ===
    VolnaPalette(
        id = "fog", name = "Туман",
        bg = 0xFFFAFAF9, surface = 0xFFF5F5F4, surfaceVariant = 0xFFE7E5E4,
        text = 0xFF1C1917, textSecondary = 0xFF78716C, accent = 0xFF0891B2,
        accentSecondary = 0xFF0E7490, success = 0xFF15803D, warning = 0xFFB45309,
        error = 0xFFB91C1C, light = true,
    ),
    VolnaPalette(
        id = "mint", name = "Мята",
        bg = 0xFFF0FDF4, surface = 0xFFECFDF5, surfaceVariant = 0xFFD1FAE5,
        text = 0xFF064E3B, textSecondary = 0xFF115E59, accent = 0xFF10B981,
        accentSecondary = 0xFF059669, success = 0xFF15803D, warning = 0xFFB45309,
        error = 0xFFB91C1C, light = true,
    ),
    VolnaPalette(
        id = "peach", name = "Персик",
        bg = 0xFFFFFBFA, surface = 0xFFFFF7ED, surfaceVariant = 0xFFFFEDD5,
        text = 0xFF44403C, textSecondary = 0xFF71717A, accent = 0xFFC2410C,
        accentSecondary = 0xFF9A3412, success = 0xFF15803D, warning = 0xFFB45309,
        error = 0xFFB91C1C, light = true,
    ),
    VolnaPalette(
        id = "lavender", name = "Лаванда",
        bg = 0xFFFAF5FF, surface = 0xFFF5F3FF, surfaceVariant = 0xFFEDE9FE,
        text = 0xFF26103D, textSecondary = 0xFF5B21B6, accent = 0xFFA855F7,
        accentSecondary = 0xFF7E22CE, success = 0xFF15803D, warning = 0xFFB45309,
        error = 0xFFB91C1C, light = true,
    ),
)

/** Размеры и формы интерфейса. */
object VolnaDimens {
    val cardRadius = 20.dp
    val buttonRadius = 14.dp
    val avatarRadius = 24.dp
    val chipRadius = 12.dp
    val playlistRowHeight = 72.dp
    val miniPlayerHeight = 68.dp
    val bottomBarHeight = 64.dp
}

/** Типографика. */
object VolnaType {
    val heading = androidx.compose.ui.text.TextStyle(
        fontSize = 24.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        lineHeight = 1.2.em,
    )
    val subheading = androidx.compose.ui.text.TextStyle(
        fontSize = 18.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        lineHeight = 1.4.em,
    )
    val body = androidx.compose.ui.text.TextStyle(
        fontSize = 16.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        lineHeight = 1.6.em,
    )
    val bodySmall = androidx.compose.ui.text.TextStyle(
        fontSize = 14.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        lineHeight = 1.5.em,
    )
    val caption = androidx.compose.ui.text.TextStyle(
        fontSize = 12.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        lineHeight = 1.4.em,
    )
    val label = androidx.compose.ui.text.TextStyle(
        fontSize = 14.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        lineHeight = 1.4.em,
    )
}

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
    val waveSpec = tween<androidx.compose.ui.graphics.Color>(1150, easing = FastOutSlowInEasing)
    val surface by animateColorAsState(Color(targetP.surface), waveSpec, label = "surface")
    val surfaceVariant by animateColorAsState(Color(targetP.surfaceVariant), waveSpec, label = "surfaceVariant")
    val text by animateColorAsState(Color(targetP.text), waveSpec, label = "text")
    val textSecondary by animateColorAsState(Color(targetP.textSecondary), waveSpec, label = "textSecondary")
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
    // пользователь уже нажал следующую тему. Никакого «входа в круг».
    LaunchedEffect(waves.size) {
        if (waves.isEmpty()) return@LaunchedEffect
        while (true) {
            withFrameNanos { frameNanos = it }
            val now = System.nanoTime()
            // Фиксируем только те волны, которые уже полностью накрыли экран.
            // Незавершённые не удаляем: иначе при быстрых нажатиях цвет прыгает.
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
            primaryContainer = Color(targetP.surfaceVariant),
            onPrimaryContainer = Color(targetP.text),
            secondary = Color(targetP.accentSecondary),
            onSecondary = Color(0xFFFFFFFF),
            background = Color(targetP.bg),
            onBackground = Color(targetP.text),
            surface = Color(targetP.surface),
            onSurface = Color(targetP.text),
            surfaceVariant = Color(targetP.surfaceVariant),
            onSurfaceVariant = Color(targetP.textSecondary),
            error = Color(targetP.error),
            onError = Color(0xFFFFFFFF),
        )
    } else {
        darkColorScheme(
            primary = Color(targetP.accent),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(targetP.surfaceVariant),
            onPrimaryContainer = Color(targetP.text),
            secondary = Color(targetP.accentSecondary),
            onSecondary = Color(0xFFFFFFFF),
            background = Color(targetP.bg),
            onBackground = Color(targetP.text),
            surface = Color(targetP.surface),
            onSurface = Color(targetP.text),
            surfaceVariant = Color(targetP.surfaceVariant),
            onSurfaceVariant = Color(targetP.textSecondary),
            error = Color(targetP.error),
            onError = Color(0xFFFFFFFF),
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
            }
            MaterialTheme(
                colorScheme = colors,
                typography = androidx.compose.material3.Typography(
                    titleLarge = VolnaType.heading,
                    titleMedium = VolnaType.subheading,
                    titleSmall = VolnaType.bodySmall,
                    bodyLarge = VolnaType.body,
                    bodyMedium = androidx.compose.ui.text.TextStyle(
                        fontSize = 14.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                        lineHeight = 1.5.em,
                    ),
                    bodySmall = VolnaType.bodySmall,
                    labelLarge = VolnaType.label,
                    labelMedium = VolnaType.label,
                    labelSmall = VolnaType.caption,
                ),
                shapes = androidx.compose.material3.Shapes(
                    small = androidx.compose.foundation.shape.RoundedCornerShape(VolnaDimens.chipRadius),
                    medium = androidx.compose.foundation.shape.RoundedCornerShape(VolnaDimens.buttonRadius),
                    large = androidx.compose.foundation.shape.RoundedCornerShape(VolnaDimens.cardRadius),
                ),
                content = content,
            )
        }
}
