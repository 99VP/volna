package com.volna.player.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.volna.player.MainActivity
import com.volna.player.R
import com.volna.player.data.LibraryStore
import com.volna.player.data.OnlineRepository
import com.volna.player.data.Track
import com.volna.player.data.TrackSource
import com.volna.player.util.DoH
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Фоновое воспроизведение: MediaSessionService + ExoPlayer.
 *
 * НЕ МЕНЯТЬ способ создания сессии: кастомный Callback/onConnect и кастомная
 * раскладка кнопок на части устройств ломают подключение контроллера, и плеер
 * вообще не запускается. Здесь сессия создаётся по умолчанию (как в рабочей 3.4).
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var mediaCache: SimpleCache? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var bufferingSince = 0L
    private var bufferingRetryUsed = false
    private val errorAttempts = ConcurrentHashMap<String, Int>()
    private val prefetching = ConcurrentHashMap.newKeySet<String>()

    private fun diag(msg: String) {
        runCatching {
            val p = getSharedPreferences("volna_diag", MODE_PRIVATE)
            val cur = p.getString("log", "").orEmpty()
            p.edit().putString("log", (cur + "\n" + msg).takeLast(3000)).apply()
        }
    }

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            VolnaNotificationProvider(this) { item -> isFavoriteItem(item) },
        )
        diag("onCreate")
        // Если процесс был перезапущен системой для фонового воспроизведения,
        // локальный обход нужно поднять заново.
        com.volna.player.net.ProxyRuntime.init(applicationContext)
        // Кнопка «лайк» в уведомлении — через провайдер уведомления, без кастомной сессии.
        getSharedPreferences("volna_diag", MODE_PRIVATE)
            .edit().putLong("serviceCreated", System.currentTimeMillis()).apply()

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .dns(DoH.dns)
            .proxySelector(com.volna.player.net.ProxyRuntime.mediaProxySelector)
            .build()

        val httpFactory = OkHttpDataSource.Factory(httpClient)
            .setUserAgent("Mozilla/5.0 (Linux; Android 13) VolnaPlayer")
        // DefaultDataSource умеет открывать локальные content:// и file:// файлы,
        // а для http(s) делегирует в OkHttp (с нашим DoH).
        val upstream = DefaultDataSource.Factory(this, httpFactory)
        // Ограниченный кэш аудио: прослушанное кэшируется, старое само вытесняется (LRU),
        // поэтому память не забивается бесконечно.
        val cache = runCatching {
            SimpleCache(
                File(cacheDir, "volna_media"),
                LeastRecentlyUsedCacheEvictor(100L * 1024 * 1024),
            )
        }.getOrNull()
        mediaCache = cache
        val cachedUpstream = if (cache != null) {
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            upstream
        }
        val resolving = ResolvingDataSource.Factory(cachedUpstream, VolnaResolver())

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(resolving)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setMaxSeekToPreviousPositionMs(15_000L)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                bufferingSince = 0L
                val item = player.currentMediaItem
                val index = player.currentMediaItemIndex
                if (item == null || index !in 0 until player.mediaItemCount) {
                    skipNext(player)
                    return
                }
                val uri = item.localConfiguration?.uri
                val page = if (uri?.scheme == VolnaResolver.SCHEME) {
                    uri.getQueryParameter("url")
                } else null
                if (page.isNullOrBlank()) {
                    skipNext(player)
                    return
                }
                val attempts = errorAttempts.getOrDefault(item.mediaId, 0)
                if (attempts >= MAX_ERROR_RETRIES) {
                    errorAttempts.remove(item.mediaId)
                    skipNext(player)
                    return
                }
                errorAttempts[item.mediaId] = attempts + 1
                val mediaId = item.mediaId
                val target0 = item
                // Повторяем тот же трек: заново получаем поток по другому
                // адресу этого же ролика. Другую песню не подставляем.
                scope.launch {
                    val direct = withContext(Dispatchers.IO) {
                        StreamUrlCache.invalidate(page)
                        val title = target0.mediaMetadata.title?.toString().orEmpty()
                        val artist = target0.mediaMetadata.artist?.toString().orEmpty()
                        runCatching {
                            OnlineRepository.resolveSameTrack(page, title, artist)
                        }.getOrNull()
                    }
                    val target = player.currentMediaItem
                    if (direct != null && target != null && target.mediaId == mediaId &&
                        player.currentMediaItemIndex == index
                    ) {
                        StreamUrlCache.put(page, direct)
                        val retryUri = (target.localConfiguration?.uri ?: return@launch)
                            .buildUpon().appendQueryParameter("retry", attempts.toString()).build()
                        player.replaceMediaItem(index, target.buildUpon().setUri(retryUri).build())
                        player.prepare()
                        player.play()
                    } else if (target != null && target.mediaId == mediaId) {
                        skipNext(player)
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_BUFFERING) bufferingSince = 0L
                if (playbackState == Player.STATE_READY) {
                    player.currentMediaItem?.mediaId?.let(errorAttempts::remove)
                    prefetchUpcoming(player)
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                refreshButtons()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                refreshButtons()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                refreshButtons()
                prefetchUpcoming(player)
            }
        })

        // Сторож зависаний: если трек долго не открывается - перелистываем дальше.
        scope.launch {
            while (isActive) {
                delay(3000)
                val playing = player.playWhenReady
                if (playing && player.playbackState == Player.STATE_BUFFERING) {
                    val now = System.currentTimeMillis()
                    if (bufferingSince == 0L) {
                        bufferingSince = now
                        bufferingRetryUsed = false
                    } else if (now - bufferingSince > 45000) {
                        bufferingSince = 0L
                        val item = player.currentMediaItem
                        val uri = item?.localConfiguration?.uri
                        val page = if (uri?.scheme == VolnaResolver.SCHEME) {
                            uri.getQueryParameter("url")
                        } else null
                        if (!bufferingRetryUsed && item != null && uri != null && !page.isNullOrBlank()) {
                            // Долго грузится: пробуем тот же трек заново, а не переключаем сразу.
                            bufferingRetryUsed = true
                            StreamUrlCache.invalidate(page)
                            val retryUri = uri.buildUpon()
                                .appendQueryParameter("stall", now.toString())
                                .build()
                            val index = player.currentMediaItemIndex
                            if (index in 0 until player.mediaItemCount) {
                                player.replaceMediaItem(index, item.buildUpon().setUri(retryUri).build())
                            }
                            player.prepare()
                            player.play()
                        } else {
                            bufferingRetryUsed = false
                            if (player.hasNextMediaItem()) {
                                player.seekToNextMediaItem()
                            }
                            player.prepare()
                            player.play()
                        }
                    }
                } else {
                    bufferingSince = 0L
                    bufferingRetryUsed = false
                }
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openAppIntent())
            .setMediaButtonPreferences(buttonsFor(player))
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(ACTION_LIKE, Bundle.EMPTY))
                        .add(SessionCommand(ACTION_REPEAT, Bundle.EMPTY))
                        .add(SessionCommand(VolnaNotificationProvider.ACTION_PREV, Bundle.EMPTY))
                        .add(SessionCommand(VolnaNotificationProvider.ACTION_PLAY_PAUSE, Bundle.EMPTY))
                        .add(SessionCommand(VolnaNotificationProvider.ACTION_NEXT, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(commands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    when (customCommand.customAction) {
                        ACTION_LIKE -> {
                            toggleFavorite()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_REPEAT -> {
                            exoPlayer?.let {
                                it.repeatMode = when (it.repeatMode) {
                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                    else -> Player.REPEAT_MODE_OFF
                                }
                            }
                            refreshButtons()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        VolnaNotificationProvider.ACTION_PREV -> {
                            exoPlayer?.seekToPrevious()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        VolnaNotificationProvider.ACTION_PLAY_PAUSE -> {
                            exoPlayer?.let {
                                if (it.isPlaying) it.pause() else it.play()
                            }
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        VolnaNotificationProvider.ACTION_NEXT -> {
                            exoPlayer?.let {
                                if (it.hasNextMediaItem()) it.seekToNextMediaItem()
                            }
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
        exoPlayer = player
        refreshButtons()
        getSharedPreferences("volna_diag", MODE_PRIVATE)
            .edit().putLong("sessionBuilt", System.currentTimeMillis()).apply()
        diag("session built")
    }

    private fun skipNext(player: Player) {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }
    }

    private fun prefetchUpcoming(player: Player) {
        val start = player.currentMediaItemIndex
        if (start < 0) return
        for (offset in 1..2) {
            val index = start + offset
            if (index >= player.mediaItemCount) break
            val item = player.getMediaItemAt(index)
            val uri = item.localConfiguration?.uri ?: continue
            if (uri.scheme != VolnaResolver.SCHEME) continue
            val page = uri.getQueryParameter("url") ?: continue
            if (StreamUrlCache.get(page) != null) continue
            if (!prefetching.add(page)) continue
            ioScope.launch {
                runCatching { OnlineRepository.resolve(page).url }
                    .getOrNull()
                    ?.let { StreamUrlCache.put(page, it) }
                prefetching.remove(page)
            }
        }
    }

    /** Лайк текущего трека прямо из уведомления/экрана блокировки. */
    private fun trackFromItem(item: MediaItem): Track {
        val md = item.mediaMetadata
        val uri = item.localConfiguration?.uri
        val page = if (uri != null && uri.scheme == VolnaResolver.SCHEME) {
            uri.getQueryParameter("url")
        } else {
            null
        }
        val local = if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
            uri.toString()
        } else {
            null
        }
        return Track(
            id = item.mediaId,
            title = md.title?.toString().orEmpty().ifBlank { "Без названия" },
            artist = md.artist?.toString().orEmpty(),
            pageUrl = page,
            localUri = local,
            artworkUri = md.artworkUri?.toString(),
            source = if (page != null) TrackSource.OTHER else TrackSource.LOCAL,
        )
    }

    private fun isFavoriteItem(item: MediaItem): Boolean =
        runCatching { LibraryStore(this).isFavorite(trackFromItem(item)) }.getOrDefault(false)

    private fun isFavoriteFor(p: Player?): Boolean {
        val item = p?.currentMediaItem ?: return false
        return isFavoriteItem(item)
    }

    private fun likeButton(filled: Boolean): CommandButton = CommandButton.Builder(
        if (filled) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
    )
        .setSessionCommand(SessionCommand(ACTION_LIKE, Bundle.EMPTY))
        .setDisplayName("В избранное")
        .setSlots(CommandButton.SLOT_BACK_SECONDARY)
        .build()

    private fun buttonsFor(p: Player?): List<CommandButton> {
        val repeatIcon = when (p?.repeatMode) {
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
            else -> CommandButton.ICON_REPEAT_OFF
        }
        return listOf(
            likeButton(isFavoriteFor(p)),
            CommandButton.Builder(repeatIcon)
                .setSessionCommand(SessionCommand(ACTION_REPEAT, Bundle.EMPTY))
                .setDisplayName("Повтор")
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY)
                .build(),
        )
    }

    private fun refreshButtons() {
        runCatching { mediaSession?.setMediaButtonPreferences(buttonsFor(exoPlayer)) }
    }

    private fun toggleFavorite() {
        val item = exoPlayer?.currentMediaItem ?: return
        val track = trackFromItem(item)
        val store = LibraryStore(this)
        val wasFav = runCatching { store.isFavorite(track) }.getOrDefault(false)
        runCatching {
            store.toggleFavorite(track)
            android.widget.Toast.makeText(
                this,
                if (wasFav) "Убрано из избранного" else "Добавлено в избранное",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
        refreshButtons()
        runCatching { mediaSession?.let { onUpdateNotification(it) } }
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        diag("onGetSession -> ${mediaSession != null}")
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        diag("onTaskRemoved")
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        diag("onDestroy")
        scope.cancel()
        ioScope.cancel()
        exoPlayer?.release()
        exoPlayer = null
        mediaSession?.release()
        mediaSession = null
        runCatching { mediaCache?.release() }
        mediaCache = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_LIKE = "com.volna.player.LIKE"
        const val ACTION_REPEAT = "com.volna.player.REPEAT"
        private const val MAX_ERROR_RETRIES = 2
    }
}
