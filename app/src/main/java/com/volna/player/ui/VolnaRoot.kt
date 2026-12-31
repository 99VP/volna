@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.volna.player.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private val PAGE_TITLES = listOf("Музыка", "Волна", "Плеер", "Подбор", "Просмотр")
private val FILES_PAGE = PAGE_TITLES.indexOf("Музыка")
private val WAVE_PAGE = PAGE_TITLES.indexOf("Волна")
private val PLAYER_PAGE = PAGE_TITLES.indexOf("Плеер")
private val TRENDS_PAGE = PAGE_TITLES.indexOf("Подбор")
private val WATCH_PAGE = PAGE_TITLES.indexOf("Просмотр")

/** Ссылка на видео из volna://watch. */
data class WatchLink(
    val url: String?,
    val positionMs: Long = 0L,
    /** Ссылка пришла извне и хост не входит в доверенный список. */
    val external: Boolean = false,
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
    var podborFeed by remember { mutableStateOf<String?>(null) }
    var podborMood by remember { mutableStateOf<String?>(null) }
    var confirmWatch by remember { mutableStateOf<WatchLink?>(null) }
    var watchFullscreenMode by remember { mutableStateOf(WatchFullscreenMode.NORMAL) }
    val watchFullscreen = watchFullscreenMode != WatchFullscreenMode.NORMAL
    val toastMsg by vm.toast.collectAsState()
    val updateInfo by vm.updateInfo.collectAsState()
    val updateProgress by vm.updateProgress.collectAsState()
    val updateDismissed by vm.updateDismissed.collectAsState()
    val updateReady by vm.updateReady.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val nowPlaying by vm.now.collectAsState()
    val winterOn = com.volna.player.ui.theme.rememberWinterEnabled()
    val animOn = com.volna.player.ui.theme.rememberSystemAnimationsOn()
    var snowLevel by remember { androidx.compose.runtime.mutableFloatStateOf(if (animOn) 0.15f else 0.55f) }
    var snowClearing by remember { androidx.compose.runtime.mutableStateOf(false) }
    var snowCooldownUntil by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(winterOn, animOn) {
        if (!winterOn || !animOn) return@LaunchedEffect
        var last = androidx.compose.runtime.withFrameNanos { it }
        while (isActive) {
            androidx.compose.runtime.withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                val time = System.currentTimeMillis()
                if (snowClearing) {
                    snowLevel = (snowLevel - dt / 3.5f).coerceAtLeast(0f)
                    if (snowLevel <= 0f) {
                        snowClearing = false
                        snowCooldownUntil = time + 6000L
                    }
                } else if (time >= snowCooldownUntil) {
                    snowLevel = (snowLevel + dt / 90f).coerceAtMost(0.85f)
                }
            }
        }
    }

    val pagerState = rememberPagerState(initialPage = PLAYER_PAGE) { 5 }
    val scope = rememberCoroutineScope()
    val activity = context as? Activity

    fun goToPage(page: Int) {
        scope.launch {
            if (abs(page - pagerState.currentPage) <= 1) {
                pagerState.animateScrollToPage(
                    page = page,
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing,
                    ),
                )
            } else {
                pagerState.scrollToPage(page)
            }
        }
    }

    fun closeSettings() {
        showSettings = false
        goToPage(PLAYER_PAGE)
    }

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
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    vm.reloadLibrary()
                    // Проверяем VPN и заново поднимаем локальный обход, если нужно.
                    ProxyRuntime.refresh(context)
                    vm.refreshUpdateDownloadState()
                    vm.retryPendingInstall()
                    vm.restorePlaybackIfEmpty()
                    vm.checkForUpdates()
                }
                Lifecycle.Event.ON_STOP -> vm.savePlaybackState()
                else -> Unit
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

    BackHandler(
        enabled = showSearch || showSettings || watchFullscreen ||
            podborFeed != null || podborMood != null ||
            pagerState.currentPage == WATCH_PAGE,
    ) {
        when {
            showSearch -> showSearch = false
            showSettings -> closeSettings()
            watchFullscreen -> watchFullscreenMode = WatchFullscreenMode.NORMAL
            pagerState.currentPage == TRENDS_PAGE &&
                (podborFeed != null || podborMood != null) -> {
                podborFeed = null
                podborMood = null
            }
            pagerState.currentPage == WATCH_PAGE -> goToPage(PLAYER_PAGE)
        }
    }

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
        val url = link.url
        if (url.isNullOrBlank()) return@LaunchedEffect
        if (link.external) {
            confirmWatch = link
        } else {
            vm.setWatch(url, link.positionMs)
            pagerState.scrollToPage(WATCH_PAGE)
        }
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
                SettingsScreen(vm = vm, onBack = { closeSettings() })
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (!watchFullscreen && playlistDetail == null) {
                            Column {
                                MiniPlayer(
                                    vm = vm,
                                    onExpand = { goToPage(PLAYER_PAGE) },
                                )
                                Box {
                                    VolnaBottomBar(
                                        page = pagerState.currentPage,
                                        onSelect = { page -> goToPage(page) },
                                        onSettings = { showSettings = true },
                                    )
                                    SnowDrift(
                                        level = snowLevel,
                                        active = true,
                                        seed = 7,
                                        onTap = { snowClearing = true },
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .fillMaxWidth()
                                            .height(12.dp)
                                            .offset(y = if (nowPlaying != null) (-16).dp else (-12).dp),
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    Column(
                        Modifier
                            .padding(padding)
                            .fillMaxSize(),
                    ) {
                        if (!watchFullscreen && playlistDetail == null) {
                            val podborCard = podborMoodCard(podborMood)
                                ?: podborFeedCard(podborFeed)
                            val podborTitle = podborCard?.title
                            val pageTitle = when {
                                pagerState.currentPage == TRENDS_PAGE && podborTitle != null ->
                                    podborTitle
                                pagerState.currentPage == FILES_PAGE -> "Музыка"
                                pagerState.currentPage == WAVE_PAGE -> "Волна"
                                pagerState.currentPage == PLAYER_PAGE -> "Плеер"
                                pagerState.currentPage == TRENDS_PAGE -> "Подбор"
                                pagerState.currentPage == WATCH_PAGE -> "Просмотр"
                                else -> "Волна"
                            }
                            Header(
                                title = pageTitle,
                                icon = when {
                                    pagerState.currentPage == TRENDS_PAGE &&
                                        podborCard != null -> podborCard.icon
                                    pagerState.currentPage == PLAYER_PAGE -> R.drawable.ic_play
                                    else -> null
                                },
                                showBack = pagerState.currentPage != PLAYER_PAGE,
                                onBack = {
                                    if (pagerState.currentPage == TRENDS_PAGE &&
                                        (podborFeed != null || podborMood != null)
                                    ) {
                                        podborFeed = null
                                        podborMood = null
                                    } else {
                                        goToPage(PLAYER_PAGE)
                                    }
                                },
                                onSearch = { showSearch = true },
                                onWatch = {
                                    showSearch = false
                                    goToPage(WATCH_PAGE)
                                },
                                onShare = {
                                    val track = vm.currentTrack()
                                    val local = vm.shareLocalUri(track)
                                    if (!local.isNullOrBlank()) {
                                        runCatching {
                                            val uri = Uri.parse(local)
                                            val mime = context.contentResolver.getType(uri)
                                                ?.takeIf { it.startsWith("audio/") }
                                                ?: "audio/*"
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = mime
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(
                                                    Intent.EXTRA_TITLE,
                                                    track?.title.orEmpty(),
                                                )
                                                clipData = ClipData.newRawUri(track?.title.orEmpty(), uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(send, "Поделиться"))
                                        }
                                    } else {
                                        val url = track?.pageUrl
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
                                ready = updateReady,
                                onDismiss = { vm.dismissUpdate() },
                                onUpdate = {
                                    if (updateReady) vm.installUpdate()
                                    else vm.downloadAndInstallUpdate()
                                },
                            )
                        }
                        Box(Modifier.weight(1f)) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            userScrollEnabled = playlistDetail == null &&
                                pagerState.currentPage != FILES_PAGE,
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
                                        goToPage(WATCH_PAGE)
                                    },
                                    onOpenWave = {
                                        playlistDetail = null
                                        goToPage(WAVE_PAGE)
                                    },
                                )
                                WAVE_PAGE -> WaveScreen(vm)
                                PLAYER_PAGE -> PlayerScreen(vm)
                                TRENDS_PAGE -> TrendingScreen(
                                    vm = vm,
                                    feedId = podborFeed,
                                    moodId = podborMood,
                                    onOpenFeed = { id ->
                                        podborMood = null
                                        podborFeed = id
                                    },
                                    onOpenMood = { id ->
                                        podborFeed = null
                                        podborMood = id
                                    },
                                )
                                WATCH_PAGE -> WatchScreen(
                                    vm = vm,
                                    fullscreenMode = watchFullscreenMode,
                                    onBack = {
                                        if (watchFullscreen) {
                                            watchFullscreenMode = WatchFullscreenMode.NORMAL
                                        } else {
                                            goToPage(PLAYER_PAGE)
                                        }
                                    },
                                    onFullscreenMode = { watchFullscreenMode = it },
                                )
                            }
                        }
                        if (!watchFullscreen && playlistDetail == null &&
                            pagerState.currentPage != PLAYER_PAGE &&
                            pagerState.currentPage != FILES_PAGE
                        ) {
                            val toPlayer: () -> Unit = { goToPage(PLAYER_PAGE) }
                            EdgeSwipeToPlayer(leftEdge = true, onSwipe = toPlayer)
                            EdgeSwipeToPlayer(leftEdge = false, onSwipe = toPlayer)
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
                        goToPage(PLAYER_PAGE)
                        showSearch = false
                    },
                )
            }

            confirmWatch?.let { link ->
                AlertDialog(
                    onDismissRequest = { confirmWatch = null },
                    title = { Text("Открыть внешнюю ссылку?") },
                    text = {
                        Text(
                            "Другое приложение просит открыть " +
                                (android.net.Uri.parse(link.url).host ?: "ссылку") +
                                ". Открывай только если доверяешь источнику.",
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val url = link.url
                            confirmWatch = null
                            if (!url.isNullOrBlank()) {
                                vm.setWatch(url, link.positionMs)
                                scope.launch { pagerState.scrollToPage(WATCH_PAGE) }
                            }
                        }) { Text("Открыть") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmWatch = null }) { Text("Отмена") }
                    },
                )
            }

            OnboardingTips()
        }
    }
}

/** Плашка о новой версии: закрывается, но остаётся в настройках. */
@Composable
private fun UpdateBanner(
    info: com.volna.player.update.UpdateInfo,
    progress: Float?,
    ready: Boolean,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Новая версия ${info.version}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            ready -> "Скачано, можно установить"
                            progress != null -> "Скачиваю…"
                            else -> "Вышло обновление"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = onUpdate,
                    enabled = progress == null,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        when {
                            ready -> "Установить"
                            progress != null -> "${(progress * 100).toInt()}%"
                            else -> "Обновить"
                        },
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = "Закрыть",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(3.dp).padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.EdgeSwipeToPlayer(
    leftEdge: Boolean,
    onSwipe: () -> Unit,
) {
    Box(
        Modifier
            .align(if (leftEdge) Alignment.CenterStart else Alignment.CenterEnd)
            .fillMaxHeight()
            .width(28.dp)
            .pointerInput(leftEdge) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { _, drag -> total += drag },
                    onDragEnd = {
                        val triggered = if (leftEdge) total > 50f else total < -50f
                        if (triggered) onSwipe()
                    },
                    onDragCancel = { total = 0f },
                )
            },
    )
}

private data class BottomItem(val page: Int, val icon: Int, val label: String)

@Composable
private fun VolnaBottomBar(
    page: Int,
    onSelect: (Int) -> Unit,
    onSettings: () -> Unit,
) {
    val items = listOf(
        BottomItem(FILES_PAGE, R.drawable.ic_library, "Музыка"),
        BottomItem(WAVE_PAGE, R.drawable.ic_wave, "Волна"),
        BottomItem(PLAYER_PAGE, R.drawable.ic_play, "Плеер"),
        BottomItem(TRENDS_PAGE, R.drawable.ic_trending, "Подбор"),
        BottomItem(-1, R.drawable.ic_settings, "Настройки"),
    )
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth()) {
                Column {
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
            )
            Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 4.dp)) {
                items.forEachIndexed { index, item ->
                    val selected = if (item.page == PLAYER_PAGE) {
                        page == PLAYER_PAGE || page == WATCH_PAGE
                    } else {
                        page == item.page
                    }
                    val tint by androidx.compose.animation.animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(200),
                        label = "navTint",
                    )
                    val pill by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        label = "navPill",
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                val center = coords.boundsInRoot().center
                                if (TipAnchors.bottom[index] != center) {
                                    TipAnchors.bottom[index] = center
                                }
                            }
                            .clickable {
                                if (item.page < 0) onSettings() else onSelect(item.page)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            Modifier
                                .width(52.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f * pill),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(item.icon),
                                contentDescription = item.label,
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        val s = 1f + 0.06f * pill
                                        scaleX = s
                                        scaleY = s
                                    },
                                tint = tint,
                            )
                        }
                        Text(
                            item.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
                }
            }
        }
    }
}

@Composable
private fun Header(
    title: String,
    icon: Int?,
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
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "На плеер")
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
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
private fun MiniPlayer(vm: PlayerViewModel, onExpand: () -> Unit) {
    val now by vm.now.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val position by vm.position.collectAsState()
    val duration by vm.duration.collectAsState()
    val current = now ?: return
    val progress = if (duration > 0L) {
        (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    var drag by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var dragging by remember { androidx.compose.runtime.mutableStateOf(false) }
    val offsetY by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dragging) drag else 0f,
        animationSpec = if (dragging) tween(0) else tween(180),
        label = "miniDrag",
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        shadowElevation = 8.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = offsetY },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragging = true
                                drag = 0f
                            },
                            onVerticalDrag = { _, dy ->
                                drag = (drag + dy).coerceIn(-160f, 0f)
                            },
                            onDragEnd = {
                                dragging = false
                                if (drag < -36f) onExpand()
                                drag = 0f
                            },
                            onDragCancel = {
                                dragging = false
                                drag = 0f
                            },
                        )
                    }
                    .clickable { onExpand() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VolnaArtwork(
                    model = current.artworkUri,
                    isLocal = current.isLocal,
                    isCopy = current.isCopy,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.width(12.dp))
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
                IconButton(onClick = { vm.togglePlayPause() }) {
                    Icon(
                        painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = "Играть/пауза",
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}
