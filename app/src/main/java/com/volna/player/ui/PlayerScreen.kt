@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.volna.player.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import coil.annotation.ExperimentalCoilApi
import coil.compose.AsyncImage
import coil.imageLoader
import com.volna.player.R
import com.volna.player.BuildConfig
import com.volna.player.data.GameStore
import com.volna.player.data.LibraryStore
import com.volna.player.data.Playlist
import com.volna.player.data.CacheManager
import com.volna.player.data.OnlineRepository
import com.volna.player.data.SettingsStore
import com.volna.player.data.Track
import com.volna.player.net.BypassState
import com.volna.player.net.ProxyRuntime
import com.volna.player.player.PlayerViewModel
import com.volna.player.player.QueueEntry
import com.volna.player.player.TrendFolder
import com.volna.player.ui.theme.VolnaPalette
import com.volna.player.ui.theme.VolnaPalettes
import com.volna.player.ui.theme.ThemeReveal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================ ПЛЕЕР ============================

@Composable
fun PlayerScreen(vm: PlayerViewModel) {
    val now by vm.now.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val position by vm.position.collectAsState()
    val duration by vm.duration.collectAsState()
    val seekable by vm.seekable.collectAsState()
    val queue by vm.queue.collectAsState()
    val currentIndex by vm.currentIndex.collectAsState()
    val shuffle by vm.shuffle.collectAsState()
    val repeat by vm.repeat.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val dislikedTracks by vm.disliked.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val artworkScale by SettingsStore.artworkScale.collectAsState()
    val downloaded by vm.downloaded.collectAsState()
    val downloadTrackId by vm.downloadTrackId.collectAsState()
    val similarLoading by vm.similarLoading.collectAsState()
    val similarActive by vm.similarActive.collectAsState()
    val playerError by vm.playerError.collectAsState()
    val lyrics by vm.lyrics.collectAsState()
    val lyricsLoading by vm.lyricsLoading.collectAsState()
    val lyricsError by vm.lyricsError.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }

    val current = now?.let { vm.currentTrack() }
    val isFav = current != null && favorites.any { LibraryStore.sameTrack(it, current) }
    val isDownloaded = current != null && if (current.isLocal) {
        current.localUri != null && downloaded.values.any { it == current.localUri }
    } else {
        downloaded.containsKey(current.pageUrl ?: current.streamUrl ?: current.id)
    }
    val downloading = current != null && downloadTrackId == current.id
    val inAnyPlaylist = current != null && playlists.any { p ->
        p.tracks.any { LibraryStore.sameTrack(it, current) }
    }
    var addTrack by remember { mutableStateOf<Track?>(null) }
    val confirmRemoveDownload by vm.confirmRemoveDownload.collectAsState()

    var collapsed by remember { mutableStateOf(false) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val swipe = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onVerticalDrag = { _, dy -> dragAccum += dy },
            onDragEnd = {
                if (dragAccum < -30f) collapsed = true
                else if (dragAccum > 30f) collapsed = false
                dragAccum = 0f
            },
            onDragCancel = { dragAccum = 0f },
        )
    }

    val listState = rememberLazyListState()
    val nested = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // Свайп вверх, когда очередь уже внизу -> свернуть
            if (available.y < 0f && !collapsed && !listState.canScrollForward) {
                collapsed = true
                return Offset(0f, available.y)
            }
            // Свайп вниз, когда очередь вверху -> развернуть
            if (available.y > 0f && collapsed && !listState.canScrollBackward) {
                collapsed = false
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(swipe)
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
        }

        playerError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                textAlign = TextAlign.Center,
            )
        }

        AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically(animationSpec = tween(420)) + fadeIn(animationSpec = tween(420)),
            exit = shrinkVertically(animationSpec = tween(420)) + fadeOut(animationSpec = tween(420)),
        ) {
            Column(
                Modifier.then(swipe).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val artFraction = (0.56f * artworkScale).coerceIn(0.36f, 0.82f)
                val halo = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                Box(
                    Modifier
                        .fillMaxWidth(artFraction)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(26.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    halo,
                                    Color.Transparent,
                                ),
                                radius = size.minDimension * 0.72f,
                            ),
                        )
                    }
                    VolnaArtwork(
                        model = now?.artworkUri,
                        isLocal = current?.isLocal == true,
                        isCopy = current?.isCopy == true,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                            .clip(RoundedCornerShape(22.dp)),
                    )
                }
                Spacer(Modifier.height(12.dp))
                MarqueeTitle(
                    text = now?.title ?: "Ничего не играет",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onLongPress = {
                                    vm.loadLyrics()
                                    showLyrics = true
                                },
                            )
                        },
                )
                if (!now?.artist.isNullOrBlank()) {
                    Text(
                        now?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedLikeButton(
                        isFavorite = isFav,
                        enabled = current != null,
                        onClick = { current?.let { vm.toggleFavorite(it) } },
                    )
                    AnimatedDislikeButton(
                        disliked = current != null &&
                            OnlineRepository.signature(current) in dislikedTracks,
                        enabled = current != null,
                        onClick = { current?.let { vm.toggleDislike(it) } },
                    )
                    SimilarButton(
                        animating = similarLoading,
                        highlighted = similarLoading || similarActive,
                        enabled = current != null,
                        onClick = { vm.toggleSimilar() },
                        modifier = Modifier.onGloballyPositioned {
                            val center = it.boundsInRoot().center
                            if (TipAnchors.stars.value != center) {
                                TipAnchors.stars.value = center
                            }
                        },
                    )
                    AnimatedPlaylistButton(
                        added = inAnyPlaylist,
                        enabled = current != null,
                        onClick = { addTrack = current },
                    )
                    AnimatedDownloadButton(
                        downloading = downloading,
                        downloaded = isDownloaded,
                        enabled = current != null,
                        onClick = { vm.downloadCurrent() },
                    )
                }

                WaveSeekBar(position, duration, seekable, { vm.seekTo(it) }, playing = isPlaying)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(position), style = MaterialTheme.typography.labelSmall)
                    Text(formatTime(duration), style = MaterialTheme.typography.labelSmall)
                }
                PlayerControls(vm, isPlaying, shuffle, repeat, compact = false)
            }
        }

        AnimatedVisibility(
            visible = collapsed,
            enter = expandVertically(animationSpec = tween(420)) + fadeIn(animationSpec = tween(420)),
            exit = shrinkVertically(animationSpec = tween(420)) + fadeOut(animationSpec = tween(420)),
        ) {
            Column(Modifier.fillMaxWidth().then(swipe)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedLikeButton(
                        isFavorite = isFav,
                        enabled = current != null,
                        onClick = { current?.let { vm.toggleFavorite(it) } },
                    )
                    AnimatedDislikeButton(
                        disliked = current != null &&
                            OnlineRepository.signature(current) in dislikedTracks,
                        enabled = current != null,
                        onClick = { current?.let { vm.toggleDislike(it) } },
                    )
                    Spacer(Modifier.weight(1f))
                    VolnaArtwork(
                        model = now?.artworkUri,
                        isLocal = current?.isLocal == true,
                        isCopy = current?.isCopy == true,
                        modifier = Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)),
                    )
                    Spacer(Modifier.weight(1f))
                    AnimatedPlaylistButton(
                        added = inAnyPlaylist,
                        enabled = current != null,
                        onClick = { addTrack = current },
                    )
                    AnimatedDownloadButton(
                        downloading = downloading,
                        downloaded = isDownloaded,
                        enabled = current != null,
                        onClick = { vm.downloadCurrent() },
                    )
                }
                WaveSeekBar(position, duration, seekable, { vm.seekTo(it) }, compact = true, playing = isPlaying)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(position), style = MaterialTheme.typography.labelSmall)
                    Text(formatTime(duration), style = MaterialTheme.typography.labelSmall)
                }
                PlayerControls(vm, isPlaying, shuffle, repeat, compact = true)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Очередь",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (queue.isNotEmpty()) {
                Text(
                    "${queue.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(nested),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
        ) {
            itemsIndexed(queue) { index, entry ->
                QueueRow(
                    index = index,
                    isCurrent = index == currentIndex,
                    entry = entry,
                    onPlay = { vm.playQueueIndex(index) },
                    onRemove = { vm.removeFromQueue(index) },
                )
                if (index < queue.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
                    )
                }
            }
        }
    }

    addTrack?.let { track ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { addTrack = null },
            onCreate = { name -> vm.createPlaylist(name) },
            onToggle = { id -> vm.toggleInPlaylist(id, track) },
            contains = { id ->
                playlists.firstOrNull { it.id == id }
                    ?.tracks?.any { LibraryStore.sameTrack(it, track) } == true
            },
        )
    }

    confirmRemoveDownload?.let { track ->
        AlertDialog(
            onDismissRequest = { vm.dismissRemoveDownload() },
            title = { Text("Удалить скачанную копию?") },
            text = {
                Text(
                    "Файл «${track.title}» будет удалён из Музыка/Волна. " +
                        "Это действие нельзя отменить.",
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmRemoveDownload() }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissRemoveDownload() }) { Text("Отмена") }
            },
        )
    }

    if (showLyrics) {
        Dialog(onDismissRequest = {
            showLyrics = false
            vm.clearLyrics()
        }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Текст песни",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            showLyrics = false
                            vm.clearLyrics()
                        }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = "Закрыть")
                        }
                    }
                    TextButton(onClick = { vm.addSimilarByMeaning() }) {
                        Text("Похожие по смыслу")
                    }
                    when {
                        lyricsLoading -> Box(
                            Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                        lyricsError != null -> Text(
                            lyricsError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        else -> Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                lyrics.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun PlayerControls(
    vm: PlayerViewModel,
    isPlaying: Boolean,
    shuffle: Boolean,
    repeat: Int,
    compact: Boolean,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!compact) {
            ShuffleButton(
                active = shuffle,
                onClick = { vm.toggleShuffle() },
            )
        }
        AnimatedSkipButton(forward = false, onClick = { vm.previous() })
        FilledIconButton(
            onClick = { vm.togglePlayPause() },
            modifier = Modifier.size(if (compact) 46.dp else 56.dp),
        ) {
            Icon(
                painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = "Играть/пауза",
                modifier = Modifier.size(if (compact) 26.dp else 30.dp),
            )
        }
        AnimatedSkipButton(forward = true, onClick = { vm.next() })
        if (!compact) {
            IconButton(onClick = { vm.cycleRepeat() }) {
                Icon(
                    painterResource(if (repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat),
                    contentDescription = "Повтор",
                    tint = if (repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    index: Int,
    isCurrent: Boolean,
    entry: QueueEntry,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                else Color.Transparent,
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (isCurrent) "♪" else "${index + 1}",
            modifier = Modifier.width(24.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VolnaArtwork(
            model = entry.artworkUri,
            isLocal = entry.isLocal,
            isCopy = entry.isCopy,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (entry.artist.isNotBlank()) {
                Text(
                    entry.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = "Убрать из очереди",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Полоса прогресса: прошедшее - длинная анимированная волна, оставшееся - прямая. */
@Composable
private fun WaveSeekBar(
    positionMs: Long,
    durationMs: Long,
    seekable: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    playing: Boolean = true,
) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)

    // Волна бежит только пока играет музыка, в паузе не тратим кадры.
    val phase = if (playing) {
        val transition = rememberInfiniteTransition(label = "wave")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(durationMillis = 1600, easing = LinearEasing)),
            label = "phase",
        )
        value
    } else {
        0f
    }

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var pull by remember { mutableFloatStateOf(0f) }
    val duration = durationMs.coerceAtLeast(0L)
    val progress = if (duration > 0) (positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val liveProgress = rememberUpdatedState(progress)
    val settled by animateFloatAsState(
        targetValue = if (dragging) dragFraction else progress,
        animationSpec = if (dragging) {
            tween(0)
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 420f)
        },
        label = "seekSettle",
    )
    val shown = when {
        dragging -> dragFraction
        seekable -> progress
        else -> settled
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 20.dp else 26.dp)
            .pointerInput(duration, seekable) {
                detectTapGestures { offset ->
                    if (duration > 0 && seekable) {
                        onSeek(((offset.x / size.width).coerceIn(0f, 1f) * duration).toLong())
                    }
                }
            }
            .pointerInput(duration, seekable) {
                fun fraction(x: Float) = (x / size.width).coerceIn(0f, 1f)
                fun elastic(raw: Float, base: Float) =
                    (base + (raw - base) * 0.22f).coerceIn(0f, 1f)

                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val raw = fraction(offset.x)
                        val base = liveProgress.value
                        dragging = true
                        pull = abs(raw - base)
                        dragFraction = if (seekable) raw else elastic(raw, base)
                    },
                    onHorizontalDrag = { change, _ ->
                        val raw = fraction(change.position.x)
                        val base = liveProgress.value
                        pull = abs(raw - base)
                        dragFraction = if (seekable) raw else elastic(raw, base)
                    },
                    onDragEnd = {
                        val target = dragFraction
                        dragging = false
                        pull = 0f
                        if (seekable && duration > 0) onSeek((target * duration).toLong())
                    },
                    onDragCancel = {
                        dragging = false
                        pull = 0f
                    },
                )
            },
    ) {
        val cy = size.height / 2f
        val playedX = size.width * shown
        val stroke = if (compact) 3f else 4f
        // Если перемотка недоступна, полоса слегка подаётся за пальцем.
        val stretch = if (!seekable) 1f + pull * 2.2f else 1f

        if (playedX > 1f) {
            val amp = size.height * 0.2f * stretch
            val wavelength = 120f
            val fade = 40f
            val path = Path()
            var x = 0f
            path.moveTo(0f, cy)
            while (x <= playedX) {
                // гасим амплитуду у обоих краёв, чтобы вход и выход были плавными
                val taperStart = (x / fade).coerceIn(0f, 1f)
                val taperEnd = ((playedX - x) / fade).coerceIn(0f, 1f)
                val taper = minOf(taperStart, taperEnd)
                val y = cy + amp * taper * sin((x / wavelength) * 2.0 * PI + phase).toFloat()
                path.lineTo(x, y)
                x += 2f
            }
            path.lineTo(playedX, cy)
            drawPath(path, color = accent, style = Stroke(width = stroke, cap = StrokeCap.Round))
        }

        if (playedX < size.width) {
            drawLine(
                color = muted,
                start = Offset(playedX, cy),
                end = Offset(size.width, cy),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onToggle: (String) -> Unit,
    contains: (String) -> Boolean,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("В плейлист", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                if (playlists.isEmpty()) {
                    Text(
                        "Плейлистов пока нет",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    LazyRow(Modifier.fillMaxWidth()) {
                        items(playlists) { playlist ->
                            val selected = contains(playlist.id)
                            FilterChip(
                                selected = selected,
                                onClick = { onToggle(playlist.id) },
                                label = { Text(playlist.name) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text("Новый плейлист") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            if (name.isNotBlank()) {
                                onCreate(name)
                                name = ""
                            }
                        },
                        enabled = name.isNotBlank(),
                    ) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = "Создать")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
}

