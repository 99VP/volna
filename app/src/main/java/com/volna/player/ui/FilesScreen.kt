@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.volna.player.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.volna.player.R
import com.volna.player.data.LibraryTransferOptions
import com.volna.player.data.MediaFiles
import com.volna.player.data.Playlist
import com.volna.player.data.Track
import com.volna.player.player.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «Файлы»: локальная музыка, избранное/история и плейлисты.
 * Плейлист открывается поверх вкладок, без нижнего меню.
 */
@Composable
fun FilesScreen(
    vm: PlayerViewModel,
    active: Boolean,
    onPlaylistDetail: (Boolean, String?) -> Unit,
    onSearch: () -> Unit,
    onWatch: () -> Unit,
    onOpenWave: () -> Unit,
) {
    val tabsPager = rememberPagerState(initialPage = 1) { 3 }
    val scope = rememberCoroutineScope()
    var playlistOpen by remember { mutableStateOf(false) }
    var swipe by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active) {
        if (!active) {
            playlistOpen = false
            onPlaylistDetail(false, null)
        }
    }

    val swipeModifier = if (playlistOpen) {
        Modifier
    } else {
        Modifier.pointerInput(tabsPager.currentPage) {
            detectHorizontalDragGestures(
                onDragStart = { swipe = 0f },
                onHorizontalDrag = { _, amount -> swipe += amount },
                onDragEnd = {
                    if (swipe < -70f) {
                        if (tabsPager.currentPage < 2) {
                            scope.launch {
                                tabsPager.animateScrollToPage(tabsPager.currentPage + 1)
                            }
                        } else {
                            onOpenWave()
                        }
                    } else if (swipe > 70f && tabsPager.currentPage > 0) {
                        scope.launch {
                            tabsPager.animateScrollToPage(tabsPager.currentPage - 1)
                        }
                    }
                    swipe = 0f
                },
                onDragCancel = { swipe = 0f },
            )
        }
    }

    Column(Modifier.fillMaxSize().then(swipeModifier)) {
        if (!playlistOpen) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("Локальная", "Музыка", "Плейлисты").forEachIndexed { index, title ->
                    val selected = tabsPager.currentPage == index
                    val bg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(180),
                        label = "tabBg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(180),
                        label = "tabFg",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .clickable {
                                scope.launch { tabsPager.animateScrollToPage(index) }
                                if (index != 2) onPlaylistDetail(false, null)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            title,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge,
                            color = fg,
                        )
                    }
                }
            }
        }
        HorizontalPager(
            state = tabsPager,
            modifier = Modifier.weight(1f),
            userScrollEnabled = false,
        ) { page ->
            when (page) {
                0 -> LocalTab(vm)
                1 -> MusicTab(vm)
                else -> PlaylistsTab(
                    vm = vm,
                    active = active,
                    onDetailChange = { open, name ->
                        playlistOpen = open
                        onPlaylistDetail(open, name)
                    },
                    onSearch = onSearch,
                    onWatch = onWatch,
                )
            }
        }
    }
}

@Composable
private fun LocalTab(vm: PlayerViewModel) {
    val context = LocalContext.current
    val tracks by vm.localTracks.collectAsState()
    val hidden by vm.hiddenLocal.collectAsState()
    val loading by vm.loadingLocal.collectAsState()

    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { ok ->
        granted = ok
        if (ok) vm.loadLocal()
    }
    LaunchedEffect(granted) { if (granted) vm.loadLocal() }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_library),
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
            Text("Доступ к музыке", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Волна покажет аудиофайлы, которые лежат в памяти телефона.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = { launcher.launch(permission) }) { Text("Разрешить") }
        }
        return
    }

    var query by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Track?>(null) }
    var deleting by remember { mutableStateOf<Track?>(null) }
    var pendingDelete by remember { mutableStateOf<Track?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val track = pendingDelete
        pendingDelete = null
        if (result.resultCode == Activity.RESULT_OK) {
            track?.let { vm.onLocalDeleted(it) }
        }
    }

    fun deleteFromDevice(track: Track) {
        val uri = track.localUri?.let(Uri::parse) ?: return
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val request = MediaStore.createDeleteRequest(
                    context.contentResolver,
                    listOf(uri),
                )
                pendingDelete = track
                deleteLauncher.launch(
                    IntentSenderRequest.Builder(request.intentSender).build(),
                )
            }.onFailure {
                pendingDelete = null
                Toast.makeText(context, "Не удалось открыть удаление", Toast.LENGTH_SHORT).show()
            }
        } else {
            val deleted = runCatching {
                context.contentResolver.delete(uri, null, null)
            }.getOrDefault(0)
            if (deleted > 0) {
                vm.onLocalDeleted(track)
            } else {
                Toast.makeText(context, "Не удалось удалить файл", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val filtered = remember(tracks, query) {
        if (query.isBlank()) tracks else tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true)
        }
    }

    editing?.let { track ->
        LocalEditorScreen(
            vm = vm,
            track = track,
            onClose = { editing = null },
        )
    }

    if (loading && tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                placeholder = { Text("Поиск в локальной музыке") },
                singleLine = true,
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Локальная · ${filtered.size}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { vm.playTracks(filtered, 0) },
                    enabled = filtered.isNotEmpty(),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_play),
                        contentDescription = "Играть",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (tracks.isEmpty()) {
            item { EmptyHint("На телефоне не найдено музыки") }
        } else if (filtered.isEmpty()) {
            item { EmptyHint("Ничего не найдено") }
        }
        itemsIndexed(filtered, key = { _, t -> t.id }) { index, track ->
            LocalTrackRow(
                track = track,
                onPlay = { vm.playTracks(filtered, index) },
                onEdit = { editing = track },
                onHide = { deleting = track },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
        if (hidden.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                SectionHeader(
                    title = "Скрытое · ${hidden.size}",
                    onPlay = null,
                    expanded = showHidden,
                    onExpand = { showHidden = !showHidden },
                )
            }
            item {
                CurtainReveal(expanded = showHidden, count = hidden.size) { i ->
                    val track = hidden[i]
                    Column {
                        HiddenTrackRow(track = track, onRestore = { vm.restoreLocal(track) })
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }
    }

    deleting?.let { track ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить трек?") },
            text = {
                Text(
                    "«${track.title}» можно скрыть только в Волне или удалить файл с телефона.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    deleteFromDevice(track)
                }) { Text("Удалить полностью") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.hideLocal(track)
                    deleting = null
                }) { Text("Скрыть") }
            },
        )
    }
}

@Composable
private fun LocalTrackRow(
    track: Track,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onHide: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onPlay, onLongClick = onEdit)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolnaArtwork(
            model = track.artworkUri,
            isLocal = true,
            isCopy = track.isCopy,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            TrackSecondaryLine(track)
        }
        IconButton(onClick = onEdit) {
            Icon(
                painterResource(R.drawable.ic_edit),
                contentDescription = "Изменить",
                modifier = Modifier.size(19.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onHide) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = "Убрать из локальной",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HiddenTrackRow(track: Track, onRestore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolnaArtwork(
            model = track.artworkUri,
            isLocal = true,
            isCopy = track.isCopy,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            TrackSecondaryLine(track)
        }
        TextButton(onClick = onRestore) { Text("Вернуть") }
    }
}

@Composable
private fun MusicTab(vm: PlayerViewModel) {
    val favorites by vm.favorites.collectAsState()
    val history by vm.history.collectAsState()
    val dislikedTracks by vm.dislikedTracks.collectAsState()
    var favExpanded by remember { mutableStateOf(false) }
    var histExpanded by remember { mutableStateOf(false) }
    var dislikedExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var transferExport by remember { mutableStateOf<Boolean?>(null) }
    val transferOptions = LibraryTransferOptions(
        favorites = true,
        playlists = true,
        local = true,
        history = true,
        disliked = true,
        downloaded = true,
    )

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = vm.exportLibrary(transferOptions)
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(text.toByteArray(Charsets.UTF_8))
                        } ?: error("Нет доступа к файлу")
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "Сохранено в файл" else "Не удалось сохранить файл",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val message = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                            ?: error("Не удалось прочитать файл")
                        val result = vm.importLibrary(text, transferOptions)
                        val total = result.favorites + result.playlists + result.local +
                            result.history + result.disliked + result.downloaded
                        if (total == 0) {
                            "Всё уже есть, дубли не добавлены"
                        } else {
                            "Перенесено: избранное ${result.favorites}, " +
                                "плейлисты ${result.playlists}, история ${result.history}, " +
                                "дизлайки ${result.disliked}, скачанное ${result.downloaded}"
                        }
                    }.getOrElse { "Не удалось импортировать: ${it.message ?: "файл повреждён"}" }
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Перенос данных",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TransferButtons(
                    onExport = { transferExport = true },
                    onImport = { transferExport = false },
                )
            }
        }
        item {
            SectionHeader(
                title = "Избранное · ${favorites.size}",
                onPlay = if (favorites.isNotEmpty()) {
                    { vm.playTracks(favorites, 0) }
                } else {
                    null
                },
                expanded = favExpanded,
                onExpand = if (favorites.size > 3) {
                    { favExpanded = !favExpanded }
                } else {
                    null
                },
            )
        }
        if (favorites.isEmpty()) {
            item { EmptyHint("Пока нет избранного") }
        } else {
            itemsIndexed(favorites.take(3)) { index, track ->
                SimpleTrackRow(
                    track = track,
                    onClick = { vm.playTracks(favorites, index) },
                    onRemove = { vm.toggleFavorite(track) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
            if (favorites.size > 3) {
                item {
                    CurtainReveal(
                        expanded = favExpanded,
                        count = favorites.size - 3,
                    ) { i ->
                        val track = favorites[i + 3]
                        Column {
                            SimpleTrackRow(
                                track = track,
                                onClick = { vm.playTracks(favorites, i + 3) },
                                onRemove = { vm.toggleFavorite(track) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            SectionHeader(
                title = "История · ${if (history.size > 999) "999+" else history.size}",
                onPlay = null,
                action = if (history.isNotEmpty()) {
                    { TextButton(onClick = { vm.clearHistory() }) { Text("Очистить") } }
                } else {
                    null
                },
                expanded = histExpanded,
                onExpand = if (history.size > 3) {
                    { histExpanded = !histExpanded }
                } else {
                    null
                },
            )
        }
        if (history.isEmpty()) {
            item { EmptyHint("История пуста") }
        } else {
            val hist = history.take(60)
            itemsIndexed(hist.take(3)) { index, track ->
                SimpleTrackRow(
                    track = track,
                    onClick = { vm.playTracks(hist, index) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
            if (hist.size > 3) {
                item {
                    CurtainReveal(
                        expanded = histExpanded,
                        count = hist.size - 3,
                    ) { i ->
                        val track = hist[i + 3]
                        Column {
                            SimpleTrackRow(
                                track = track,
                                onClick = { vm.playTracks(hist, i + 3) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            SectionHeader(
                title = "Дизлайкнутые · ${dislikedTracks.size}",
                onPlay = null,
                expanded = dislikedExpanded,
                onExpand = if (dislikedTracks.isNotEmpty()) {
                    { dislikedExpanded = !dislikedExpanded }
                } else {
                    null
                },
            )
        }
        if (dislikedTracks.isEmpty()) {
            item { EmptyHint("Пока нет дизлайков") }
        } else {
            item {
                CurtainReveal(
                    expanded = dislikedExpanded,
                    count = dislikedTracks.size,
                ) { i ->
                    val track = dislikedTracks[i]
                    Column {
                        SimpleTrackRow(
                            track = track,
                            onClick = { vm.playTracks(dislikedTracks, i) },
                            onRemove = { vm.toggleDislike(track) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }
    }

    transferExport?.let { export ->
        AlertDialog(
            onDismissRequest = { transferExport = null },
            title = { Text(if (export) "Сохранить библиотеку" else "Перенести библиотеку") },
            text = {
                Text(
                    if (export) {
                        "В файл попадут избранное, плейлисты, история, дизлайки, " +
                            "скачанные треки и правки локальных файлов."
                    } else {
                        "Перенесёт избранное, плейлисты, историю, дизлайки, скачанные " +
                            "треки и правки локальных файлов. То, что уже есть, " +
                            "не продублируется. Подойдёт только файл, сохранённый Волной."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        transferExport = null
                        if (export) {
                            exportLauncher.launch("volna-backup.json")
                        } else {
                            importLauncher.launch(
                                arrayOf("application/json", "text/plain"),
                            )
                        }
                    },
                ) {
                    Text(if (export) "Сохранить" else "Выбрать файл")
                }
            },
            dismissButton = {
                TextButton(onClick = { transferExport = null }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun TransferButtons(onExport: () -> Unit, onImport: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TransferButton(up = true, label = "Экспорт", onClick = onExport)
        TransferButton(up = false, label = "Импорт", onClick = onImport)
    }
}

@Composable
private fun TransferButton(up: Boolean, label: String, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    Column(
        Modifier
            .width(82.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(24.dp, 20.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val stroke = 1.8.dp.toPx()
            drawLine(
                color = color,
                start = Offset(w * 0.18f, h - 1.dp.toPx()),
                end = Offset(w * 0.82f, h - 1.dp.toPx()),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            val top = h * 0.18f
            val bottom = h * 0.76f
            if (up) {
                drawLine(color, Offset(cx, bottom), Offset(cx, top), stroke, StrokeCap.Round)
                drawLine(
                    color,
                    Offset(cx, top),
                    Offset(cx - 4.5.dp.toPx(), top + 7.dp.toPx()),
                    stroke,
                    StrokeCap.Round,
                )
                drawLine(
                    color,
                    Offset(cx, top),
                    Offset(cx + 4.5.dp.toPx(), top + 7.dp.toPx()),
                    stroke,
                    StrokeCap.Round,
                )
            } else {
                drawLine(color, Offset(cx, top), Offset(cx, bottom), stroke, StrokeCap.Round)
                drawLine(
                    color,
                    Offset(cx, bottom),
                    Offset(cx - 4.5.dp.toPx(), bottom - 7.dp.toPx()),
                    stroke,
                    StrokeCap.Round,
                )
                drawLine(
                    color,
                    Offset(cx, bottom),
                    Offset(cx + 4.5.dp.toPx(), bottom - 7.dp.toPx()),
                    stroke,
                    StrokeCap.Round,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    onPlay: (() -> Unit)?,
    action: (@Composable () -> Unit)? = null,
    expanded: Boolean = false,
    onExpand: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (onExpand != null) {
                    Modifier.clickable(onClick = onExpand)
                } else {
                    Modifier
                },
            )
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (onPlay != null) {
            IconButton(onClick = onPlay) {
                Icon(
                    painterResource(R.drawable.ic_play),
                    contentDescription = "Играть",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        action?.invoke()
        if (onExpand != null) {
            IconButton(onClick = onExpand) {
                Icon(
                    painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                    contentDescription = if (expanded) "Свернуть" else "Развернуть",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SimpleTrackRow(
    track: Track,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = null)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolnaArtwork(
            model = track.artworkUri,
            isLocal = track.isLocal,
            isCopy = track.isCopy,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            TrackSecondaryLine(track)
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = "Убрать",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlaylistsTab(
    vm: PlayerViewModel,
    active: Boolean,
    onDetailChange: (Boolean, String?) -> Unit,
    onSearch: () -> Unit,
    onWatch: () -> Unit,
) {
    val playlists by vm.playlists.collectAsState()
    var selected by remember { mutableStateOf<Playlist?>(null) }
    var newName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Playlist?>(null) }
    var editing by remember { mutableStateOf<Playlist?>(null) }

    LaunchedEffect(active) {
        if (!active) {
            selected = null
            editing = null
            deleting = null
        }
    }
    LaunchedEffect(playlists) {
        selected = selected?.let { old -> playlists.firstOrNull { it.id == old.id } }
    }
    LaunchedEffect(selected) {
        onDetailChange(selected != null, selected?.name)
    }
    DisposableEffect(Unit) {
        onDispose { onDetailChange(false, null) }
    }

    val open = selected
    if (open != null) {
        PlaylistDetail(
            vm = vm,
            playlist = open,
            onBack = {
                selected = null
                onDetailChange(false, null)
            },
            onSearch = onSearch,
            onWatch = onWatch,
        )
        editing?.let { playlist ->
            PlaylistEditDialog(
                playlist = playlist,
                onDismiss = { editing = null },
                onSave = { name, art ->
                    vm.renamePlaylist(playlist.id, name)
                    vm.setPlaylistArtwork(playlist.id, art)
                    editing = null
                },
            )
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Новый плейлист") },
                    singleLine = true,
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            vm.createPlaylist(newName)
                            newName = ""
                        }
                    },
                ) { Text("Создать") }
            }
        }
        if (playlists.isEmpty()) {
            item { EmptyHint("Плейлистов пока нет") }
        }
        items(playlists, key = { it.id }) { playlist ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {
                            selected = playlist
                            onDetailChange(true, playlist.name)
                        },
                        onLongClick = { editing = playlist },
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistArtwork(playlist, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        playlist.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "${playlist.tracks.size} треков",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { editing = playlist }) {
                    Icon(
                        painterResource(R.drawable.ic_edit),
                        contentDescription = "Переименовать",
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { deleting = playlist }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = "Удалить плейлист",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }

    deleting?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить плейлист?") },
            text = { Text("«${playlist.name}» исчезнет, треки останутся в музыке.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePlaylist(playlist.id)
                    deleting = null
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Отмена") }
            },
        )
    }
    editing?.let { playlist ->
        PlaylistEditDialog(
            playlist = playlist,
            onDismiss = { editing = null },
            onSave = { name, art ->
                vm.renamePlaylist(playlist.id, name)
                vm.setPlaylistArtwork(playlist.id, art)
                editing = null
            },
        )
    }
}

@Composable
private fun PlaylistDetail(
    vm: PlayerViewModel,
    playlist: Playlist,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onWatch: () -> Unit,
) {
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().edgeSwipeBack { onBack() }) {
        Row(
            Modifier.fillMaxWidth().padding(start = 2.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
            }
            Text(
                playlist.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onWatch) {
                Icon(painterResource(R.drawable.ic_watch), contentDescription = "Просмотр")
            }
            IconButton(onClick = onSearch) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = "Поиск")
            }
        }
        Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            IconButton(
                onClick = { vm.playPlaylist(playlist) },
                enabled = playlist.tracks.isNotEmpty(),
            ) {
                Icon(
                    painterResource(R.drawable.ic_play),
                    contentDescription = "Играть",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (playlist.tracks.isEmpty()) {
            EmptyHint("Плейлист пуст. Добавьте треки кнопкой «+» в плеере.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(playlist.tracks, key = { _, t -> t.id }) { index, track ->
                    PlaylistTrackRow(
                        track = track,
                        onPlay = { vm.playTracks(playlist.tracks, index) },
                        onRemove = { vm.removeFromPlaylist(playlist.id, track) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PlaylistTrackRow(
    track: Track,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onPlay, onLongClick = null)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolnaArtwork(
            model = track.artworkUri,
            isLocal = track.isLocal,
            isCopy = track.isCopy,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            TrackSecondaryLine(track)
        }
        IconButton(onClick = onRemove) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = "Убрать из плейлиста",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlaylistEditDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit,
) {
    val context = LocalContext.current
    var name by remember(playlist.id) { mutableStateOf(playlist.name) }
    var art by remember(playlist.id) { mutableStateOf(playlist.artworkUri) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            MediaFiles.copyImage(context, uri, "playlist-${playlist.id}")?.let { art = it }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Плейлист") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlaylistArtwork(
                        playlist = playlist.copy(artworkUri = art),
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        TextButton(onClick = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }) { Text("Выбрать иконку") }
                        if (art != null) {
                            TextButton(onClick = { art = null }) { Text("Убрать иконку") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim().ifBlank { "Плейлист" }, art) },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
