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
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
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
import com.volna.player.net.XrayCore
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
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================ ПОИСК (окошко сверху) ============================

@Composable
fun SearchOverlay(vm: PlayerViewModel, onDismiss: () -> Unit, onPlayed: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var source by remember { mutableIntStateOf(-1) }
    val results by vm.searchResults.collectAsState()
    val searching by vm.searching.collectAsState()
    val error by vm.searchError.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    fun doSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        if (OnlineRepository.linkFromInput(q) != null) {
            vm.playLink(q) { ok -> if (ok) onPlayed() }
        } else {
            vm.search(q, source)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(12.dp)
            .pointerInput(Unit) { detectTapGestures { } },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
    ) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                        modifier = Modifier.weight(1f).focusRequester(focusRequester),
                        decorationBox = { inner ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(28.dp))
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                        shape = RoundedCornerShape(28.dp),
                                    )
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                            ) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Найти",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                    IconButton(onClick = { doSearch() }) {
                        Icon(
                            painterResource(R.drawable.ic_search),
                            contentDescription = "Найти",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = source == -1,
                        onClick = { source = -1 },
                        label = { Text("Все") },
                    )
                    FilterChip(
                        selected = source == 0,
                        onClick = { source = 0 },
                        label = { Text("YouTube") },
                    )
                    FilterChip(
                        selected = source == 1,
                        onClick = { source = 1 },
                        label = { Text("SoundCloud") },
                    )
                }
                if (searching) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                AnimatedVisibility(
                    visible = results.isNotEmpty(),
                    enter = fadeIn(tween(240)),
                    exit = fadeOut(tween(120)),
                ) {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp)) {
                            itemsIndexed(results) { index, track ->
                                Column(Modifier.animateItem()) {
                                    TrackRow(track) {
                                        vm.playFromSearch(results, index)
                                        onPlayed()
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
}

// ============================ ТРЕНДЫ ============================

@Composable
fun TrendingScreen(vm: PlayerViewModel) {
    val folders = vm.trendFolders
    val tracksMap by vm.trendTracks.collectAsState()
    val loading by vm.trendLoading.collectAsState()
    var selected by remember { mutableStateOf<TrendFolder?>(null) }

    BackHandler(enabled = selected != null) { selected = null }

    LaunchedEffect(Unit) {
        folders.filter { it.id != "recommended" }.forEach { vm.loadTrend(it.id) }
    }

    val open = selected
    if (open != null) {
        if (open.id == "recommended") {
            MoodHubScreen(vm, onBack = { selected = null })
            return
        }
        val list = tracksMap[open.id].orEmpty()
        val isLoading = open.id in loading
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { selected = null }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Text(open.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            when {
                isLoading && list.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                list.isEmpty() -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("Не удалось загрузить", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { vm.loadTrend(open.id, force = true) }) {
                        Text("Обновление")
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Row(
                            Modifier.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { vm.playTracks(list, 0) }) { Text("Играть все") }
                            TextButton(onClick = { vm.loadTrend(open.id, force = true) }) {
                                Text("Обновление")
                            }
                        }
                    }
                    itemsIndexed(list) { index, track ->
                        TrackRow(track) { vm.playTracks(list, index) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        items(folders, key = { it.id }) { folder ->
            val list = tracksMap[folder.id].orEmpty()
            val isLoading = folder.id in loading
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { selected = folder }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(
                        when (folder.id) {
                            "charts" -> R.drawable.ic_trending
                            "trending" -> R.drawable.ic_wave
                            else -> R.drawable.ic_mood_calm
                        },
                    ),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(folder.title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (folder.id == "recommended") {
                            folder.subtitle
                        } else if (isLoading) {
                            "Загрузка..."
                        } else {
                            "${folder.subtitle} · ${list.size}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { vm.loadTrend(folder.id, force = true) }) {
                    Icon(
                        painterResource(R.drawable.ic_refresh),
                        contentDescription = "Обновить",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

// ============================ МОЯ ВОЛНА ============================

@Composable
fun WaveScreen(vm: PlayerViewModel) {
    val tracks by vm.wave.collectAsState()
    val loading by vm.loadingWave.collectAsState()
    val local by vm.waveLocal.collectAsState()

    LaunchedEffect(Unit) { if (tracks.isEmpty()) vm.loadWave() }

    Column(Modifier.fillMaxSize()) {
        when {
            loading && tracks.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            tracks.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Добавь любимые треки в избранное — соберу волну по ним. " +
                            "Без сети волна собирается из музыки на телефоне.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                        textAlign = TextAlign.Center,
                    )
                    IconButton(
                        onClick = { vm.loadWave() },
                        enabled = !loading,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_refresh),
                            contentDescription = "Обновить",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                if (local) {
                    item {
                        Text(
                            "Офлайн: собрано из музыки на телефоне",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
                item {
                    Text(
                        "По твоему избранному",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                item {
                    Row(
                        Modifier.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { vm.playTracks(tracks, 0) }) { Text("Играть") }
                        IconButton(
                            onClick = { vm.loadWave() },
                            enabled = !loading,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = "Обновить",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                itemsIndexed(tracks) { index, track ->
                    TrackRow(track) { vm.playTracks(tracks, index) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        }
    }
}

// ============================ СТРОКА ТРЕКА ============================

@Composable
fun VolnaArtwork(
    model: Any?,
    isLocal: Boolean,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (isLocal) R.drawable.ic_launcher_foreground else R.drawable.ic_wave),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxSize(0.5f),
        )
        AsyncImage(
            model = model,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale,
        )
    }
}

@Composable
private fun TrackRow(
    track: Track,
    onRemove: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolnaArtwork(
            model = track.artworkUri,
            isLocal = track.isLocal,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (track.subtitle.isNotBlank()) {
                Text(
                    track.subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = "Убрать",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (track.durationMs > 0) {
            Text(
                formatTime(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
