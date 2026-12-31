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

// ============================ НАСТРОЙКИ ============================

@OptIn(ExperimentalCoilApi::class)
@Composable
fun SettingsScreen(vm: PlayerViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme by SettingsStore.theme.collectAsState()
    val artworkScale by SettingsStore.artworkScale.collectAsState()
    val developer by SettingsStore.developer.collectAsState()
    val godMode by SettingsStore.godMode.collectAsState()
    val bypass by SettingsStore.bypass.collectAsState()
    val externalProxy by SettingsStore.proxy.collectAsState()
    val bypassState by ProxyRuntime.state.collectAsState()
    val decorations by SettingsStore.decorations.collectAsState()
    val updateInfo by vm.updateInfo.collectAsState()
    val updateProgress by vm.updateProgress.collectAsState()
    val updateReady by vm.updateReady.collectAsState()
    val updateDownloading by vm.updateDownloading.collectAsState()
    val updateError by vm.updateError.collectAsState()
    val updateChecking by vm.updateChecking.collectAsState()

    var showMines by remember { mutableStateOf(false) }
    var showSudoku by remember { mutableStateOf(false) }
    var cacheTick by remember { mutableIntStateOf(0) }
    var cacheMessage by remember { mutableStateOf<String?>(null) }
    var cacheUsages by remember { mutableStateOf<List<CacheManager.Usage>>(emptyList()) }
    var cacheTotal by remember { mutableLongStateOf(0L) }
    LaunchedEffect(cacheTick) {
        val usages = withContext(Dispatchers.IO) { CacheManager.usages(context) }
        cacheUsages = usages
        cacheTotal = usages.sumOf { it.bytes }
    }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    if (showDiagnostics) {
        DiagnosticsScreen(onBack = { showDiagnostics = false })
        return
    }
    if (showPrivacy) {
        PrivacyPolicyScreen(onBack = { showPrivacy = false })
        return
    }
    if (showMines) {
        MinesweeperScreen(onBack = { showMines = false })
        return
    }
    if (showSudoku) {
        SudokuScreen(onBack = { showSudoku = false })
        return
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize().edgeSwipeBack { onBack() },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Column(
                    Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            detectTapGestures(onLongPress = { vm.toggleDeveloper() })
                        },
                ) {
                    Text(
                        "Настройки",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    )
                    Text(
                        "Тихий вечер, тёплый свет и музыка",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                SettingsGroup(title = "Оформление", collapsible = false) {
                    val pairNames = listOf("Синяя", "Красная", "Зелёная", "Розовая", "Лиловая")
                    Row(Modifier.fillMaxWidth()) {
                        VolnaPalettes.take(5).forEach { palette ->
                            ThemeChip(
                                palette = palette,
                                selected = palette.id == theme,
                                onClick = { SettingsStore.setTheme(palette.id) },
                                modifier = Modifier.weight(1f).aspectRatio(1f).padding(4.dp),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        VolnaPalettes.drop(5).forEach { palette ->
                            ThemeChip(
                                palette = palette,
                                selected = palette.id == theme,
                                onClick = { SettingsStore.setTheme(palette.id) },
                                modifier = Modifier.weight(1f).aspectRatio(1f).padding(4.dp),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        pairNames.forEach { name ->
                            Text(
                                name,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        "Сейчас: ${VolnaPalettes.firstOrNull { it.id == theme }?.name.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Зимние украшения", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Ветки, гирлянда и снег на фоне",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = decorations,
                            onCheckedChange = { SettingsStore.setDecorations(it) },
                        )
                    }
                    Text(
                        "Размер обложки",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                    LineSlider(
                        value = artworkScale,
                        valueRange = 0.6f..1.4f,
                        onValueChange = { SettingsStore.setArtworkScale(it) },
                    )
                }

                SettingsGroup(title = "Сеть", summary = "Обход DPI и прокси") {
                    val bypassText = when (bypassState) {
                        BypassState.READY -> "Работает"
                        BypassState.STARTING -> "Запуск…"
                        BypassState.DIRECT -> "Не требуется"
                        BypassState.VPN_ACTIVE -> "Не работает при включённом VPN"
                        BypassState.FAILED -> "Не удалось"
                        BypassState.DISABLED -> "Выключено"
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("YouTube без VPN", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                bypassText,
                                style = MaterialTheme.typography.bodySmall,
                                color = when (bypassState) {
                                    BypassState.READY, BypassState.DIRECT -> MaterialTheme.colorScheme.primary
                                    BypassState.FAILED -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Switch(
                            checked = bypass,
                            onCheckedChange = { ProxyRuntime.setEnabled(context, it) },
                            enabled = bypassState != BypassState.VPN_ACTIVE,
                        )
                    }
                    if (bypassState != BypassState.VPN_ACTIVE) {
                        TextButton(onClick = { ProxyRuntime.retry(context) }) { Text("Проверить") }
                    }
                    ExpandableSection(
                        title = "Прокси",
                        summary = "Необязательно",
                    ) {
                        OutlinedTextField(
                            value = externalProxy,
                            onValueChange = { SettingsStore.setProxy(it) },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("host:port") },
                            singleLine = true,
                        )
                        Text(
                            "SOCKS5 или HTTP",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                SettingsGroup(
                    title = "Обновление",
                    summary = if (updateInfo != null) "Есть новая версия" else "Проверка версии",
                ) {
                    val info = updateInfo
                    if (info != null) {
                        Text(
                            "Вышло обновление ${info.version.ifBlank { "" }}".trim(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (updateDownloading) {
                            val p = updateProgress
                            if (p == null) {
                                LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                            } else {
                                LinearProgressIndicator(
                                    progress = { p },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                )
                            }
                        } else if (updateReady) {
                            LinearProgressIndicator(
                                progress = { 1f },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Button(
                                onClick = {
                                    if (updateReady) vm.installUpdate()
                                    else vm.downloadAndInstallUpdate()
                                },
                                enabled = !updateDownloading,
                            ) {
                                Text(
                                    when {
                                        updateReady -> "Установить"
                                        updateDownloading -> "Скачивается…"
                                        info.apkUrl == null -> "Открыть GitHub"
                                        else -> "Скачать"
                                    },
                                )
                            }
                            TextButton(onClick = { vm.openUpdateRelease() }) { Text("На GitHub") }
                        }
                    } else {
                        Text(
                            if (updateChecking) "Проверяю…" else "У вас последняя версия",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { vm.checkForUpdates(force = true) },
                        enabled = !updateChecking,
                    ) { Text("Проверить обновления") }
                    updateError?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                SettingsGroup(title = "Данные", summary = "Кэш: ${CacheManager.format(cacheTotal)}") {
                    cacheUsages.forEach { usage ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                usage.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                CacheManager.format(usage.bytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                val bytes = CacheManager.clearRuntime(context)
                                context.imageLoader.diskCache?.clear()
                                bytes
                            }
                            context.imageLoader.memoryCache?.clear()
                            vm.clearCaches()
                            cacheTick++
                            cacheMessage = "Очищено ${CacheManager.format(freed)}"
                        }
                    }) { Text("Очистить кэш · ${CacheManager.format(cacheTotal)}") }
                    cacheMessage?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                ExpandableSection(
                    title = "Игры",
                    summary = "",
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showMines = true },
                            modifier = Modifier.weight(1f),
                        ) { Text("Сапёр") }
                        OutlinedButton(
                            onClick = { showSudoku = true },
                            modifier = Modifier.weight(1f),
                        ) { Text("Судоку") }
                    }
                }

                SettingsGroup(title = "Ещё", collapsible = false) {
                    if (developer) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("god mode", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = godMode, onCheckedChange = { SettingsStore.setGodMode(it) })
                        }
                    }
                    OutlinedButton(
                        onClick = { showDiagnostics = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Диагностика", maxLines = 1) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showPrivacy = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Приватность", maxLines = 1) }
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    "Версия ${shortVersionName()}",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    summary: String = "",
    collapsible: Boolean = true,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(!collapsible) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(enabled = collapsible) { expanded = !expanded }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (summary.isNotBlank() && !expanded) {
                Spacer(Modifier.width(8.dp))
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (collapsible) {
                Icon(
                    painterResource(
                        if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
                    ),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                content()
            }
        }
    }
}

private fun shortVersionName(): String =
    BuildConfig.VERSION_NAME.split('.').take(2).joinToString(".")

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun ThemeChip(
    palette: VolnaPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var frac by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    Box(
        modifier
            .onGloballyPositioned { coords ->
                val ws = view.width.toFloat()
                val wh = view.height.toFloat()
                if (ws > 0f && wh > 0f) {
                    val p = coords.positionInWindow()
                    frac = Offset(
                        (p.x + coords.size.width / 2f) / ws,
                        (p.y + coords.size.height / 2f) / wh,
                    )
                }
            }
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
            .clickable {
                ThemeReveal.trigger(frac.x, frac.y)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(if (selected) 3.dp else 5.dp)) {
            val w = size.width
            val h = size.height
            val side = minOf(w, h)
            val tl = Offset((w - side) / 2f, (h - side) / 2f)
            val half = Size(side, side)
            drawArc(Color(palette.accent), 135f, 180f, true, topLeft = tl, size = half)
            drawArc(Color(palette.bg), 315f, 180f, true, topLeft = tl, size = half)
            drawCircle(
                color = Color(palette.bg3).copy(alpha = 0.6f),
                radius = side / 2f,
                center = Offset(w / 2f, h / 2f),
                style = Stroke(width = 1.5f),
            )
        }
    }
}

