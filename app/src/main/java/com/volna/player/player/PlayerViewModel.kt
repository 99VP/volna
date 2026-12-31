package com.volna.player.player

import android.app.Application
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.common.util.UnstableApi
import com.volna.player.data.AudioAnalyzer
import com.volna.player.data.AudioProfile
import com.volna.player.data.LibraryImportResult
import com.volna.player.data.LibraryTransferOptions
import com.volna.player.data.LocalEdit
import com.volna.player.data.LocalLibrary
import com.volna.player.data.LibraryStore
import com.volna.player.data.LyricsRepository
import com.volna.player.data.keptSegments
import com.volna.player.data.TrimExporter
import com.volna.player.data.MeaningExtractor
import com.volna.player.data.MusicFilter
import com.volna.player.data.OnlineRepository
import com.volna.player.data.Playlist
import com.volna.player.data.RecommendationPolicy
import com.volna.player.data.ScoredCandidate
import com.volna.player.data.SettingsStore
import com.volna.player.data.Track
import com.volna.player.data.TrackDownloader
import com.volna.player.data.TrackSource
import com.volna.player.playback.PlaybackService
import com.volna.player.playback.TrackMediaItem
import com.volna.player.playback.VolnaResolver
import com.volna.player.update.UpdateChecker
import com.volna.player.update.DownloadNotifications
import com.volna.player.net.BypassLog
import com.volna.player.update.UpdateDownloadManager
import com.volna.player.update.UpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList

/** Подборки обновляем не чаще раза в сутки, если пользователь не потянул вниз. */
private const val TREND_TTL_MS = 24 * 60 * 60 * 1000L
private const val MOOD_TTL_MS = 24 * 60 * 60 * 1000L

private data class SimilarSnapshot(val tracks: List<Track>, val index: Int)

private data class LibraryState(
    val favorites: List<Track>,
    val playlists: List<Playlist>,
    val history: List<Track>,
    val disliked: Set<String>,
    val dislikedTracks: List<Track>,
    val hidden: List<Track>,
    val downloaded: Map<String, String>,
    val videoQueue: List<Track>,
)

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext = app

    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller.asStateFlow()

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _seekable = MutableStateFlow(false)
    val seekable: StateFlow<Boolean> = _seekable.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _repeat = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeat: StateFlow<Int> = _repeat.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _localTracks = MutableStateFlow<List<Track>>(emptyList())
    val localTracks: StateFlow<List<Track>> = _localTracks.asStateFlow()

    private val _loadingLocal = MutableStateFlow(false)
    val loadingLocal: StateFlow<Boolean> = _loadingLocal.asStateFlow()

    private val _hiddenLocal = MutableStateFlow<List<Track>>(emptyList())
    val hiddenLocal: StateFlow<List<Track>> = _hiddenLocal.asStateFlow()

    private val _downloaded = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloaded: StateFlow<Map<String, String>> = _downloaded.asStateFlow()

    private val _downloadTrackId = MutableStateFlow<String?>(null)
    val downloadTrackId: StateFlow<String?> = _downloadTrackId.asStateFlow()

    private var downloadJob: Job? = null
    private var downloadGeneration = 0

    private val _similarLoading = MutableStateFlow(false)
    val similarLoading: StateFlow<Boolean> = _similarLoading.asStateFlow()

    private val _similarActive = MutableStateFlow(false)
    val similarActive: StateFlow<Boolean> = _similarActive.asStateFlow()

    private val _exporting = MutableStateFlow(false)
    val exporting: StateFlow<Boolean> = _exporting.asStateFlow()

    val trendFolders: List<TrendFolder> = listOf(
        TrendFolder("charts", "Чарты", "то, что слушают"),
        TrendFolder("trending", "Тренды", "новое в музыке"),
    )

    private val _trendTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
    val trendTracks: StateFlow<Map<String, List<Track>>> = _trendTracks.asStateFlow()

    private val _trendLoading = MutableStateFlow<Set<String>>(emptySet())
    val trendLoading: StateFlow<Set<String>> = _trendLoading.asStateFlow()
    private val trendStarting = HashSet<String>()

    private val _favorites = MutableStateFlow<List<Track>>(emptyList())
    val favorites: StateFlow<List<Track>> = _favorites.asStateFlow()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _history = MutableStateFlow<List<Track>>(emptyList())
    val history: StateFlow<List<Track>> = _history.asStateFlow()

    private val _wave = MutableStateFlow<List<Track>>(emptyList())
    val wave: StateFlow<List<Track>> = _wave.asStateFlow()

    private val _loadingWave = MutableStateFlow(false)
    val loadingWave: StateFlow<Boolean> = _loadingWave.asStateFlow()

    private val _moodTracks = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
    val moodTracks: StateFlow<Map<String, List<Track>>> = _moodTracks.asStateFlow()

    private val _moodLoading = MutableStateFlow<Set<String>>(emptySet())
    val moodLoading: StateFlow<Set<String>> = _moodLoading.asStateFlow()
    private val moodStarting = HashSet<String>()

    /** Меняется при каждом обновлении, чтобы подборка не повторялась. */
    private var moodRotation = 0

    /** Волна собрана из музыки на телефоне (нет сети или онлайн-подбор пуст). */
    private val _waveLocal = MutableStateFlow(false)
    val waveLocal: StateFlow<Boolean> = _waveLocal.asStateFlow()

    /** Время последней загрузки волны, чтобы не перезагружать при каждом входе. */
    private var waveLoadedAt = 0L
    private val WAVE_CACHE_MS = 60 * 60 * 1000L

    private val _disliked = MutableStateFlow<Set<String>>(emptySet())
    val disliked: StateFlow<Set<String>> = _disliked.asStateFlow()

    private val _dislikedTracks = MutableStateFlow<List<Track>>(emptyList())
    val dislikedTracks: StateFlow<List<Track>> = _dislikedTracks.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress.asStateFlow()

    private val _confirmRemoveDownload = MutableStateFlow<Track?>(null)
    val confirmRemoveDownload: StateFlow<Track?> = _confirmRemoveDownload.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _lyrics = MutableStateFlow<String?>(null)
    val lyrics: StateFlow<String?> = _lyrics.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _lyricsError = MutableStateFlow<String?>(null)
    val lyricsError: StateFlow<String?> = _lyricsError.asStateFlow()

    /** Текст последней ошибки плеера (показывается на экране, чтобы её было видно). */
    private val _playerError = MutableStateFlow<String?>(null)
    val playerError: StateFlow<String?> = _playerError.asStateFlow()

    // ---- Обновления ------------------------------------------------------

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo.asStateFlow()

    private val _updateChecking = MutableStateFlow(false)
    val updateChecking: StateFlow<Boolean> = _updateChecking.asStateFlow()

    private val _updateProgress = MutableStateFlow<Float?>(null)
    val updateProgress: StateFlow<Float?> = _updateProgress.asStateFlow()

    private val _updateReady = MutableStateFlow(false)
    val updateReady: StateFlow<Boolean> = _updateReady.asStateFlow()


    /** После перехода в настройки разрешения установки повторяем установку. */
    private var pendingInstall = false

    private val _updateDownloading = MutableStateFlow(false)
    val updateDownloading: StateFlow<Boolean> = _updateDownloading.asStateFlow()

    private val _updateError = MutableStateFlow<String?>(null)
    val updateError: StateFlow<String?> = _updateError.asStateFlow()

    private val _updateDismissed = MutableStateFlow<String?>(null)
    val updateDismissed: StateFlow<String?> = _updateDismissed.asStateFlow()


    // ---- Просмотр --------------------------------------------------------

    private val _watchUrl = MutableStateFlow<String?>(null)
    val watchUrl: StateFlow<String?> = _watchUrl.asStateFlow()

    private val _watchPosition = MutableStateFlow(0L)
    val watchPosition: StateFlow<Long> = _watchPosition.asStateFlow()

    private val _watchPlaying = MutableStateFlow(false)
    val watchPlaying: StateFlow<Boolean> = _watchPlaying.asStateFlow()

    private val _watchTitle = MutableStateFlow("")
    val watchTitle: StateFlow<String> = _watchTitle.asStateFlow()

    private val _watchArtist = MutableStateFlow("")
    val watchArtist: StateFlow<String> = _watchArtist.asStateFlow()

    private val _watchHasVideo = MutableStateFlow(true)
    val watchHasVideo: StateFlow<Boolean> = _watchHasVideo.asStateFlow()

    private val _videoQueue = MutableStateFlow<List<Track>>(emptyList())
    val videoQueue: StateFlow<List<Track>> = _videoQueue.asStateFlow()

    private var prevMediaId: String? = null
    private var prevPos = 0L
    private var prevDur = 0L

    private val store = LibraryStore(app)
    private var libraryJob: Job? = null
    private val trackById = HashMap<String, Track>()

    /** Запрос на воспроизведение, пока контроллер ещё поднимается. */
    private var pendingPlay: Pair<List<Track>, Int>? = null
    private var searchJob: Job? = null
    private var searchGeneration = 0
    private var lastPlaybackSave = 0L
    private var restoringPlayback = false

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val from = prevMediaId
            val to = mediaItem?.mediaId
            if (from != null && to != null && from != to &&
                from.startsWith("local:") && to.startsWith("local:")
            ) {
                runCatching { store.recordTransition(from, to) }
            }
            evaluateLeft()
            onChanged()
            currentTrack()?.let { recordHistory(it) }
            maybeExtendQueue()
            persistPlayback()
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = onChanged()
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            onChanged()
            persistPlayback()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            onChanged()
            persistPlayback()
            if (playbackState == Player.STATE_ENDED) {
                maybeExtendQueue(play = true)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            onChanged()
            persistPlayback()
        }

        override fun onShuffleModeEnabledChanged(enabled: Boolean) {
            _shuffle.value = enabled
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeat.value = repeatMode
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val title = _now.value?.title ?: "Трек"
            _toast.value = "$title: ${reasonFor(error)}"
        }
    }

    private fun reasonFor(error: androidx.media3.common.PlaybackException): String = when (error.errorCode) {
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> "нет соединения"

        androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "недоступен или заблокирован"
        androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "не найден"
        androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        -> "повреждённый поток"

        else -> "не удалось загрузить"
    }

    fun clearToast() {
        _toast.value = null
    }

    init {
        loadLibraryAsync()
        _updateDismissed.value = appContext.getSharedPreferences("volna_update", android.content.Context.MODE_PRIVATE)
            .getString("dismissed", null)
        refreshUpdateDownloadState()

        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        // Сбрасываем журнал сервиса, чтобы видеть события именно этой попытки.
        appContext.getSharedPreferences("volna_diag", android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("log", "")
            .putLong("serviceCreated", 0L)
            .putLong("sessionBuilt", 0L)
            .apply()
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            val controller = try {
                future.get()
            } catch (e: Exception) {
                val crash = runCatching {
                    appContext.getSharedPreferences("volna_crash", android.content.Context.MODE_PRIVATE)
                        .getString("last", null)
                }.getOrNull()
                val diag = appContext.getSharedPreferences("volna_diag", android.content.Context.MODE_PRIVATE)
                val created = diag.getLong("serviceCreated", 0L)
                val built = diag.getLong("sessionBuilt", 0L)
                val log = diag.getString("log", null).orEmpty()
                val diagText = "Сервис стартовал: " + (if (created > 0) "да" else "нет") +
                    ", сессия создана: " + (if (built > 0) "да" else "нет") +
                    (if (log.isNotBlank()) "\nЖурнал сервиса:" + log else "")
                val base = "Плеер: ${e.javaClass.simpleName}: ${e.message}\n$diagText"
                _playerError.value = if (crash.isNullOrBlank()) {
                    base
                } else {
                    base + "\n\nПоследний сбой:\n" + crash.take(700)
                }
                _toast.value = "Плеер: ${e.message}"
                return@addListener
            }
            controller.addListener(playerListener)
            _controller.value = controller
            _playerError.value = null
            refresh(controller)
            val pending = pendingPlay
            if (pending != null) {
                pendingPlay = null
                playTracks(pending.first, pending.second)
            } else if (controller.mediaItemCount == 0) {
                restorePlayback(controller)
            }
            viewModelScope.launch {
                while (isActive) {
                    delay(500)
                    _position.value = controller.currentPosition.coerceAtLeast(0L)
                    _duration.value = controller.duration.coerceAtLeast(0L)
                    _seekable.value = controller.isCurrentMediaItemSeekable
                    _isPlaying.value = controller.isPlaying
                    prevMediaId = controller.currentMediaItem?.mediaId
                    prevPos = controller.currentPosition.coerceAtLeast(0L)
                    prevDur = controller.duration.coerceAtLeast(0L)
                    val now = System.currentTimeMillis()
                    if (controller.isPlaying && now - lastPlaybackSave >= 10_000L) {
                        lastPlaybackSave = now
                        persistPlayback()
                    }
                }
            }
        }, ContextCompat.getMainExecutor(appContext))

        // Если сессия так и не подключилась - сообщаем об этом на экране.
        viewModelScope.launch {
            delay(8000)
            if (_controller.value == null && _playerError.value == null) {
                val diag = appContext.getSharedPreferences("volna_diag", android.content.Context.MODE_PRIVATE)
                val created = diag.getLong("serviceCreated", 0L)
                val built = diag.getLong("sessionBuilt", 0L)
                val log = diag.getString("log", null).orEmpty()
                _playerError.value = "Плеер не подключился (таймаут). " +
                    "Сервис: " + (if (created > 0) "да" else "нет") +
                    ", сессия: " + (if (built > 0) "да" else "нет") +
                    (if (log.isNotBlank()) "\nЖурнал сервиса:" + log else "")
            }
        }
    }

    private fun onChanged() {
        _controller.value?.let { refresh(it) }
    }

    private fun refresh(c: MediaController) {
        _isPlaying.value = c.isPlaying
        _duration.value = c.duration.coerceAtLeast(0L)
        _seekable.value = c.isCurrentMediaItemSeekable
        _position.value = c.currentPosition.coerceAtLeast(0L)
        _currentIndex.value = c.currentMediaItemIndex
        _shuffle.value = c.shuffleModeEnabled
        _repeat.value = c.repeatMode

        val item = c.currentMediaItem
        _now.value = item?.let {
            val md = c.mediaMetadata
            val uri = it.localConfiguration?.uri
            val local = uri != null && (uri.scheme == "content" || uri.scheme == "file")
            NowPlaying(
                id = it.mediaId,
                title = md.title?.toString().orEmpty().ifBlank { "Без названия" },
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                artworkUri = md.artworkUri?.toString(),
                isLocal = local,
                isCopy = trackById[it.mediaId]?.isCopy == true,
            )
        }

        val list = ArrayList<QueueEntry>(c.mediaItemCount)
        for (i in 0 until c.mediaItemCount) {
            val mediaItem = c.getMediaItemAt(i)
            val md = mediaItem.mediaMetadata
            val uri = mediaItem.localConfiguration?.uri
            val local = uri != null && (uri.scheme == "content" || uri.scheme == "file")
            list.add(
                QueueEntry(
                    id = mediaItem.mediaId,
                    title = md.title?.toString().orEmpty(),
                    artist = md.artist?.toString().orEmpty(),
                    artworkUri = md.artworkUri?.toString(),
                    isLocal = local,
                    isCopy = trackById[mediaItem.mediaId]?.isCopy == true,
                ),
            )
        }
        _queue.value = list
    }

    // ---- Управление воспроизведением ------------------------------------

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        val c = _controller.value
        if (c == null) {
            if (tracks.isNotEmpty()) pendingPlay = tracks to startIndex
            _toast.value = "Плеер ещё запускается, попробуйте ещё раз"
            return
        }
        if (tracks.isEmpty()) return
        // выбранная песня - первой в очереди, остальные после неё
        val index = startIndex.coerceIn(0, tracks.size - 1)
        val ordered = tracks.drop(index) + tracks.take(index)
        _similarActive.value = false
        similarSnapshot = null
        similarJob?.cancel()
        similarGeneration++
        loadingSimilar = false
        _similarLoading.value = false
        styleAnchor = ordered[0]
        extendGeneration++
        sessionSeeds.clear()
        sessionSeeds.addLast(ordered[0])
        trackById.clear()
        for (t in ordered) trackById[t.id] = t
        val items = ordered.map { TrackMediaItem.toMediaItem(it) }
        c.setMediaItems(items, 0, 0L)
        c.seekTo(0, 0L)
        c.prepare()
        c.play()
        recordHistory(ordered[0])
        runCatching { store.bump(OnlineRepository.signature(ordered[0]), 0) }
    }

    fun playSingle(track: Track) = playTracks(listOf(track), 0)

    /**
     * Выбор песни из поиска: она начинает играть, а очередь сразу
     * перестраивается на похожие (без ручного нажатия «Похожие»).
     */
    fun playFromSearch(tracks: List<Track>, index: Int) {
        if (tracks.isEmpty()) return
        val idx = index.coerceIn(0, tracks.lastIndex)
        val anchor = tracks[idx]
        playTracks(tracks, idx)
        snapshotOriginalQueue()
        rebuildSimilarQueue(anchor)
    }

    fun playQueueIndex(index: Int) {
        val c = _controller.value ?: return
        c.seekTo(index, 0L)
        c.play()
    }

    fun togglePlayPause() {
        val c = _controller.value ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    /** «Просмотр» — отдельный плеер: основная музыка ставится на паузу. */
    fun pauseForWatch() {
        runCatching { _controller.value?.pause() }
    }

    fun setWatch(url: String, positionMs: Long = 0L, playing: Boolean = true) {
        _watchUrl.value = url
        _watchPosition.value = positionMs.coerceAtLeast(0L)
        _watchPlaying.value = playing
        _watchTitle.value = ""
        _watchArtist.value = ""
        _watchHasVideo.value = true
    }

    /** Открыть видео/серию в отдельном плеере «Просмотр». */
    fun openWatchTrack(track: Track, positionMs: Long = 0L) {
        val url = track.pageUrl ?: track.streamUrl ?: return
        addVideoToQueue(track)
        setWatch(url, positionMs, true)
    }

    fun saveWatchState(
        url: String?,
        positionMs: Long,
        playing: Boolean,
        title: String,
        artist: String,
        hasVideo: Boolean,
    ) {
        if (!url.isNullOrBlank()) _watchUrl.value = url
        _watchPosition.value = positionMs.coerceAtLeast(0L)
        _watchPlaying.value = playing
        _watchTitle.value = title
        _watchArtist.value = artist
        _watchHasVideo.value = hasVideo
    }


    fun addVideoToQueue(track: Track) {
        val list = _videoQueue.value.toMutableList()
        val index = list.indexOfFirst { LibraryStore.sameTrack(it, track) }
        if (index < 0) {
            list.add(track)
        } else {
            val old = list[index]
            list[index] = old.copy(
                title = track.title.ifBlank { old.title },
                artist = track.artist.ifBlank { old.artist },
                durationMs = if (track.durationMs > 0L) track.durationMs else old.durationMs,
                pageUrl = track.pageUrl ?: old.pageUrl,
                artworkUri = track.artworkUri ?: old.artworkUri,
                source = track.source,
            )
        }
        _videoQueue.value = list
        runCatching { store.saveVideoQueue(list) }
    }

    /** Обновляет название/обложку у ссылки, которая уже лежит в очереди. */
    fun updateVideoInQueue(track: Track) {
        var changed = false
        val list = _videoQueue.value.map { old ->
            if (LibraryStore.sameTrack(old, track)) {
                changed = true
                old.copy(
                    title = track.title.ifBlank { old.title },
                    artist = track.artist.ifBlank { old.artist },
                    durationMs = if (track.durationMs > 0L) track.durationMs else old.durationMs,
                    pageUrl = track.pageUrl ?: old.pageUrl,
                    artworkUri = track.artworkUri ?: old.artworkUri,
                    source = track.source,
                )
            } else {
                old
            }
        }
        if (changed) {
            _videoQueue.value = list
            runCatching { store.saveVideoQueue(list) }
        }
    }

    fun removeVideoFromQueue(track: Track) {
        val list = _videoQueue.value.filterNot { LibraryStore.sameTrack(it, track) }
        _videoQueue.value = list
        runCatching { store.saveVideoQueue(list) }
    }

    fun clearVideoQueue() {
        _videoQueue.value = emptyList()
        runCatching { store.saveVideoQueue(emptyList()) }
    }

    fun next() {
        _controller.value?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    fun previous() {
        // До 15 секунд — предыдущий трек, позже — повтор текущего с начала.
        _controller.value?.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        _controller.value?.seekTo(ms.coerceAtLeast(0L))
    }

    fun toggleShuffle() {
        val c = _controller.value ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = _controller.value ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // ---- Поиск и источники ----------------------------------------------

    /** serviceId: -1 - все источники, 0 - YouTube, 1 - SoundCloud. */
    fun search(query: String, serviceId: Int) {
        val q = query.trim()
        if (q.isEmpty()) return
        if (OnlineRepository.linkFromInput(q) == null) {
            runCatching { store.addSearch(q) }
        }

        // Новый запрос отменяет предыдущий, чтобы старые результаты
        // не перезаписали свежие при быстром вводе.
        searchJob?.cancel()
        val generation = ++searchGeneration
        searchJob = viewModelScope.launch {
            _searching.value = true
            _searchError.value = null
            try {
                val results: List<Track> = if (serviceId == -1) {
                    val yt = async {
                        runCatching { OnlineRepository.search(ServiceList.YouTube, q) }
                    }
                    val sc = async {
                        runCatching { OnlineRepository.search(ServiceList.SoundCloud, q) }
                    }
                    val ytResult = yt.await()
                    val scResult = sc.await()
                    if (generation != searchGeneration) return@launch
                    if (ytResult.isFailure && scResult.isFailure) {
                        _searchResults.value = emptyList()
                        _searchError.value = "Нет соединения с YouTube и SoundCloud. " +
                            "Проверьте обход: Настройки → Диагностика → «Найти обход заново»."
                        return@launch
                    }
                    (
                        ytResult.getOrDefault(emptyList()) +
                            scResult.getOrDefault(emptyList())
                        ).let {
                        OnlineRepository.rankForQuery(OnlineRepository.uniqueResults(it), q)
                    }
                } else {
                    val service = if (serviceId == 1) ServiceList.SoundCloud else ServiceList.YouTube
                    OnlineRepository.search(service, q)
                }
                if (generation != searchGeneration) return@launch
                _searchResults.value = results
                if (results.isEmpty()) _searchError.value = "Ничего не найдено"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == searchGeneration) {
                    _searchResults.value = emptyList()
                    _searchError.value = "Ошибка сети: ${e.message ?: "не удалось выполнить поиск"}"
                }
            } finally {
                if (generation == searchGeneration) _searching.value = false
            }
        }
    }

    // ---- Избранное и плейлисты ------------------------------------------

    fun currentTrack(): Track? {
        val id = _now.value?.id ?: return null
        trackById[id]?.let { return it }
        // восстановление после перезапуска: строим трек из текущего элемента
        val item = _controller.value?.currentMediaItem ?: return null
        return trackFromMediaItem(item).also { trackById[id] = it }
    }

    /** Локальный файл для «Поделиться»: сам трек или его скачанная копия. */
    fun shareLocalUri(track: Track?): String? {
        track ?: return null
        track.localUri?.let { return it }
        val key = track.pageUrl ?: track.streamUrl ?: track.id
        return _downloaded.value[key]
    }

    fun isFavorite(track: Track): Boolean =
        _favorites.value.any { LibraryStore.sameTrack(it, track) }

    fun toggleFavorite(track: Track) {
        val was = isFavorite(track)
        _favorites.value = store.toggleFavorite(track)
        if (!was) runCatching { store.bump(OnlineRepository.signature(track), 3) }
    }

    fun toggleFavoriteCurrent() {
        currentTrack()?.let { toggleFavorite(it) }
    }

    fun createPlaylist(name: String) {
        _playlists.value = store.createPlaylist(name)
    }

    fun deletePlaylist(id: String) {
        _playlists.value = store.deletePlaylist(id)
    }

    fun addToPlaylist(id: String, track: Track) {
        _playlists.value = store.addToPlaylist(id, track)
        runCatching { store.bump(OnlineRepository.signature(track), 4) }
    }

    fun addCurrentToPlaylist(id: String) {
        currentTrack()?.let { addToPlaylist(id, it) }
    }

    fun removeFromPlaylist(id: String, track: Track) {
        _playlists.value = store.removeFromPlaylist(id, track)
    }

    fun toggleInPlaylist(id: String, track: Track) {
        val had = _playlists.value.firstOrNull { it.id == id }
            ?.tracks?.any { LibraryStore.sameTrack(it, track) } == true
        _playlists.value = store.toggleInPlaylist(id, track)
        if (!had) runCatching { store.bump(OnlineRepository.signature(track), 4) }
    }

    fun renamePlaylist(id: String, name: String) {
        _playlists.value = store.renamePlaylist(id, name)
    }

    fun setPlaylistArtwork(id: String, uri: String?) {
        _playlists.value = store.setPlaylistArtwork(id, uri)
    }

    fun playPlaylist(playlist: Playlist) {
        if (playlist.tracks.isNotEmpty()) playTracks(playlist.tracks, 0)
    }

    fun isDownloaded(track: Track): Boolean =
        if (track.isLocal) {
            track.localUri != null && _downloaded.value.values.any { it == track.localUri }
        } else {
            _downloaded.value.containsKey(track.pageUrl ?: track.streamUrl ?: track.id)
        }

    fun currentInAnyPlaylist(): Boolean {
        val current = currentTrack() ?: return false
        return _playlists.value.any { p ->
            p.tracks.any { LibraryStore.sameTrack(it, current) }
        }
    }

    /** Очистить только кэши, не трогая избранное/плейлисты/историю. */
    fun clearCaches() {
        _trendTracks.value = emptyMap()
        _moodTracks.value = emptyMap()
        _wave.value = emptyList()
        runCatching { store.clearTrends() }
        runCatching { store.clearMoods() }
        runCatching { OnlineRepository.clearCaches() }
    }

    // ---- Обновления ------------------------------------------------------

    fun checkForUpdates(force: Boolean = false) {
        if (_updateChecking.value) return
        viewModelScope.launch {
            _updateChecking.value = true
            _updateError.value = null
            runCatching { UpdateChecker.check(appContext, force) }
                .onSuccess { result ->
                    if (result.success) {
                        _updateInfo.value = result.info
                        refreshUpdateDownloadState()
                    } else if (result.info != null) {
                        _updateInfo.value = result.info
                    }
                }
                .onFailure { _updateError.value = it.message ?: "Не удалось проверить обновления" }
            _updateChecking.value = false
        }
    }

    fun dismissUpdate() {
        val info = _updateInfo.value ?: return
        val id = info.buildId.ifBlank { info.version }
        _updateDismissed.value = id
        appContext.getSharedPreferences("volna_update", android.content.Context.MODE_PRIVATE)
            .edit().putString("dismissed", id).apply()
    }

    fun downloadAndInstallUpdate() {
        val info = _updateInfo.value ?: return
        if (info.apkUrl == null) {
            UpdateChecker.openRelease(appContext, info)
            return
        }
        viewModelScope.launch {
            val ready = withContext(Dispatchers.IO) {
                UpdateDownloadManager.isReadyFor(appContext, info)
            }
            if (ready) {
                installUpdate()
                return@launch
            }
            val downloading = withContext(Dispatchers.IO) {
                UpdateDownloadManager.isDownloading(appContext, info)
            }
            if (downloading) {
                _toast.value = "Обновление уже скачивается"
                return@launch
            }
            _updateReady.value = false
            _updateError.value = null
            dismissUpdate()
            _updateDownloading.value = true
            _updateProgress.value = 0f
            _toast.value = "Скачивание началось"
            DownloadNotifications.started(appContext)
            val result = runCatching {
                UpdateDownloadManager.downloadInApp(appContext, info) { progress ->
                    _updateProgress.value = progress
                }
            }
            if (result.isSuccess) {
                _updateDownloading.value = false
                _updateReady.value = true
                _updateProgress.value = 1f
                _toast.value = "Обновление скачано — открываю установщик"
                pendingInstall = true
                installUpdate()
            } else {
                _updateDownloading.value = false
                _updateProgress.value = null
                val message = result.exceptionOrNull()?.message ?: "неизвестная ошибка"
                _updateError.value = "Не удалось скачать: $message"
                _toast.value = "Не удалось скачать обновление"
                BypassLog.add("Обновление не скачалось: $message")
                DownloadNotifications.failed(appContext)
            }
        }
    }

    fun installUpdate() {
        val info = _updateInfo.value
        if (info == null) {
            _updateError.value = "Нет доступного обновления"
            return
        }
        viewModelScope.launch {
            val ready = withContext(Dispatchers.IO) {
                UpdateDownloadManager.isReadyFor(appContext, info)
            }
            if (!ready) {
                pendingInstall = false
                _updateReady.value = false
                _updateProgress.value = null
                _updateDownloading.value = false
                _updateError.value =
                    "Скачанная сборка устарела или уже установлена. Скачайте обновление заново"
                return@launch
            }
            when (UpdateDownloadManager.installCurrent(appContext, info, verified = true)) {
                UpdateDownloadManager.InstallResult.OK -> {
                    pendingInstall = false
                    _toast.value = "Открываю установщик"
                }
                UpdateDownloadManager.InstallResult.NEED_PERMISSION -> {
                    pendingInstall = true
                    _updateError.value =
                        "Разрешите установку из этого приложения. После возврата попробую снова"
                }
                UpdateDownloadManager.InstallResult.STALE -> {
                    pendingInstall = false
                    _updateReady.value = false
                    _updateProgress.value = null
                    _updateDownloading.value = false
                    _updateError.value =
                        "Скачанная сборка устарела или уже установлена. Скачайте обновление заново"
                }
                UpdateDownloadManager.InstallResult.FAILED -> {
                    pendingInstall = false
                    _updateError.value = "Не удалось открыть установщик"
                }
            }
        }
    }

    /** Вызывать при возврате в приложение: если ждали разрешение — ставим APK. */
    fun retryPendingInstall() {
        if (!pendingInstall) return
        val info = _updateInfo.value ?: return
        viewModelScope.launch {
            val ready = withContext(Dispatchers.IO) {
                UpdateDownloadManager.isReadyFor(appContext, info)
            }
            if (!ready) {
                pendingInstall = false
                return@launch
            }
            if (appContext.packageManager.canRequestPackageInstalls()) {
                installUpdate()
            }
        }
    }

    fun refreshUpdateDownloadState() {
        // Не сбрасываем состояние, пока идёт наше скачивание с прогрессом.
        if (_updateDownloading.value) return
        val info = _updateInfo.value
        if (info == null) {
            _updateReady.value = false
            _updateDownloading.value = false
            _updateProgress.value = null
            return
        }
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                UpdateDownloadManager.state(appContext, info)
            }
            if (_updateDownloading.value) return@launch
            _updateReady.value = state == UpdateDownloadManager.State.DONE
            _updateDownloading.value = state == UpdateDownloadManager.State.RUNNING
            _updateProgress.value = when (state) {
                UpdateDownloadManager.State.RUNNING ->
                    UpdateDownloadManager.progress(appContext, info) ?: 0f
                UpdateDownloadManager.State.DONE -> 1f
                else -> null
            }
            if (state == UpdateDownloadManager.State.FAILED) {
                DownloadNotifications.failed(appContext)
                _updateError.value =
                    "Скачанный файл устарел или не подходит. Скачайте обновление заново"
            }
        }
    }

    fun openUpdateRelease() {
        _updateInfo.value?.let { UpdateChecker.openRelease(appContext, it) }
    }

    fun clearUpdateError() {
        _updateError.value = null
    }

    /** Включить режим разработчика (долгое нажатие на кнопку настроек). */
    fun enableDeveloper() {
        SettingsStore.setDeveloper(true)
        _toast.value = "Режим разработчика включён"
    }

    /** Переключить режим разработчика (долгое нажатие ~4 сек). */
    fun toggleDeveloper() {
        val now = !SettingsStore.developer.value
        SettingsStore.setDeveloper(now)
        _toast.value = if (now) "Режим разработчика включён" else "Режим разработчика выключен"
    }

    private fun recordHistory(track: Track) {
        runCatching { _history.value = store.addHistory(track) }
    }

    fun clearHistory() {
        runCatching {
            store.clearHistory()
            _history.value = emptyList()
        }
    }

    /** Перечитать данные из хранилища (например, после лайка из уведомления). */
    fun reloadLibrary() {
        loadLibraryAsync()
    }

    private fun loadLibraryAsync() {
        if (libraryJob?.isActive == true) return
        libraryJob = viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                store.dropLegacyPicks()
                val favorites = store.favorites()
                val history = store.history()
                LibraryState(
                    favorites = favorites,
                    playlists = store.playlists(),
                    history = history,
                    disliked = store.disliked(),
                    dislikedTracks = store.syncDislikedTracks(favorites + history + _localTracks.value),
                    hidden = store.hiddenLocal(),
                    downloaded = store.downloaded(),
                    videoQueue = store.videoQueue(),
                )
            }
            _favorites.value = state.favorites
            _playlists.value = state.playlists
            _history.value = state.history
            _disliked.value = state.disliked
            _dislikedTracks.value = state.dislikedTracks
            _hiddenLocal.value = state.hidden
            _downloaded.value = state.downloaded
            _videoQueue.value = state.videoQueue
        }
    }

    fun exportLibrary(options: LibraryTransferOptions): String =
        store.exportData(options)

    fun importLibrary(text: String, options: LibraryTransferOptions): LibraryImportResult {
        val result = store.importData(text, options)
        libraryJob?.cancel()
        libraryJob = null
        loadLibraryAsync()
        loadLocal()
        return result
    }

    /** «Моя волна» — подбор по избранному. Кэш на 1 час, не перезагружает при каждом входе. */
    fun loadWave() {
        if (_loadingWave.value) return
        val now = System.currentTimeMillis()
        if (now - waveLoadedAt < WAVE_CACHE_MS && _wave.value.isNotEmpty()) return
        waveLoadedAt = now
        viewModelScope.launch {
            _loadingWave.value = true
            try {
                // Волна зависит только от избранного. История, прослушивания
                // трендов и подборок на неё не влияют.
                val taste = buildTaste(favoritesOnly = true, ignoreListening = true)
                if (taste.seeds.isEmpty() && taste.artists.isEmpty()) {
                    _wave.value = emptyList()
                    _waveLocal.value = false
                    return@launch
                }
                val online = runCatching { OnlineRepository.myWave(taste) }.getOrDefault(emptyList())
                if (online.isNotEmpty()) {
                    _wave.value = online
                    _waveLocal.value = false
                } else {
                    // нет сети / ничего не нашли - собираем из музыки на телефоне
                    val local = _localTracks.value.ifEmpty {
                        runCatching { LocalLibrary.load(appContext) }.getOrDefault(emptyList())
                    }
                    _wave.value = runCatching { OnlineRepository.localWave(taste, local) }
                        .getOrDefault(emptyList())
                    _waveLocal.value = true
                }
            } catch (_: Exception) {
            } finally {
                _loadingWave.value = false
            }
        }
    }

    private fun buildTaste(
        favoritesOnly: Boolean = false,
        ignoreListening: Boolean = false,
    ): OnlineRepository.MyWaveTaste {
        val favs = _favorites.value
        val hist = if (ignoreListening) emptyList() else _history.value
        val stats = if (ignoreListening) emptyMap() else store.stats()
        val disliked = _disliked.value
        val base = if (favoritesOnly) favs else favs + hist

        fun affinity(t: Track): Double {
            val sig = OnlineRepository.signature(t)
            val st = stats[sig]
            var a = 0.0
            if (favs.any { LibraryStore.sameTrack(it, t) }) a += 3.0
            if (st != null) {
                // прослушивания, дослушал, скипнул, лайки, добавления в плейлист
                a += st[0] * 1.0 + st[1] * 2.0 - st[2] * 1.5 + st[3] * 2.0 + st[4] * 1.5
            }
            return a
        }

        val all = base.distinctBy { OnlineRepository.signature(it) }
        val seeds = all
            .filter { OnlineRepository.signature(it) !in disliked }
            .sortedByDescending { affinity(it) }
            .take(8)

        val artistCount = HashMap<String, Int>()
        for (t in base) {
            if (t.artist.isNotBlank() && OnlineRepository.signature(t) !in disliked) {
                artistCount[t.artist] = (artistCount[t.artist] ?: 0) + 1
            }
        }
        val artists = artistCount.entries.sortedByDescending { it.value }.map { it.key }.take(8)

        val heard = if (ignoreListening) {
            emptySet()
        } else {
            (stats.keys + hist.map { OnlineRepository.signature(it) }).toSet()
        }
        val ruCount = base.count { MusicFilter.isCyrillic(it.title + " " + it.artist) }
        val preferRu = base.isNotEmpty() && ruCount * 2 >= base.size

        val moodCount = HashMap<String, Int>()
        val soundCount = HashMap<String, Int>()
        for (t in base) {
            for (m in MusicFilter.moods(t.title + " " + t.artist)) {
                moodCount[m] = (moodCount[m] ?: 0) + 1
            }
            for (s in MusicFilter.soundTags(t.title + " " + t.artist)) {
                soundCount[s] = (soundCount[s] ?: 0) + 1
            }
        }
        if (!favoritesOnly) {
            val searchText = store.recentSearches().joinToString(" ")
            for (m in MusicFilter.moods(searchText)) {
                moodCount[m] = (moodCount[m] ?: 0) + 2
            }
            for (s in MusicFilter.soundTags(searchText)) {
                soundCount[s] = (soundCount[s] ?: 0) + 2
            }
        }
        val moods = moodCount.entries.sortedByDescending { it.value }.map { it.key }.take(4).toSet()
        val sounds = soundCount.entries.sortedByDescending { it.value }.map { it.key }.take(3).toSet()

        val scriptCount = HashMap<String, Int>()
        val genreCount = HashMap<String, Int>()
        for (t in base) {
            val text = t.title + " " + t.artist
            val script = MusicFilter.scriptOf(text)
            if (script != "other") scriptCount[script] = (scriptCount[script] ?: 0) + 1
            for (genre in MusicFilter.genreHints(text)) {
                genreCount[genre] = (genreCount[genre] ?: 0) + 1
            }
        }
        if (!favoritesOnly) {
            for (genre in MusicFilter.genreHints(store.recentSearches().joinToString(" "))) {
                genreCount[genre] = (genreCount[genre] ?: 0) + 2
            }
        }
        val scriptThreshold = maxOf(2, base.size / 4)
        val scripts = scriptCount.entries
            .filter { it.value >= scriptThreshold }
            .map { it.key }
            .toSet()
        val genres = genreCount.entries
            .sortedByDescending { it.value }
            .take(3)
            .map { it.key }
            .toSet()
        val localNext = HashMap<String, Int>()
        if (!ignoreListening) {
            for (seed in seeds.take(8)) {
                for ((id, count) in store.nextAfter(seed.id, 8)) {
                    localNext[id] = (localNext[id] ?: 0) + count
                }
            }
        }
        val seedYears = all.mapNotNull { MusicFilter.yearIn(it.title) }.distinct()

        // контекст: время суток влияет на подборки по настроению,
        // но не на «Волну» — она должна зависеть только от избранного.
        val contextMoods = if (ignoreListening) {
            emptySet()
        } else {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            when (hour) {
                in 0..5 -> setOf("calm", "sad")
                in 6..11 -> setOf("party", "electronic")
                in 12..17 -> setOf("party", "rap")
                else -> setOf("love", "calm")
            }
        }

        return OnlineRepository.MyWaveTaste(
            seeds = seeds,
            artists = artists,
            disliked = disliked,
            heard = heard,
            preferRu = preferRu,
            moods = moods,
            contextMoods = contextMoods,
            soundTags = sounds,
            seedYears = seedYears,
            languageFilter = SettingsStore.languageFilter.value,
            diversity = SettingsStore.diversity.value,
            scripts = scripts,
            genres = genres,
            localNext = localNext,
        )
    }

    /** Оценка трека, который только что закончился: дослушал или скипнул. */
    private fun evaluateLeft() {
        val id = prevMediaId ?: return
        val t = trackById[id] ?: return
        analyzeAudio(t)
        if (prevDur <= 0) return
        val sig = OnlineRepository.signature(t)
        val ratio = prevPos.toFloat() / prevDur
        runCatching {
            if (ratio >= 0.85f) {
                store.bump(sig, 1)
                rememberSessionSeed(t)
            } else if (ratio <= 0.2f) {
                store.bump(sig, 2)
            }
        }
    }

    private fun rememberSessionSeed(track: Track) {
        if (sessionSeeds.any { it.id == track.id }) return
        sessionSeeds.addLast(track)
        while (sessionSeeds.size > 2) sessionSeeds.removeFirst()
    }

    private fun feedbackPenalty(): (Track) -> Double {
        val stats = store.stats()
        return { track ->
            val s = stats[OnlineRepository.signature(track)] ?: IntArray(5)
            val skip = s[2]
            val complete = s[1]
            val like = s[3]
            when {
                skip >= complete + 2 && like == 0 -> -1.2
                skip > complete -> -0.5
                complete > skip && like > 0 -> 0.25
                else -> 0.0
            }
        }
    }

    private fun analyzeAudio(track: Track) {
        val uri = track.localUri
            ?: _downloaded.value[track.pageUrl ?: track.streamUrl ?: track.id]
            ?: return
        val key = track.id
        if (key.isBlank() || key in audioProfiles || key in audioFailed) return
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch(Dispatchers.IO) {
            val profile = try {
                AudioAnalyzer.analyze(appContext, uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            withContext(Dispatchers.Main) {
                if (profile != null) audioProfiles[key] = profile else audioFailed.add(key)
            }
        }
    }

    fun isDisliked(track: Track): Boolean =
        OnlineRepository.signature(track) in _disliked.value

    fun toggleDislike(track: Track) {
        _disliked.value = store.toggleDislike(track)
        _dislikedTracks.value = store.dislikedTracks()
    }

    /** Скачать текущий трек в память телефона (Музыка/Волна). */
    /** Загрузить текст текущей песни. */
    fun loadLyrics() {
        val track = currentTrack()
        if (track == null) {
            _lyricsError.value = "Нет трека"
            return
        }
        viewModelScope.launch {
            _lyrics.value = null
            _lyricsError.value = null
            _lyricsLoading.value = true
            val text = runCatching {
                LyricsRepository.load(track.title, track.artist)
            }.getOrNull()
            _lyrics.value = text
            if (text.isNullOrBlank()) _lyricsError.value = "Текст не найден"
            _lyricsLoading.value = false
        }
    }

    fun clearLyrics() {
        _lyrics.value = null
        _lyricsError.value = null
        _lyricsLoading.value = false
    }

    fun downloadCurrent() {
        val track = currentTrack() ?: return
        if (isDownloaded(track)) {
            _confirmRemoveDownload.value = track
            return
        }
        if (track.isLocal) {
            _toast.value = "Этот трек уже на телефоне"
            return
        }
        if (_downloadTrackId.value == track.id) {
            cancelDownload()
            return
        }
        if (_downloadTrackId.value != null) {
            _toast.value = "Сначала дождитесь другого скачивания"
            return
        }
        val generation = ++downloadGeneration
        downloadJob = viewModelScope.launch {
            _downloadTrackId.value = track.id
            _downloadProgress.value = 0f
            try {
                val uri = TrackDownloader.download(appContext, track) { p ->
                    _downloadProgress.value = p
                }
                val artwork = runCatching {
                    TrackDownloader.downloadArtwork(appContext, track.artworkUri, uri)
                }.getOrNull()
                store.saveLocalEdit(
                    uri,
                    LocalEdit(
                        title = track.title,
                        artist = track.artist,
                        artworkUri = artwork,
                        sourceUrl = track.pageUrl ?: track.streamUrl,
                    ),
                )
                _downloaded.value = store.markDownloaded(track, uri)
                loadLocal()
                _toast.value = "Скачано: ${track.title}"
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                _toast.value = "Не удалось скачать: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                if (generation == downloadGeneration) {
                    _downloadProgress.value = null
                    _downloadTrackId.value = null
                    downloadJob = null
                }
            }
        }
    }

    fun confirmRemoveDownload() {
        val track = _confirmRemoveDownload.value ?: return
        _confirmRemoveDownload.value = null
        removeDownloaded(track)
    }

    fun dismissRemoveDownload() {
        _confirmRemoveDownload.value = null
    }

    fun cancelDownload() {
        if (downloadJob == null && _downloadTrackId.value == null) return
        downloadGeneration++
        downloadJob?.cancel()
        downloadJob = null
        _downloadProgress.value = null
        _downloadTrackId.value = null
        _toast.value = "Скачивание отменено"
    }

    fun removeDownloaded(track: Track) {
        val entry = if (track.isLocal) {
            _downloaded.value.entries.firstOrNull { it.value == track.localUri }
        } else {
            val key = track.pageUrl ?: track.streamUrl ?: track.id
            _downloaded.value.entries.firstOrNull { it.key == key }
        }
        val uri = entry?.value ?: run {
            _toast.value = "Скачанной копии нет"
            return
        }
        val deleted = runCatching {
            appContext.contentResolver.delete(android.net.Uri.parse(uri), null, null)
        }.getOrDefault(0)
        if (deleted <= 0) {
            _toast.value = "Не удалось удалить файл"
            return
        }
        deleteDownloadedCover(uri)
        store.removeLocalEdit(uri)
        _downloaded.value = store.removeDownloadedByUri(uri)
        _hiddenLocal.value = store.removeHiddenByUri(uri)
        _localTracks.value = _localTracks.value.filterNot { it.localUri == uri }
        dropDeletedLocalFromPlayer(uri)
        loadLocal()
        _toast.value = "Скачанная копия удалена"
    }

    private fun deleteDownloadedCover(uri: String) {
        val cover = store.localEdits()[uri]?.artworkUri ?: return
        runCatching {
            val path = android.net.Uri.parse(cover).path ?: return@runCatching
            val file = java.io.File(path)
            val coversDir = java.io.File(appContext.filesDir, "covers")
            if (file.canonicalPath.startsWith(coversDir.canonicalPath + java.io.File.separator)) {
                file.delete()
            }
        }
    }

    /** Вызывается после системного подтверждения удаления файла. */
    fun onLocalDeleted(track: Track) {
        val uri = track.localUri ?: return
        store.removeLocalEdit(uri)
        store.removeHiddenByUri(uri)
        _downloaded.value = store.removeDownloadedByUri(uri)
        store.removeTrackFromLibrary(track)
        _favorites.value = store.favorites()
        _playlists.value = store.playlists()
        _history.value = store.history()
        _hiddenLocal.value = store.hiddenLocal()
        _localTracks.value = _localTracks.value.filterNot { it.localUri == uri }
        dropDeletedLocalFromPlayer(uri, track.id)
        loadLocal()
        _toast.value = "Файл удалён с устройства"
    }

    /** Убирает удалённый локальный файл из очереди и с экрана плеера сразу. */
    private fun dropDeletedLocalFromPlayer(uri: String, trackId: String? = null) {
        val c = _controller.value ?: return
        var removed = false
        for (i in c.mediaItemCount - 1 downTo 0) {
            val item = c.getMediaItemAt(i)
            val itemUri = item.localConfiguration?.uri?.toString()
            if (itemUri == uri || (trackId != null && item.mediaId == trackId)) {
                c.removeMediaItem(i)
                removed = true
            }
        }
        if (removed && c.mediaItemCount == 0) {
            runCatching { c.stop() }
            runCatching { c.clearMediaItems() }
            store.clearPlayback()
            _now.value = null
            _queue.value = emptyList()
            _currentIndex.value = -1
            _position.value = 0L
            _duration.value = 0L
            _isPlaying.value = false
        }
    }

    /**
     * Играет ссылку в основном плеере. Понимает YouTube-ссылки в любом виде
     * (youtu.be, music.youtube.com, shorts) и обычные http(s)-ссылки.
     */
    fun playLink(input: String, onResult: (Boolean) -> Unit = {}) {
        val link = OnlineRepository.linkFromInput(input)
        if (link == null) {
            _searchError.value = "Вставьте ссылку на YouTube или другой источник"
            onResult(false)
            return
        }
        viewModelScope.launch {
            _searching.value = true
            _searchError.value = null
            try {
                val resolved = OnlineRepository.resolve(link)
                playSingle(
                    Track(
                        id = link,
                        title = resolved.title.ifBlank { link },
                        artist = resolved.artist,
                        durationMs = resolved.durationMs,
                        pageUrl = link,
                        artworkUri = resolved.thumbUrl,
                        source = TrackSource.OTHER,
                    ),
                )
                onResult(true)
            } catch (e: Exception) {
                _searchError.value = "Не удалось открыть ссылку: ${e.message ?: "ошибка"}"
                onResult(false)
            } finally {
                _searching.value = false
            }
        }
    }

    fun loadLocal() {
        if (_loadingLocal.value) return
        viewModelScope.launch {
            _loadingLocal.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val edits = store.localEdits()
                    val hidden = _hiddenLocal.value.mapNotNull { it.localUri }.toSet()
                    val pageByLocal = store.downloaded().entries.associate { (page, uri) -> uri to page }
                    val tracks = LocalLibrary.load(appContext)
                        .filter { track -> track.localUri?.let { it in hidden } != true }
                        .map { track ->
                            val edited = track.localUri?.let { edits[it] }
                                ?.let { LocalLibrary.applyEdit(track, it) }
                                ?: track
                            if (edited.pageUrl == null) {
                                edited.localUri?.let { pageByLocal[it] }
                                    ?.let { edited.copy(pageUrl = it) }
                                    ?: edited
                            } else {
                                edited
                            }
                        }
                    val dislikedTracks = if (_disliked.value.isNotEmpty()) {
                        store.syncDislikedTracks(
                            _favorites.value + _history.value + tracks,
                        )
                    } else {
                        null
                    }
                    tracks to dislikedTracks
                }
                _localTracks.value = result.first
                result.second?.let { _dislikedTracks.value = it }
            } catch (_: Exception) {
                _localTracks.value = emptyList()
            } finally {
                _loadingLocal.value = false
            }
        }
    }

    fun hideLocal(track: Track) {
        _hiddenLocal.value = store.hideLocal(track)
        _localTracks.value = _localTracks.value.filterNot {
            it.localUri != null && it.localUri == track.localUri
        }
        _toast.value = "Скрыто. Вернуть можно в «Скрытых»"
    }

    fun restoreLocal(track: Track) {
        _hiddenLocal.value = store.restoreLocal(track)
        loadLocal()
    }

    fun saveLocalEdit(
        track: Track,
        title: String,
        artist: String,
        artworkUri: String?,
        trimStartMs: Long,
        trimEndMs: Long,
    ) {
        val uri = track.localUri ?: return
        val edit = LocalEdit(
            title = title.trim(),
            artist = artist.trim(),
            artworkUri = artworkUri,
            trimStartMs = trimStartMs.coerceAtLeast(0L),
            trimEndMs = trimEndMs.coerceAtLeast(0L),
            isCopy = track.isCopy,
            sourceUrl = store.localEdits()[uri]?.sourceUrl ?: track.pageUrl,
        )
        store.saveLocalEdit(uri, edit)
        val edited = LocalLibrary.applyEdit(track, edit)
        trackById[edited.id] = edited
        _localTracks.value = _localTracks.value.map {
            if (it.localUri == uri) edited else it
        }
        loadLocal()
        _toast.value = "Сохранено"
    }

    fun createLocalCopy(
        track: Track,
        title: String,
        artist: String,
        artworkUri: String?,
        trimStartMs: Long,
        trimEndMs: Long,
    ) {
        if (_exporting.value) return
        viewModelScope.launch {
            _exporting.value = true
            try {
                var trimmed = true
                val baseTitle = title.trim().ifBlank { track.title }
                val copyTitle = if (baseTitle.contains("· копия", true)) {
                    baseTitle
                } else {
                    "$baseTitle · копия"
                }
                val uri = runCatching {
                    TrimExporter.export(
                        appContext, track, copyTitle, artist,
                        trimStartMs.coerceAtLeast(0L), trimEndMs.coerceAtLeast(0L),
                    )
                }.getOrElse {
                    trimmed = false
                    TrimExporter.copyOriginal(appContext, track, copyTitle)
                }
                store.saveLocalEdit(
                    uri,
                    LocalEdit(
                        title = copyTitle,
                        artist = artist.trim(),
                        artworkUri = artworkUri,
                        trimStartMs = if (trimmed) 0L else trimStartMs,
                        trimEndMs = if (trimmed) 0L else trimEndMs,
                        isCopy = true,
                        sourceUrl = track.pageUrl,
                    ),
                )
                _toast.value = "Копия создана"
                loadLocal()
            } catch (e: Exception) {
                _toast.value = "Не удалось создать копию: ${e.message ?: "ошибка"}"
            } finally {
                _exporting.value = false
            }
        }
    }

    fun createLocalCut(
        track: Track,
        title: String,
        artist: String,
        artworkUri: String?,
        trimStartMs: Long,
        trimEndMs: Long,
        flagsMs: List<Long>,
    ) {
        if (_exporting.value) return
        viewModelScope.launch {
            _exporting.value = true
            try {
                val start = trimStartMs.coerceAtLeast(0L)
                val end = if (trimEndMs > start) trimEndMs else track.durationMs
                val segments = keptSegments(start, end, flagsMs)
                if (segments.isEmpty()) {
                    _toast.value = "Нечего вырезать"
                    return@launch
                }
                val baseTitle = title.trim().ifBlank { track.title }
                val cutTitle = if (baseTitle.contains("· копия", true)) {
                    baseTitle
                } else {
                    "$baseTitle · копия"
                }
                val uri = TrimExporter.exportSegments(
                    appContext, track, cutTitle, artist, segments,
                )
                store.saveLocalEdit(
                    uri,
                    LocalEdit(
                        title = cutTitle,
                        artist = artist.trim(),
                        artworkUri = artworkUri,
                        trimStartMs = 0L,
                        trimEndMs = 0L,
                        isCopy = true,
                        sourceUrl = track.pageUrl,
                    ),
                )
                _toast.value = "Вырезано"
                loadLocal()
            } catch (e: Exception) {
                _toast.value = "Не удалось вырезать: ${e.message ?: "ошибка"}"
            } finally {
                _exporting.value = false
            }
        }
    }

    fun findArtist(title: String, onResult: (String?) -> Unit) {
        val query = title.trim()
        if (query.isBlank()) {
            onResult(null)
            return
        }
        viewModelScope.launch {
            val found = runCatching {
                OnlineRepository.search(ServiceList.YouTube, query, 8)
                    .firstOrNull { it.artist.isNotBlank() }
                    ?.artist
            }.getOrNull()
            onResult(found)
        }
    }

    fun loadTrend(id: String, force: Boolean = false) {
        if (id == "recommended") return
        if (id in _trendLoading.value || id in trendStarting) return
        if (!force && _trendTracks.value[id]?.isNotEmpty() == true) return
        trendStarting += id
        _trendLoading.value = _trendLoading.value + id
        viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) { store.loadTrend(id) }
                if (cached.isNotEmpty()) {
                    _trendTracks.value = _trendTracks.value + (id to cached)
                    val fresh = withContext(Dispatchers.IO) {
                        store.trendAgeMs(id) < TREND_TTL_MS
                    }
                    if (!force && fresh) return@launch
                }
                val list = OnlineRepository.trending(id)
                if (list.isNotEmpty()) {
                    _trendTracks.value = _trendTracks.value + (id to list)
                    withContext(Dispatchers.IO) { store.saveTrend(id, list) }
                }
            } catch (_: Exception) {
            } finally {
                trendStarting -= id
                _trendLoading.value = _trendLoading.value - id
            }
        }
    }

    /** Рекомендации по настроению: избранное, история, скипы, поиск, жанр и звук. */
    fun loadMood(mood: String, force: Boolean = false) {
        if (mood in _moodLoading.value || mood in moodStarting) return
        if (!force && _moodTracks.value[mood]?.isNotEmpty() == true) return
        moodStarting += mood
        _moodLoading.value = _moodLoading.value + mood
        viewModelScope.launch {
            try {
                if (_moodTracks.value[mood].isNullOrEmpty()) {
                    val cached = withContext(Dispatchers.IO) { store.loadMood(mood) }
                    if (cached.isNotEmpty()) {
                        _moodTracks.value = _moodTracks.value + (mood to cached)
                        val fresh = withContext(Dispatchers.IO) {
                            store.moodAgeMs(mood) < MOOD_TTL_MS
                        }
                        if (!force && fresh) return@launch
                    }
                }
                val list = OnlineRepository.recommendMood(
                    mood,
                    buildTaste(),
                    limit = 60,
                    rotation = ++moodRotation,
                )
                if (list.isNotEmpty()) {
                    _moodTracks.value = _moodTracks.value + (mood to list)
                    withContext(Dispatchers.IO) { store.saveMood(mood, list) }
                }
            } catch (_: Exception) {
            } finally {
                moodStarting -= mood
                _moodLoading.value = _moodLoading.value - mood
            }
        }
    }

    // ---- Очередь ---------------------------------------------------------

    fun removeFromQueue(index: Int) {
        val c = _controller.value ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun queueTrackAt(index: Int): Track? {
        val c = _controller.value ?: return null
        if (index !in 0 until c.mediaItemCount) return null
        return trackFromMediaItem(c.getMediaItemAt(index))
    }

    private fun trackFromMediaItem(item: MediaItem): Track {
        val uri = item.localConfiguration?.uri
        val md = item.mediaMetadata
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
        trackById[item.mediaId]?.let { return it }
        return Track(
            id = item.mediaId,
            title = md.title?.toString().orEmpty().ifBlank { "Без названия" },
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString().orEmpty(),
            pageUrl = page,
            localUri = local,
            artworkUri = md.artworkUri?.toString(),
            source = if (page != null) TrackSource.YOUTUBE else TrackSource.LOCAL,
        )
    }

    /** Подписи недавно прослушанного (последние N из истории) - чтобы не повторять сразу. */
    private fun recentlyHeard(limit: Int = 10): Set<String> =
        _history.value.take(limit)
            .map { OnlineRepository.signature(it) }
            .filter { it.isNotBlank() }
            .toSet()

    /**
     * Перестраивает очередь: текущий трек - первым, дальше похожие,
     * без повторов и без уже прослушанных. Текущий трек продолжает играть.
     */
    private fun rebuildSimilarQueue(anchor: Track? = null) {
        val c = _controller.value ?: run {
            _similarLoading.value = false
            return
        }
        val track = anchor ?: currentTrack() ?: run {
            _similarLoading.value = false
            return
        }
        styleAnchor = track
        extendGeneration++
        sessionSeeds.clear()
        sessionSeeds.addLast(track)

        val generation = ++similarGeneration
        similarJob?.cancel()
        loadingSimilar = true
        _similarActive.value = false
        _similarLoading.value = true
        similarJob = viewModelScope.launch {
            try {
                val penalty = withContext(Dispatchers.IO) { feedbackPenalty() }
                val related = OnlineRepository.related(
                    track,
                    penalty,
                    audioProfiles[track.id],
                )
                if (generation != similarGeneration) return@launch
                val recent = recentlyHeard()
                val cc = _controller.value ?: return@launch
                val currentIndex = cc.currentMediaItemIndex
                if (currentIndex !in 0 until cc.mediaItemCount) return@launch
                val seen = HashSet<String>()
                seen.add(OnlineRepository.signature(track))
                val fresh = related.asSequence()
                    .filter { it.id != track.id }
                    .filter { OnlineRepository.signature(it) !in _disliked.value }
                    .filter {
                        val sig = OnlineRepository.signature(it)
                        sig.isBlank() || (sig !in recent && seen.add(sig))
                    }
                    .take(40)
                    .toList()
                if (fresh.isEmpty()) return@launch
                // Не трогаем текущий элемент и его позицию: иначе ExoPlayer
                // перезапускает песню с начала. Меняем только хвост очереди.
                if (cc.mediaItemCount > currentIndex + 1) {
                    cc.removeMediaItems(currentIndex + 1, cc.mediaItemCount)
                }
                for (t in fresh) trackById[t.id] = t
                cc.addMediaItems(fresh.map { TrackMediaItem.toMediaItem(it) })
                _similarActive.value = true
            } catch (_: Exception) {
            } finally {
                if (generation == similarGeneration) {
                    loadingSimilar = false
                    _similarLoading.value = false
                    similarJob = null
                }
            }
        }
    }

    // ---- Похожие треки («радио») ----------------------------------------

    private var loadingSimilar = false
    private var similarJob: kotlinx.coroutines.Job? = null
    private var similarGeneration = 0
    private var extendGeneration = 0
    private var similarSnapshot: SimilarSnapshot? = null
    private var restoringQueue = false

    /** Песня-«якорь» сессии: под неё держим автопродление, чтобы не уезжать в другой жанр. */
    private var styleAnchor: Track? = null

    private val sessionSeeds = ArrayDeque<Track>()
    private val audioProfiles = HashMap<String, AudioProfile>()
    private val audioFailed = HashSet<String>()
    private var analysisJob: Job? = null

    /** Кнопка «Похожие»: включить подбор или вернуть исходную очередь. */
    fun toggleSimilar() {
        if (_similarLoading.value) return
        if (_similarActive.value) {
            restoreOriginalQueue()
        } else {
            snapshotOriginalQueue()
            rebuildSimilarQueue()
        }
    }

    private fun snapshotOriginalQueue() {
        val c = _controller.value ?: return
        if (c.mediaItemCount == 0) return
        val tracks = ArrayList<Track>(c.mediaItemCount)
        for (i in 0 until c.mediaItemCount) tracks.add(trackFromMediaItem(c.getMediaItemAt(i)))
        similarSnapshot = SimilarSnapshot(tracks, c.currentMediaItemIndex)
    }

    /** Текущая песня продолжает играть, а следующие снова идут из исходной очереди. */
    private fun restoreOriginalQueue() {
        val snap = similarSnapshot
        similarJob?.cancel()
        similarJob = null
        similarGeneration++
        loadingSimilar = false
        _similarLoading.value = false
        _similarActive.value = false
        similarSnapshot = null
        styleAnchor = null
        extendGeneration++
        sessionSeeds.clear()
        val c = _controller.value ?: return
        if (snap == null) return
        restoringQueue = true
        try {
            runCatching {
                val cur = c.currentMediaItemIndex
                if (cur !in 0 until c.mediaItemCount) return@runCatching
                if (cur > 0) c.removeMediaItems(0, cur)
                if (c.mediaItemCount > 1) c.removeMediaItems(1, c.mediaItemCount)
                val seen = HashSet<String>()
                c.currentMediaItem?.mediaId?.let { seen.add(it) }
                val items = ArrayList<MediaItem>()
                for (t in snap.tracks.drop(snap.index + 1)) {
                    if (seen.add(t.id)) {
                        trackById[t.id] = t
                        items.add(TrackMediaItem.toMediaItem(t))
                    }
                }
                if (items.isNotEmpty()) c.addMediaItems(items)
            }
        } finally {
            restoringQueue = false
        }
        persistPlayback()
    }

    /**
     * Похожие по смыслу: берём текст из LRCLIB, вытаскиваем ключевые
     * слова/настроения и ищем по ним.
     */
    fun addSimilarByMeaning() {
        val track = currentTrack() ?: return
        viewModelScope.launch {
            _toast.value = "Ищу похожие по смыслу…"
            val text = _lyrics.value ?: runCatching {
                LyricsRepository.load(track.title, track.artist)
            }.getOrNull()
            if (text.isNullOrBlank()) {
                _toast.value = "Сначала загрузи текст песни"
                return@launch
            }
            val words = (MeaningExtractor.keywords(text) + MeaningExtractor.moods(text)).distinct()
            if (words.isEmpty()) {
                _toast.value = "Не удалось выделить смысл"
                return@launch
            }
            val similar = runCatching {
                OnlineRepository.similarByMeaning(track, words)
            }.getOrDefault(emptyList())
            if (similar.isEmpty()) {
                _toast.value = "Похожих по смыслу не нашлось"
                return@launch
            }
            val controller = _controller.value ?: return@launch
            val existing = HashSet<String>()
            for (i in 0 until controller.mediaItemCount) {
                existing.add(controller.getMediaItemAt(i).mediaId)
            }
            val items = similar
                .filter { it.id !in existing }
                .filter { OnlineRepository.signature(it) !in _disliked.value }
                .map { TrackMediaItem.toMediaItem(it) }
                .take(15)
            if (items.isEmpty()) {
                _toast.value = "Новых похожих не нашлось"
                return@launch
            }
            controller.addMediaItems(items)
            for (t in similar) trackById[t.id] = t
            _toast.value = "Добавлено ${items.size} похожих по смыслу"
        }
    }

    private fun maybeExtendQueue(play: Boolean = false, force: Boolean = false) {
        if (restoringQueue) return
        val c = _controller.value ?: return
        if (c.mediaItemCount == 0) return
        val nearEnd = c.currentMediaItemIndex >= c.mediaItemCount - 2
        if (!force && !play && !nearEnd) return
        if (loadingSimilar) return
        val prevAnchor = styleAnchor
        val anchor = prevAnchor ?: currentTrack() ?: return
        if (prevAnchor == null) styleAnchor = anchor
        val generation = ++extendGeneration

        loadingSimilar = true
        viewModelScope.launch {
            try {
                val cc = _controller.value ?: return@launch
                val existingTracks = ArrayList<Track>(cc.mediaItemCount)
                val existingIds = HashSet<String>()
                for (i in 0 until cc.mediaItemCount) {
                    val t = trackFromMediaItem(cc.getMediaItemAt(i))
                    existingTracks.add(t)
                    existingIds.add(t.id)
                }
                val recent = recentlyHeard()
                val penalty = withContext(Dispatchers.IO) { feedbackPenalty() }
                val seeds = ArrayList<Track>()
                seeds.add(anchor)
                for (t in sessionSeeds) {
                    if (seeds.none { it.id == t.id }) seeds.add(t)
                    if (seeds.size >= 3) break
                }
                val pool = LinkedHashMap<String, ScoredCandidate>()
                for (s in seeds) {
                    val seedAudio = audioProfiles[s.id]
                    val candidates = runCatching {
                        OnlineRepository.relatedRanked(s, penalty, seedAudio)
                    }.getOrDefault(emptyList())
                    for (cand in candidates) {
                        val sig = OnlineRepository.signature(cand.track)
                        if (cand.track.id in existingIds) continue
                        if (sig in _disliked.value || sig in recent) continue
                        val old = pool[cand.track.id]
                        pool[cand.track.id] = if (old == null) {
                            cand
                        } else {
                            cand.copy(
                                score = maxOf(old.score, cand.score),
                                shared = old.shared || cand.shared,
                            )
                        }
                    }
                    if (pool.size >= 40) break
                }
                var selected = RecommendationPolicy.compose(
                    pool.values.toList(),
                    existing = existingTracks,
                    limit = 20,
                    medium = true,
                )
                if (generation != extendGeneration) return@launch
                if (selected.isEmpty()) {
                    val current = currentTrack()
                    if (current != null && current.id != anchor.id) {
                        val fallback = runCatching {
                            OnlineRepository.relatedRanked(
                                current,
                                penalty,
                                audioProfiles[current.id],
                            )
                        }.getOrDefault(emptyList())
                        selected = RecommendationPolicy.compose(
                            fallback,
                            existing = existingTracks,
                            limit = 20,
                            medium = true,
                        )
                        if (selected.isNotEmpty()) {
                            if (generation != extendGeneration) return@launch
                            styleAnchor = current
                            sessionSeeds.clear()
                            sessionSeeds.addLast(current)
                        }
                    }
                }
                if (selected.isEmpty()) {
                    if (generation == extendGeneration) styleAnchor = prevAnchor
                    return@launch
                }
                if (generation != extendGeneration) return@launch
                cc.addMediaItems(selected.map { TrackMediaItem.toMediaItem(it) })
                for (t in selected) trackById[t.id] = t
                if (play) {
                    cc.seekToNextMediaItem()
                    cc.prepare()
                    cc.play()
                }
            } catch (_: Exception) {
            } finally {
                loadingSimilar = false
            }
        }
    }

    /** Сохраняет очередь и позицию, чтобы плеер не сбрасывался после смерти сервиса. */
    fun savePlaybackState() = persistPlayback()

    fun restorePlaybackIfEmpty() {
        val c = _controller.value ?: return
        if (runCatching { c.mediaItemCount == 0 }.getOrDefault(false)) {
            restorePlayback(c)
        }
    }

    private fun persistPlayback() {
        if (restoringPlayback || restoringQueue) return
        val c = _controller.value ?: return
        if (c.mediaItemCount == 0) return
        val index = c.currentMediaItemIndex
        if (index !in 0 until c.mediaItemCount) return
        val tracks = ArrayList<Track>(c.mediaItemCount)
        for (i in 0 until c.mediaItemCount) tracks.add(trackFromMediaItem(c.getMediaItemAt(i)))
        val position = c.currentPosition.coerceAtLeast(0L)
        val anchorId = styleAnchor?.id
        val shuffle = c.shuffleModeEnabled
        val repeat = c.repeatMode
        viewModelScope.launch(Dispatchers.IO) {
            store.savePlayback(tracks, index, position, anchorId, shuffle, repeat)
        }
    }

    private fun restorePlayback(c: MediaController) {
        if (restoringPlayback) return
        restoringPlayback = true
        viewModelScope.launch {
            var restored = false
            try {
                val snap = withContext(Dispatchers.IO) { store.loadPlayback() }
                if (snap != null && snap.tracks.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        if (_controller.value === c && c.mediaItemCount == 0) {
                            trackById.clear()
                            snap.tracks.forEach { trackById[it.id] = it }
                            val items = snap.tracks.map { TrackMediaItem.toMediaItem(it) }
                            val index = snap.index.coerceIn(0, items.lastIndex)
                            c.setMediaItems(items, index, snap.positionMs)
                            c.shuffleModeEnabled = snap.shuffle
                            c.repeatMode = snap.repeatMode
                            c.prepare()
                            c.pause()
                            styleAnchor = snap.anchorId?.let { id ->
                                snap.tracks.firstOrNull { it.id == id }
                            } ?: snap.tracks.getOrNull(index)
                            sessionSeeds.clear()
                            styleAnchor?.let { sessionSeeds.addLast(it) }
                            _position.value = snap.positionMs
                            refresh(c)
                            restored = true
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                restoringPlayback = false
            }
            if (restored) persistPlayback()
        }
    }

    fun recentSearches(): List<String> = runCatching { store.recentSearches() }.getOrDefault(emptyList())

    fun clearRecentSearches() {
        runCatching { store.clearSearches() }
    }

    override fun onCleared() {
        _controller.value?.release()
        _controller.value = null
        super.onCleared()
    }
}
