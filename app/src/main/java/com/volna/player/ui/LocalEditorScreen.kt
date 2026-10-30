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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import com.volna.player.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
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

    LaunchedEffect(playing, player, trimStart, trimEnd) {
        while (playing && player != null) {
            val p = player ?: break
            position = p.currentPosition.toLong()
            if (trimEnd > trimStart && position >= trimEnd) {
                p.pause()
                playing = false
                p.seekTo(trimStart.toInt())
                position = trimStart
                break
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
                                Text("Подобрать")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Прослушать", style = MaterialTheme.typography.titleSmall)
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
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(fmt(trimStart), style = MaterialTheme.typography.labelSmall)
                        Text(fmt(trimEnd), style = MaterialTheme.typography.labelSmall)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                val p = player ?: return@IconButton
                                if (playing) {
                                    p.pause()
                                    playing = false
                                } else {
                                    if (position < trimStart || position >= trimEnd) {
                                        p.seekTo(trimStart.toInt())
                                        position = trimStart
                                    }
                                    p.start()
                                    playing = true
                                }
                            },
                        ) {
                            Icon(
                                painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                                contentDescription = "Играть",
                            )
                        }
                        LineSlider(
                            value = position.coerceIn(0L, duration).toFloat(),
                            valueRange = 0f..duration.toFloat(),
                            onValueChange = {
                                position = it.toLong()
                                player?.seekTo(position.toInt())
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                val cut = position.coerceIn(trimStart, trimEnd)
                                if (cut > trimStart && cut < trimEnd) {
                                    cuts = (cuts + cut).distinct().sorted()
                                }
                            },
                            enabled = duration > 0 &&
                                position > trimStart + 1000L &&
                                position < trimEnd - 1000L,
                        ) { Text("Флажок") }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(fmt(position), style = MaterialTheme.typography.labelSmall)
                        Text(fmt(duration), style = MaterialTheme.typography.labelSmall)
                    }
                    if (cuts.isNotEmpty()) {
                        Text(
                            "Флажки делят трек на части при нарезке",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        cuts.forEachIndexed { index, cut ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Флажок ${index + 1}: ${fmt(cut)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { cuts = cuts.filterNot { it == cut } },
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = "Убрать флажок",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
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
                            if (cuts.isEmpty()) {
                                vm.createLocalCopy(
                                    track = track,
                                    title = title,
                                    artist = artist,
                                    artworkUri = cover,
                                    trimStartMs = trimStart,
                                    trimEndMs = trimEnd,
                                )
                            } else {
                                vm.createLocalSlices(
                                    track = track,
                                    title = title,
                                    artist = artist,
                                    artworkUri = cover,
                                    trimStartMs = trimStart,
                                    trimEndMs = trimEnd,
                                    cutsMs = cuts,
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
                                if (cuts.isEmpty()) "Создать копию" else "Нарезать",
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
) {
    val accent = MaterialTheme.colorScheme.primary
    val flag = MaterialTheme.colorScheme.error
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    var dragging by remember { mutableStateOf(-1) }
    val startF = if (durationMs > 0) trimStartMs.toFloat() / durationMs else 0f
    val endF = if (durationMs > 0) trimEndMs.toFloat() / durationMs else 1f
    val liveStart by rememberUpdatedState(startF)
    val liveEnd by rememberUpdatedState(endF)
    val liveDuration by rememberUpdatedState(durationMs)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(126.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val sx = size.width * liveStart
                        val ex = size.width * liveEnd
                        dragging = if (abs(offset.x - sx) <= abs(offset.x - ex)) 0 else 1
                    },
                    onDragEnd = { dragging = -1 },
                    onDragCancel = { dragging = -1 },
                    onHorizontalDrag = { change, _ ->
                        val duration = liveDuration
                        if (duration <= 0L) return@detectHorizontalDragGestures
                        val f = (change.position.x / size.width).coerceIn(0f, 1f)
                        val ms = (f * duration).toLong()
                        if (dragging == 0) onTrimStart(ms) else onTrimEnd(ms)
                    },
                )
            },
    ) {
        val w = size.width
        val h = size.height
        val pad = 10.dp.toPx()
        val barW = (w - pad * 2f) / (bars.size * 1.7f)
        val mid = h / 2f
        val maxH = h * 0.34f
        val seconds = (durationMs / 1000L).coerceAtLeast(1L)
        for (s in 1 until seconds.toInt()) {
            val gx = w * s / seconds.toFloat()
            drawLine(
                color = grid,
                start = Offset(gx, 0f),
                end = Offset(gx, h),
                strokeWidth = 1.dp.toPx(),
            )
        }
        for (i in bars.indices) {
            val x = pad + i * (barW * 1.7f)
            val barH = (bars[i] * maxH).coerceAtLeast(3.dp.toPx())
            val inRange = bars.size > 0 &&
                (i.toFloat() / bars.size) >= startF &&
                (i.toFloat() / bars.size) <= endF
            drawLine(
                color = if (inRange) accent else muted,
                start = Offset(x, mid - barH),
                end = Offset(x, mid + barH),
                strokeWidth = barW,
                cap = StrokeCap.Round,
            )
        }
        val px = startF * w
        val ex = endF * w
        drawRect(
            color = Color.Black.copy(alpha = 0.22f),
            topLeft = Offset(0f, 0f),
            size = Size(px.coerceAtLeast(0f), h),
        )
        drawRect(
            color = Color.Black.copy(alpha = 0.22f),
            topLeft = Offset(ex, 0f),
            size = Size((w - ex).coerceAtLeast(0f), h),
        )
        drawLine(
            color = accent,
            start = Offset(px, 0f),
            end = Offset(px, h),
            strokeWidth = 2.dp.toPx(),
        )
        drawLine(
            color = accent,
            start = Offset(ex, 0f),
            end = Offset(ex, h),
            strokeWidth = 2.dp.toPx(),
        )
        drawCircle(accent, 5.dp.toPx(), Offset(px, h / 2f))
        drawCircle(accent, 5.dp.toPx(), Offset(ex, h / 2f))
        if (durationMs > 0L) {
            for (cut in cutsMs) {
                if (cut < trimStartMs || cut > trimEndMs) continue
                val x = (cut.toFloat() / durationMs).coerceIn(0f, 1f) * w
                drawLine(
                    color = flag,
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1.5.dp.toPx(),
                )
                drawCircle(flag, 3.5.dp.toPx(), Offset(x, 4.dp.toPx()))
            }
        }
        if (progress in startF..endF) {
            drawLine(
                color = Color.White.copy(alpha = 0.9f),
                start = Offset(progress * w, 0f),
                end = Offset(progress * w, h),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
        drawRoundRect(
            color = accent.copy(alpha = 0.5f),
            topLeft = Offset(px, 0f),
            size = Size((ex - px).coerceAtLeast(0f), h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
            style = Stroke(width = 1.dp.toPx()),
        )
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
