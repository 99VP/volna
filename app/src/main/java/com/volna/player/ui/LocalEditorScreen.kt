package com.volna.player.ui

import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.volna.player.R
import com.volna.player.data.MediaFiles
import com.volna.player.data.Track
import com.volna.player.data.audiblePosition
import com.volna.player.data.removedIntervals
import com.volna.player.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

@Composable
fun LocalEditorScreen(
    vm: PlayerViewModel,
    track: Track,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uri = track.localUri ?: return
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var cover by remember(track.id) { mutableStateOf(track.artworkUri) }
    var finding by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var duration by remember(track.id) { mutableStateOf(track.durationMs.coerceAtLeast(0L)) }
    var position by remember { mutableStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var trimStart by remember(track.id) { mutableStateOf(track.trimStartMs.coerceAtLeast(0L)) }
    var trimEnd by remember(track.id) {
        mutableStateOf(
            if (track.trimEndMs > track.trimStartMs) track.trimEndMs else 0L,
        )
    }
    var cuts by remember(track.id) { mutableStateOf<List<Long>>(emptyList()) }
    val exporting by vm.exporting.collectAsState()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { picked ->
        if (picked != null) {
            MediaFiles.copyImage(context, picked, "local-${track.id}")?.let { cover = it }
        }
    }

    DisposableEffect(uri) {
        val mp = runCatching { MediaPlayer.create(context, Uri.parse(uri)) }.getOrNull()
        player = mp
        if (mp != null) {
            duration = mp.duration.toLong().coerceAtLeast(0L)
            if (trimEnd <= trimStart || trimEnd > duration) trimEnd = duration
            mp.setOnCompletionListener {
                playing = false
                position = trimStart
                mp.seekTo(trimStart.toInt())
            }
        }
        onDispose {
            runCatching { mp?.release() }
            player = null
        }
    }

    LaunchedEffect(playing, player, trimStart, trimEnd, cuts) {
        while (playing && player != null) {
            val p = player ?: break
            val current = p.currentPosition.toLong()
            if (trimEnd > trimStart && current >= trimEnd) {
                p.pause()
                playing = false
                p.seekTo(trimStart.toInt())
                position = trimStart
                break
            }
            val audible = audiblePosition(current, trimStart, trimEnd, cuts)
            if (audible != current) {
                p.seekTo(audible.toInt())
                position = audible
            } else {
                position = current
            }
            delay(180)
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                    }
                    Text(
                        "Редактор",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Box(
                        Modifier
                            .size(132.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                picker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                    ) {
                        VolnaArtwork(
                            model = cover,
                            isLocal = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(7.dp)
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_edit),
                                contentDescription = "Сменить обложку",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Название") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = { Text("Автор (необязательно)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    finding = true
                                    vm.findArtist(title) { found ->
                                        finding = false
                                        if (!found.isNullOrBlank()) {
                                            artist = found
                                        } else {
                                            Toast.makeText(context, "Не найдено", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = !finding && title.isNotBlank(),
                            ) {
                                if (finding) {
                                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("Подобрать автора")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                TextButton(
                    onClick = {
                        val p = player ?: return@TextButton
                        if (playing) {
                            p.pause()
                            playing = false
                        } else {
                            val start = audiblePosition(position, trimStart, trimEnd, cuts)
                            if (start != position) {
                                p.seekTo(start.toInt())
                                position = start
                            }
                            p.start()
                            playing = true
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                ) {
                    Text(if (playing) "Пауза" else "Прослушать")
                }
                Spacer(Modifier.height(6.dp))
                if (duration <= 0L) {
                    Text(
                        "Файл пока не готов к прослушиванию",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val bars = remember(track.id, duration) { waveBars(track.id, 72) }
                    WaveformTrim(
                        bars = bars,
                        durationMs = duration,
                        trimStartMs = trimStart,
                        trimEndMs = trimEnd,
                        cutsMs = cuts,
                        positionMs = position,
                        onTrimStart = { value ->
                            trimStart = value.coerceIn(0L, (trimEnd - 1000L).coerceAtLeast(0L))
                            player?.seekTo(trimStart.toInt())
                            position = trimStart
                        },
                        onTrimEnd = { value ->
                            val minEnd = (trimStart + 1000L).coerceAtMost(duration)
                            trimEnd = value.coerceIn(minEnd, duration)
                        },
                        onCutAdd = { cut ->
                            if (cut > trimStart + 1000L &&
                                cut < trimEnd - 1000L &&
                                cuts.none { abs(it - cut) < 1000L }
                            ) {
                                cuts = (cuts + cut).distinct().sorted()
                            }
                        },
                        onCutMove = { index, cut ->
                            val updated = cuts.toMutableList()
                            if (index in updated.indices) {
                                updated[index] = cut.coerceIn(
                                    trimStart + 1000L,
                                    (trimEnd - 1000L).coerceAtLeast(trimStart + 1000L),
                                )
                                cuts = updated.sorted()
                            }
                        },
                        onCutRemove = { index ->
                            cuts = cuts.filterIndexed { i, _ -> i != index }
                        },
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(fmt(trimStart), style = MaterialTheme.typography.labelSmall)
                        Text(fmt(trimEnd), style = MaterialTheme.typography.labelSmall)
                    }
                    LineSlider(
                        value = position.coerceIn(0L, duration).toFloat(),
                        valueRange = 0f..duration.toFloat(),
                        onValueChange = {
                            position = it.toLong()
                            player?.seekTo(position.toInt())
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(fmt(position), style = MaterialTheme.typography.labelSmall)
                        Text(fmt(duration), style = MaterialTheme.typography.labelSmall)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            vm.saveLocalEdit(
                                track = track,
                                title = title,
                                artist = artist,
                                artworkUri = cover,
                                trimStartMs = trimStart,
                                trimEndMs = trimEnd,
                            )
                            onClose()
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(
                            "Сохранить",
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 13.sp,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (cuts.size >= 2) {
                                vm.createLocalCut(
                                    track = track,
                                    title = title,
                                    artist = artist,
                                    artworkUri = cover,
                                    trimStartMs = trimStart,
                                    trimEndMs = trimEnd,
                                    flagsMs = cuts,
                                )
                            } else {
                                vm.createLocalCopy(
                                    track = track,
                                    title = title,
                                    artist = artist,
                                    artworkUri = cover,
                                    trimStartMs = trimStart,
                                    trimEndMs = trimEnd,
                                )
                            }
                            onClose()
                        },
                        enabled = !exporting,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        if (exporting) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                if (cuts.size >= 2) "Вырезать" else "Создать копию",
                                maxLines = 1,
                                softWrap = false,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text("Отмена")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun WaveformTrim(
    bars: List<Float>,
    durationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    cutsMs: List<Long>,
    positionMs: Long,
    onTrimStart: (Long) -> Unit,
    onTrimEnd: (Long) -> Unit,
    onCutAdd: (Long) -> Unit,
    onCutMove: (Int, Long) -> Unit,
    onCutRemove: (Int) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val flag = MaterialTheme.colorScheme.error
    val removedColor = Color.Gray.copy(alpha = 0.38f)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    val startF = if (durationMs > 0) trimStartMs.toFloat() / durationMs else 0f
    val endF = if (durationMs > 0) trimEndMs.toFloat() / durationMs else 1f
    val liveStart by rememberUpdatedState(startF)
    val liveEnd by rememberUpdatedState(endF)
    val liveDuration by rememberUpdatedState(durationMs)
    val liveCuts by rememberUpdatedState(cutsMs)
    var zoom by remember(durationMs) { mutableFloatStateOf(1f) }
    var viewStart by remember(durationMs) { mutableFloatStateOf(0f) }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(126.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat()
                    val duration = liveDuration
                    if (w <= 0f || duration <= 0L) return@awaitEachGesture
                    val touch = 26.dp.toPx()
                    val startMs = (liveStart * duration).toLong()
                    val endMs = (liveEnd * duration).toLong()

                    fun xOf(ms: Long): Float {
                        val f = ms.toFloat() / duration
                        return ((f - viewStart) * zoom) * w
                    }

                    fun msOf(x: Float): Long {
                        val f = viewStart + (x / w).coerceIn(0f, 1f) / zoom
                        return (f * duration).toLong().coerceIn(0L, duration)
                    }

                    val cuts = liveCuts
                    val startPx = xOf(startMs)
                    val endPx = xOf(endMs)
                    val cutXs = cuts.map { xOf(it) }
                    val cutIndex = cutXs.indices
                        .minByOrNull { abs(cutXs[it] - down.position.x) }
                        ?.takeIf { abs(cutXs[it] - down.position.x) <= touch }
                    val target = when {
                        cutIndex != null -> 100 + cutIndex
                        abs(down.position.x - startPx) <= touch &&
                            abs(down.position.x - startPx) <= abs(down.position.x - endPx) -> 0
                        abs(down.position.x - endPx) <= touch -> 1
                        else -> -1
                    }

                    var moved = false
                    var multi = false
                    var cutValue = cutIndex?.let { cuts[it] }
                    val initialView = viewStart
                    var lastCentroid = down.position
                    var lastDistance = 0f
                    var pointer = down
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            multi = true
                            moved = true
                            val a = pressed[0].position
                            val b = pressed[1].position
                            val centroid = Offset(
                                (a.x + b.x) / 2f,
                                (a.y + b.y) / 2f,
                            )
                            val distance = sqrt(
                                (b.x - a.x) * (b.x - a.x) +
                                    (b.y - a.y) * (b.y - a.y),
                            )
                            if (lastDistance > 0f) {
                                val scale = (distance / lastDistance).coerceIn(0.4f, 2.5f)
                                val newZoom = (zoom * scale).coerceIn(1f, 8f)
                                if (newZoom != zoom) {
                                    val focus = viewStart + (centroid.x / w) / zoom
                                    viewStart = (focus - (centroid.x / w) / newZoom)
                                        .coerceIn(0f, 1f - 1f / newZoom)
                                    zoom = newZoom
                                }
                                val panX = centroid.x - lastCentroid.x
                                if (panX != 0f) {
                                    viewStart = (viewStart - panX / (w * zoom))
                                        .coerceIn(0f, 1f - 1f / zoom)
                                }
                            }
                            lastCentroid = centroid
                            lastDistance = distance
                            pressed.forEach { it.consume() }
                        } else if (!multi) {
                            pointer = pressed[0]
                            val dx = pointer.position.x - down.position.x
                            val dy = pointer.position.y - down.position.y
                            if (!moved &&
                                (abs(dx) > viewConfiguration.touchSlop ||
                                    abs(dy) > viewConfiguration.touchSlop)
                            ) {
                                moved = true
                            }
                            if (target >= 0 && abs(dx) > viewConfiguration.touchSlop) {
                                val ms = msOf(pointer.position.x)
                                when {
                                    target == 0 -> onTrimStart(ms)
                                    target == 1 -> onTrimEnd(ms)
                                    else -> {
                                        val index = target - 100
                                        val old = cutValue ?: break
                                        val lower = startMs + 1000L
                                        val upper = endMs - 1000L
                                        if (lower <= upper) {
                                            val cut = ms.coerceIn(lower, upper)
                                            val oldX = xOf(old)
                                            val newX = xOf(cut)
                                            val gap = 6.dp.toPx()
                                            val left = minOf(oldX, newX) - gap
                                            val right = maxOf(oldX, newX) + gap
                                            val overlaps = liveCuts.indices.any { i ->
                                                i != index && xOf(liveCuts[i]) in left..right
                                            }
                                            if (overlaps) {
                                                // Линия коснулась соседней — убираем перетаскиваемую.
                                                onCutRemove(index)
                                                break
                                            }
                                            if (old != cut) {
                                                onCutMove(index, cut)
                                                cutValue = cut
                                            }
                                        }
                                    }
                                }
                                pointer.consume()
                            } else if (target == -1 && zoom > 1f &&
                                abs(dx) > viewConfiguration.touchSlop
                            ) {
                                viewStart = (initialView - dx / (w * zoom))
                                    .coerceIn(0f, 1f - 1f / zoom)
                                pointer.consume()
                            }
                        }
                    }
                    if (!moved && !multi) {
                        when {
                            target >= 100 -> onCutRemove(target - 100)
                            target == -1 -> {
                                val ms = msOf(down.position.x)
                                if (ms > startMs + 1000L && ms < endMs - 1000L) {
                                    onCutAdd(ms)
                                }
                            }
                        }
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val pad = 10.dp.toPx()
        val mid = h / 2f
        val maxH = h * 0.34f
        val visibleStart = viewStart
        val visibleEnd = (viewStart + 1f / zoom).coerceAtMost(1f)

        fun xAt(f: Float): Float = ((f - visibleStart) * zoom) * w

        val seconds = (durationMs / 1000L).coerceAtLeast(1L)
        for (s in 1 until seconds.toInt()) {
            val f = s / seconds.toFloat()
            if (f < visibleStart || f > visibleEnd) continue
            val gx = xAt(f)
            drawLine(
                color = grid,
                start = Offset(gx, 0f),
                end = Offset(gx, h),
                strokeWidth = 1.dp.toPx(),
            )
        }
        val baseBarW = (w - pad * 2f) / (bars.size * 1.7f)
        val barW = (baseBarW * zoom).coerceAtMost(12.dp.toPx())
        for (i in bars.indices) {
            val f = i.toFloat() / bars.size
            if (f < visibleStart - 0.01f || f > visibleEnd + 0.01f) continue
            val x = xAt(f)
            val barH = (bars[i] * maxH).coerceAtLeast(3.dp.toPx())
            val inRange = f >= startF && f <= endF
            drawLine(
                color = if (inRange) accent else muted,
                start = Offset(x, mid - barH),
                end = Offset(x, mid + barH),
                strokeWidth = barW,
                cap = StrokeCap.Round,
            )
        }

        val pxRaw = xAt(startF)
        val exRaw = xAt(endF)
        val leftEnd = pxRaw.coerceIn(0f, w)
        if (leftEnd > 0f) {
            drawRect(
                color = Color.Black.copy(alpha = 0.22f),
                topLeft = Offset(0f, 0f),
                size = Size(leftEnd, h),
            )
        }
        val rightStart = exRaw.coerceIn(0f, w)
        if (rightStart < w) {
            drawRect(
                color = Color.Black.copy(alpha = 0.22f),
                topLeft = Offset(rightStart, 0f),
                size = Size(w - rightStart, h),
            )
        }
        if (pxRaw in 0f..w) {
            drawLine(
                color = accent,
                start = Offset(pxRaw, 0f),
                end = Offset(pxRaw, h),
                strokeWidth = 2.dp.toPx(),
            )
        }
        if (exRaw in 0f..w) {
            drawLine(
                color = accent,
                start = Offset(exRaw, 0f),
                end = Offset(exRaw, h),
                strokeWidth = 2.dp.toPx(),
            )
        }

        val handleW = 10.dp.toPx()
        val handleH = 22.dp.toPx()
        val grip = Color.White.copy(alpha = 0.85f)
        val gripGap = 3.dp.toPx()
        fun drawHandle(x: Float) {
            if (x !in 0f..w) return
            drawRoundRect(
                color = accent,
                topLeft = Offset(x - handleW / 2f, mid - handleH / 2f),
                size = Size(handleW, handleH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(handleW / 2f),
            )
            for (dy in listOf(-gripGap, 0f, gripGap)) {
                drawLine(
                    color = grip,
                    start = Offset(x - 2.5.dp.toPx(), mid + dy),
                    end = Offset(x + 2.5.dp.toPx(), mid + dy),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        drawHandle(pxRaw)
        drawHandle(exRaw)

        if (durationMs > 0L) {
            for ((from, to) in removedIntervals(cutsMs)) {
                val a = xAt(from.toFloat() / durationMs).coerceIn(0f, w)
                val b = xAt(to.toFloat() / durationMs).coerceIn(0f, w)
                if (b > a) {
                    drawRect(
                        color = removedColor,
                        topLeft = Offset(a, 0f),
                        size = Size(b - a, h),
                    )
                }
            }
            cutsMs.forEachIndexed { index, cut ->
                val f = cut.toFloat() / durationMs
                if (f < visibleStart || f > visibleEnd) return@forEachIndexed
                val x = xAt(f)
                val paired = index / 2 < cutsMs.size / 2
                val color = if (paired) flag else flag.copy(alpha = 0.45f)
                drawLine(
                    color = color,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1.5.dp.toPx(),
                )
                val flagW = 13.dp.toPx()
                val flagH = 12.dp.toPx()
                val top = 4.dp.toPx()
                val path = Path().apply {
                    moveTo(x, top)
                    lineTo(x + flagW, top + flagH / 2f)
                    lineTo(x, top + flagH)
                    close()
                }
                drawPath(path, color)
            }
        }
        if (progress in visibleStart..visibleEnd && progress in startF..endF) {
            val x = xAt(progress)
            drawLine(
                color = Color.White.copy(alpha = 0.9f),
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
        val left = pxRaw.coerceIn(0f, w)
        val right = exRaw.coerceIn(0f, w)
        if (right > left) {
            drawRoundRect(
                color = accent.copy(alpha = 0.5f),
                topLeft = Offset(left, 0f),
                size = Size(right - left, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

private fun waveBars(seed: String, count: Int): List<Float> {
    val random = Random(seed.hashCode())
    return List(count) { i ->
        val envelope = 0.45f + 0.55f * kotlin.math.sin(i * 0.31f).let { abs(it) }
        (0.25f + random.nextFloat() * 0.75f) * envelope
    }
}

private fun fmt(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
