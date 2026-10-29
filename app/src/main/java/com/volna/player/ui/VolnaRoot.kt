@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.volna.player.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.volna.player.BuildConfig
import com.volna.player.R
import com.volna.player.net.ProxyRuntime
import com.volna.player.player.PlayerViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val FILES_PAGE = 0
private const val WAVE_PAGE = 1
private const val PLAYER_PAGE = 2
private const val TRENDS_PAGE = 3
private const val WATCH_PAGE = 4

/** Ссылка на видео из volna://watch. */
data class WatchLink(
    val url: String?,
    val positionMs: Long = 0L,
)

@Composable
fun VolnaRoot(
    initialWatch: WatchLink? = null,
    onWatchConsumed: () -> Unit = {},
) {
    val vm: PlayerViewModel = viewModel()
    val context = LocalContext.current
    var showSearch by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var playlistDetail by remember { mutableStateOf<String?>(null) }
    var miniAddTrack by remember { mutableStateOf<com.volna.player.data.Track?>(null) }
    var watchFullscreenMode by remember { mutableStateOf(WatchFullscreenMode.NORMAL) }
    val watchFullscreen = watchFullscreenMode != WatchFullscreenMode.NORMAL
    val toastMsg by vm.toast.collectAsState()
    val updateInfo by vm.updateInfo.collectAsState()
    val updateProgress by vm.updateProgress.collectAsState()
    val updateDismissed by vm.updateDismissed.collectAsState()
    val playlists by vm.playlists.collectAsState()

    val pagerState = rememberPagerState(initialPage = PLAYER_PAGE) { 5 }
    val scope = rememberCoroutineScope()
    val activity = context as? Activity

    LaunchedEffect(watchFullscreenMode) {
        val a = activity ?: return@LaunchedEffect
        a.requestedOrientation = when (watchFullscreenMode) {
            WatchFullscreenMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            WatchFullscreenMode.PORTRAIT,
            WatchFullscreenMode.NORMAL,
            -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val controller = WindowCompat.getInsetsController(a.window, a.window.decorView)
        if (watchFullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val a = activity ?: return@onDispose
            a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            WindowCompat.getInsetsController(a.window, a.window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // при возврате в приложение перечитываем избранное/историю (лайк мог быть из уведомления)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.reloadLibrary()
                // Проверяем VPN и заново поднимаем локальный обход, если нужно.
                ProxyRuntime.refresh(context)
                vm.refreshUpdateDownloadState()
                vm.retryPendingInstall()
                vm.checkForUpdates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = showSearch) { showSearch = false }
    BackHandler(enabled = showSettings) { showSettings = false }
    BackHandler(enabled = !watchFullscreen && pagerState.currentPage == WATCH_PAGE) {
        scope.launch { pagerState.scrollToPage(PLAYER_PAGE) }
    }
    BackHandler(enabled = watchFullscreen) { watchFullscreenMode = WatchFullscreenMode.NORMAL }

    LaunchedEffect(Unit) {
        ProxyRuntime.refresh(context)
        vm.checkForUpdates()
    }

    LaunchedEffect(showSettings) {
        if (showSettings) {
            vm.refreshUpdateDownloadState()
            vm.checkForUpdates(force = true)
        }
    }

    LaunchedEffect(initialWatch) {
        val link = initialWatch ?: return@LaunchedEffect
        if (!link.url.isNullOrBlank()) vm.setWatch(link.url, link.positionMs)
        pagerState.scrollToPage(WATCH_PAGE)
        onWatchConsumed()
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != WATCH_PAGE) watchFullscreenMode = WatchFullscreenMode.NORMAL
    }

    LaunchedEffect(toastMsg) {
        val m = toastMsg
        if (m != null) {
            runCatching { Toast.makeText(context, m, Toast.LENGTH_SHORT).show() }
            vm.clearToast()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(Modifier.fillMaxSize()) {
            if (showSettings) {
                SettingsScreen(vm = vm, onBack = { showSettings = false })
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (!watchFullscreen && playlistDetail == null) {
                            Column {
                                MiniPlayer(
                                    vm = vm,
                                    onExpand = {
                                        scope.launch { pagerState.scrollToPage(PLAYER_PAGE) }
                                    },
                                    onAddToPlaylist = { miniAddTrack = it },
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                ) {
                                    val page = pagerState.currentPage
                                    val labelStyle = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 0.sp,
                                    )
                                    NavigationBarItem(
                                        selected = page == FILES_PAGE,
                                        onClick = { scope.launch { pagerState.scrollToPage(FILES_PAGE) } },
                                        icon = {
                                            Icon(
                                                painterResource(R.drawable.ic_library),
                                                null,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        },
                                        label = { Text("Файлы", maxLines = 1, softWrap = false, style = labelStyle) },
                                    )
                                    NavigationBarItem(
                                        selected = page == WAVE_PAGE,
                                        onClick = { scope.launch { pagerState.scrollToPage(WAVE_PAGE) } },
                                        icon = {
                                            Icon(
                                                painterResource(R.drawable.ic_wave),
                                                null,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        },
                                        label = { Text("Волна", maxLines = 1, softWrap = false, style = labelStyle) },
                                    )
                                    NavigationBarItem(
                                        selected = page == PLAYER_PAGE || page == WATCH_PAGE,
                                        onClick = { scope.launch { pagerState.scrollToPage(PLAYER_PAGE) } },
                                        icon = {
                                            Icon(
                                                painterResource(R.drawable.ic_play),
                                                null,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        },
                                        label = { Text("Плеер", maxLines = 1, softWrap = false, style = labelStyle) },
                                    )
                                    NavigationBarItem(
                                        selected = page == TRENDS_PAGE,
                                        onClick = { scope.launch { pagerState.scrollToPage(TRENDS_PAGE) } },
                                        icon = {
                                            Icon(
                                                painterResource(R.drawable.ic_trending),
                                                null,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        },
                                        label = { Text("Тренды", maxLines = 1, softWrap = false, style = labelStyle) },
                                    )
                                    NavigationBarItem(
                                        selected = showSettings,
                                        onClick = { showSettings = true },
                                        icon = {
                                            Icon(
                                                painterResource(R.drawable.ic_settings),
                                                contentDescription = "Настройки",
                                                modifier = Modifier.size(22.dp),
                                                tint = if (showSettings) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                },
                                            )
                                        },
                                        label = {
                                            Text(
                                                "Настройки",
                                                maxLines = 1,
                                                softWrap = false,
                                                style = labelStyle,
                                                color = if (showSettings) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                },
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    Column(Modifier.padding(padding).fillMaxSize()) {
                        if (!watchFullscreen && playlistDetail == null) {
                            Header(
                                showBack = pagerState.currentPage != PLAYER_PAGE,
                                onBack = { scope.launch { pagerState.scrollToPage(PLAYER_PAGE) } },
                                onSearch = { showSearch = true },
                                onWatch = {
                                    showSearch = false
                                    scope.launch { pagerState.scrollToPage(WATCH_PAGE) }
                                },
                                onShare = {
                                    val url = vm.currentTrack()?.pageUrl
                                    if (url.isNullOrBlank()) {
                                        Toast.makeText(context, "Нечем поделиться", Toast.LENGTH_SHORT).show()
                                    } else {
                                        runCatching {
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, url)
                                            }
                                            context.startActivity(Intent.createChooser(send, "Поделиться"))
                                        }
                                    }
                                },
                                isWatch = pagerState.currentPage == WATCH_PAGE,
                            )
                        }
                        val info = updateInfo
                        if (info != null && info.buildId.ifBlank { info.version } != updateDismissed) {
                            UpdateBanner(
                                info = info,
                                progress = updateProgress,
                                onDismiss = { vm.dismissUpdate() },
                                onUpdate = { vm.downloadAndInstallUpdate() },
                                onOpenSettings = { showSettings = true },
                            )
                        }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                            userScrollEnabled = playlistDetail == null,
                        ) { page ->
                            when (page) {
                                FILES_PAGE -> FilesScreen(
                                    vm = vm,
                                    active = pagerState.currentPage == FILES_PAGE,
                                    onPlaylistDetail = { open, name ->
                                        playlistDetail = if (open) name else null
                                    },
                                    onSearch = { showSearch = true },
                                    onWatch = {
                                        showSearch = false
                                        playlistDetail = null
                                        scope.launch { pagerState.scrollToPage(WATCH_PAGE) }
                                    },
                                )
                                WAVE_PAGE -> WaveScreen(vm)
                                PLAYER_PAGE -> PlayerScreen(vm)
                                TRENDS_PAGE -> TrendingScreen(vm)
                                WATCH_PAGE -> WatchScreen(
                                    vm = vm,
                                    fullscreenMode = watchFullscreenMode,
                                    onBack = {
                                        if (watchFullscreen) {
                                            watchFullscreenMode = WatchFullscreenMode.NORMAL
                                        } else {
                                            scope.launch { pagerState.scrollToPage(PLAYER_PAGE) }
                                        }
                                    },
                                    onFullscreenMode = { watchFullscreenMode = it },
                                )
                            }
                        }
                    }
                }
            }

            if (showSearch) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable { showSearch = false },
                )
            }
            AnimatedVisibility(
                visible = showSearch,
                enter = slideInVertically(
                    initialOffsetY = { -it },
                    animationSpec = tween(360, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(220, easing = FastOutSlowInEasing)),
                exit = slideOutVertically(
                    targetOffsetY = { -it },
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                ) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                SearchOverlay(
                    vm = vm,
                    onDismiss = { showSearch = false },
                    onPlayed = {
                        playlistDetail = null
                        scope.launch { pagerState.scrollToPage(PLAYER_PAGE) }
                        showSearch = false
                    },
                )
            }

            miniAddTrack?.let { track ->
                AddToPlaylistDialog(
                    playlists = playlists,
                    onDismiss = { miniAddTrack = null },
                    onCreate = { name -> vm.createPlaylist(name) },
                    onToggle = { id -> vm.toggleInPlaylist(id, track) },
                    contains = { id ->
                        playlists.firstOrNull { it.id == id }
                            ?.tracks?.any { com.volna.player.data.LibraryStore.sameTrack(it, track) } == true
                    },
                )
            }
        }
    }
}

/** Плашка о новой версии: закрывается, но остаётся в настройках. */
@Composable
private fun UpdateBanner(
    info: com.volna.player.update.UpdateInfo,
    progress: Float?,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Доступно обновление ${BuildConfig.VERSION_NAME} → ${info.version}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "Можно обновить сейчас или позже в настройках.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Закрыть")
                }
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                TextButton(onClick = onOpenSettings) { Text("Настройки") }
                TextButton(onClick = onUpdate, enabled = progress == null) {
                    Text(if (progress == null) "Обновить" else "Загрузка…")
                }
            }
        }
    }
}

@Composable
private fun Header(
    showBack: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onWatch: (() -> Unit)? = null,
    isWatch: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "На плеер")
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }
        Text("Волна", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onShare) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = "Поделиться")
        }
        if (!isWatch) {
            onWatch?.let {
                IconButton(onClick = it) {
                    Icon(painterResource(R.drawable.ic_watch), contentDescription = "Просмотр")
                }
            }
        }
        IconButton(onClick = onSearch) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = "Поиск")
        }
    }
}

@Composable
private fun MiniPlayer(
    vm: PlayerViewModel,
    onExpand: () -> Unit,
    onAddToPlaylist: (com.volna.player.data.Track) -> Unit,
) {
    val now by vm.now.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val playlists by vm.playlists.collectAsState()
    val downloaded by vm.downloaded.collectAsState()
    val downloadTrackId by vm.downloadTrackId.collectAsState()
    val current = now ?: return
    val track = vm.currentTrack()
    val isFav = track != null && favorites.any { com.volna.player.data.LibraryStore.sameTrack(it, track) }
    val disliked = track != null && vm.isDisliked(track)
    val inPlaylist = track != null && playlists.any { p ->
        p.tracks.any { com.volna.player.data.LibraryStore.sameTrack(it, track) }
    }
    val isDownloaded = track != null &&
        downloaded.containsKey(track.pageUrl ?: track.streamUrl ?: track.id)
    val downloading = track != null && downloadTrackId == track.id

    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clickable { onExpand() }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniAction(
                icon = if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                contentDescription = "В избранное",
                tint = if (isFav) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = track != null,
                onClick = { track?.let { vm.toggleFavorite(it) } },
            )
            MiniAction(
                icon = R.drawable.ic_dislike,
                contentDescription = "Не нравится",
                tint = if (disliked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = track != null,
                onClick = { track?.let { vm.toggleDislike(it) } },
            )
            VolnaArtwork(
                model = current.artworkUri,
                isLocal = current.isLocal,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                MarqueeTitle(
                    text = current.title,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    current.artist.ifBlank { "Без исполнителя" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MiniAction(
                icon = when {
                    downloading -> R.drawable.ic_download
                    isDownloaded -> R.drawable.ic_download_done
                    else -> R.drawable.ic_download
                },
                contentDescription = "Скачать",
                tint = if (isDownloaded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = track != null,
                onClick = { vm.downloadCurrent() },
            )
            MiniAction(
                icon = if (inPlaylist) R.drawable.ic_check else R.drawable.ic_queue_add,
                contentDescription = "В плейлист",
                tint = if (inPlaylist) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = track != null,
                onClick = { track?.let(onAddToPlaylist) },
            )
            IconButton(
                onClick = { vm.togglePlayPause() },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = "Играть/пауза",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniAction(
    icon: Int,
    contentDescription: String,
    tint: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(17.dp),
        )
    }
}
