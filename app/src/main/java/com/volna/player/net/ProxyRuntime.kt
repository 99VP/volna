package com.volna.player.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.volna.player.data.OnlineRepository
import com.volna.player.data.SettingsStore
import com.volna.player.util.DoH
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.ServiceList
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class ProtocolTest(
    val name: String,
    val ok: Boolean,
    val elapsedMs: Long,
)

data class StrategyCheck(
    val index: Int,
    val name: String,
    val successes: Int,
    val total: Int,
    val ttfbMs: Long,
)

data class MediaTestResult(
    val ok: Boolean,
    val bytes: Int,
    val elapsedMs: Long,
    val detail: String,
)

enum class BypassState {
    /** Пользователь выключил обход в настройках. */
    DISABLED,
    /** Идёт запуск и проверка. */
    STARTING,
    /** Локальный обход работает. */
    READY,
    /** Сеть не блокирует YouTube: обход не нужен, идём напрямую. */
    DIRECT,
    /** В системе включён другой VPN: обход приостановлен, чтобы не мешать. */
    VPN_ACTIVE,
    /** Запустить/проверить не удалось. */
    FAILED,
}

/**
 * Локальный обход DPI и выбор прокси для OkHttp.
 * При чужом VPN обход приостанавливается; стратегии проверяются реальным TLS через SOCKS.
 */
object ProxyRuntime {

    private const val PROBE_HOST = "www.youtube.com"

    private val checkHosts = listOf(
        "www.youtube.com",
        "youtubei.googleapis.com",
        "i.ytimg.com",
    )

    /** Проверяем не только страницу, но и API/медиа-CDN: DPI режет их по-разному. */
    private val probeHosts = listOf(
        PROBE_HOST,
        "youtubei.googleapis.com",
        "redirector.googlevideo.com",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val proxy = ByeDpiProxy()
    private var httpProxy: LocalHttpProxy? = null
    private val mutex = Mutex()

    private val _state = MutableStateFlow(BypassState.DISABLED)
    val state: StateFlow<BypassState> = _state.asStateFlow()

    private val _detail = MutableStateFlow("")
    val detail: StateFlow<String> = _detail.asStateFlow()

    private val _strategy = MutableStateFlow("")
    val strategy: StateFlow<String> = _strategy.asStateFlow()

    /** Результаты проверки стратегий: обновляются по мере готовности. */
    private val _tests = MutableStateFlow<List<ProtocolTest>>(emptyList())
    val tests: StateFlow<List<ProtocolTest>> = _tests.asStateFlow()

    private val _best = MutableStateFlow<StrategyCheck?>(null)
    val best: StateFlow<StrategyCheck?> = _best.asStateFlow()

    @Volatile
    private var ready = false

    @Volatile
    private var useRelay = false

    @Volatile
    private var lastCheckAt = 0L

    @Volatile
    private var lastRetuneAt = 0L

    @Volatile
    private var directVerifiedAt = 0L

    @Volatile
    private var failureWindowStart = 0L

    @Volatile
    private var failureCount = 0

    private val failureLock = Any()

    /** Курсор ручного перебора стратегий на экране диагностики. */
    private var manualCursor = -1

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var networkCallbackRegistered = false

    /** Домены, которые имеет смысл пускать через локальный обход. */
    private val mediaHosts = listOf(
        "googlevideo.com", "ytimg.com", "ggpht.com", "googleusercontent.com",
        "sndcdn.com", "bcbits.com",
    )

    /** API/страницы, которые пробуем напрямую, а через обход — только если
     *  прямой запрос не удался. */
    private val apiHosts = listOf(
        "youtube.com", "youtu.be", "youtube-nocookie.com", "yt.be",
        "googlevideo.com", "ytimg.com", "ggpht.com", "googleusercontent.com",
        "googleapis.com", "gstatic.com", "google.com",
        "soundcloud.com", "sndcdn.com", "bandcamp.com", "bcbits.com",
        "github.com", "githubusercontent.com",
        "objects.githubusercontent.com", "api.github.com",
    )

    private fun matches(host: String, domains: List<String>): Boolean {
        val h = host.lowercase()
        return domains.any { h == it || h.endsWith(".$it") }
    }

    private fun selectorFor(domains: List<String>): ProxySelector = object : ProxySelector() {
        override fun select(uri: URI): List<Proxy> {
            val host = uri.host.orEmpty()
            if (!matches(host, domains)) return listOf(Proxy.NO_PROXY)
            // Внешний прокси (например, локальный SOCKS VLESS-клиента) важнее
            // ByeDPI и работает даже при включённом системном VPN.
            if (SettingsStore.bypass.value) {
                val ext = externalProxy()
                if (ext != null && !isStaleXrayProxy(ext)) return listOf(ext)
            }
            if (!ready) return listOf(Proxy.NO_PROXY)
            return if (useRelay) {
                val relay = httpProxy?.port ?: 0
                if (relay <= 0) listOf(Proxy.NO_PROXY)
                else listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", relay)))
            } else {
                val socks = proxy.port
                if (socks <= 0) listOf(Proxy.NO_PROXY)
                else listOf(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socks)))
            }
        }

        override fun connectFailed(uri: URI, sa: SocketAddress, ioe: java.io.IOException) {
            if (!ready) return
            val host = uri.host.orEmpty()
            // Обложки/мелочь не должны перезапускать обход во время музыки.
            if (!host.endsWith("googlevideo.com") &&
                !host.endsWith("youtube.com") &&
                !host.endsWith("googleapis.com")
            ) {
                return
            }
            BypassLog.add("Сбой соединения через обход: $host")
            val context = appContext ?: return
            val now = System.currentTimeMillis()

            // Одиночный сбой — не повод рвать играющий трек и гасить обход.
            // Считаем сбои в окне 20 секунд и перезапускаемся только после трёх.
            synchronized(failureLock) {
                if (now - failureWindowStart > 20_000L) {
                    failureWindowStart = now
                    failureCount = 0
                }
                failureCount++
                if (failureCount < 3) return
                failureCount = 0
            }
            if (now - lastRetuneAt < 60_000L) return
            lastRetuneAt = now
            // Не сбрасываем ready сразу: текущие соединения должны дожить
            // до момента, когда новый обход уже поднят.
            scope.launch { refreshNow(context, force = true, networkChanged = true) }
        }
    }

    /** Только медиа-CDAT: используется ExoPlayer и загрузчиком файлов. */
    val mediaProxySelector: ProxySelector = selectorFor(mediaHosts)

    /** API/поиск: используется как запасной путь, если прямой запрос упал. */
    val apiProxySelector: ProxySelector = selectorFor(apiHosts)

    val isReady: Boolean
        get() = ready || (SettingsStore.bypass.value && externalProxy() != null)

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        registerNetworkCallback(app)
        scope.launch { refreshNow(app, force = false, networkChanged = false) }
    }

    /** Вызывать при каждом возврате в приложение (ON_RESUME). */
    fun refresh(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        appContext = app
        scope.launch { refreshNow(app, force, networkChanged = false) }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        SettingsStore.setBypass(enabled)
        val app = context.applicationContext
        appContext = app
        scope.launch { refreshNow(app, force = true, networkChanged = true) }
    }

    /** Принудительно подобрать обход заново (кнопка «Проверить»). */
    fun retry(context: Context) {
        val app = context.applicationContext
        appContext = app
        scope.launch { refreshNow(app, force = true, networkChanged = true) }
    }

    /**
     * Запрос не прошёл ни через обход, ни напрямую — возможно, стратегия
     * перестала работать. Повторяем подбор, но не чаще раза в минуту.
     */
    fun requestRetune() {
        val context = appContext ?: return
        val now = System.currentTimeMillis()
        if (now - lastRetuneAt < 60_000L) return
        lastRetuneAt = now
        BypassLog.add("Запрос не прошёл — повторяю подбор обхода")
        refresh(context, force = true)
    }

    /** Переподключение к новой сети: старая стратегия может не работать. */
    private fun registerNetworkCallback(context: Context) {
        if (networkCallbackRegistered) return
        networkCallbackRegistered = true
        val cm = runCatching {
            context.getSystemService(ConnectivityManager::class.java)
        }.getOrNull() ?: return
        var firstEvent = true
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Регистрация сразу присылает текущую сеть — это не смена сети.
                if (firstEvent) {
                    firstEvent = false
                    return
                }
                BypassLog.add("Сеть изменилась — проверяю обход заново")
                scope.launch {
                    refreshNow(context, force = true, networkChanged = true)
                }
            }

            override fun onLost(network: Network) {
                scope.launch {
                    refreshNow(context, force = true, networkChanged = true)
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
            .onFailure { BypassLog.add("Не удалось слушать смену сети: ${it.message}") }
    }

    private suspend fun refreshNow(
        context: Context,
        force: Boolean,
        networkChanged: Boolean,
    ) = mutex.withLock {
        withContext(Dispatchers.IO) {
            refreshLocked(context, force, networkChanged)
        }
    }

    private fun refreshLocked(context: Context, force: Boolean, networkChanged: Boolean) {
        if (!SettingsStore.bypass.value) {
            stop()
            _state.value = BypassState.DISABLED
            _detail.value = ""
            _strategy.value = ""
            return
        }

        // Повторные ON_RESUME/инициализация не должны запускать проверку
        // заново, пока одна уже идёт, и не должны долбить сеть после ошибки.
        if (!force) {
            if (_state.value == BypassState.STARTING) return
            if (_state.value == BypassState.FAILED &&
                System.currentTimeMillis() - lastCheckAt < 120_000L
            ) {
                return
            }
        }

        val external = externalProxy()?.takeUnless { isStaleXrayProxy(it) }
        if (external != null) {
            _state.value = BypassState.STARTING
            ready = false
            stop()
            _detail.value = "Проверяю внешний прокси…"
            val address = external.address() as? InetSocketAddress
            if (address != null &&
                (address.hostString == "127.0.0.1" || address.hostString == "localhost")
            ) {
                // Встроенный Xray поднимает SOCKS не мгновенно — подождём.
                val deadline = System.currentTimeMillis() + 10_000L
                while (System.currentTimeMillis() < deadline && !portOpen(address.port)) {
                    Thread.sleep(200L)
                }
            }
            if (probeTls(external, probeTarget(PROBE_HOST), PROBE_HOST, 6_000)) {
                ready = true
                lastCheckAt = System.currentTimeMillis()
                lastRetuneAt = lastCheckAt
                _state.value = BypassState.READY
                _strategy.value = "внешний прокси"
                _detail.value = "Работает через внешний прокси"
                BypassLog.add("Внешний прокси доступен: ${SettingsStore.proxy.value}")
            } else {
                _state.value = BypassState.FAILED
                _strategy.value = ""
                _detail.value = "Внешний прокси не отвечает"
                BypassLog.add("Внешний прокси не отвечает: ${SettingsStore.proxy.value}")
            }
            return
        }

        if (isVpnActive(context)) {
            stop()
            _state.value = BypassState.VPN_ACTIVE
            _detail.value = ""
            _strategy.value = ""
            BypassLog.add("Обход на паузе: в системе включён VPN")
            return
        }

        val active = proxy.isRunning || httpProxy?.isRunning == true
        if (!networkChanged && ready && active) {
            if (!force || System.currentTimeMillis() - lastCheckAt < 60_000L) {
                _state.value = BypassState.READY
                return
            }
        }
        if (!networkChanged && !force && _state.value == BypassState.DIRECT &&
            System.currentTimeMillis() - directVerifiedAt < 120_000L
        ) {
            return
        }

        _state.value = BypassState.STARTING
        ready = false
        stop()
        _strategy.value = ""
        if (networkChanged) BypassLog.add("Проверяю обход для текущей сети")

        if (!ByeDpiProxy.isNativeAvailable()) {
            BypassLog.add("Нет native-библиотеки ByeDPI — останется только встроенный split")
        }

        val count = ByeDpiProxy.strategyCount
        val names = ByeDpiProxy.strategyNames
        val saved = SettingsStore.bypassStrategy.value

        // 1) Сохранённая стратегия — быстрый путь при обычном запуске.
        if (saved in 0 until count) {
            _detail.value = "Проверяю обход: ${names[saved]}"
            BypassLog.add("Сохранённая стратегия ${saved + 1}/$count: ${names[saved]}")
            if (attemptChain(saved, save = false, timeoutMs = 5_000)) return
        }

        // 2) Одна авто-цепочка: ciadpi сам переключается на следующую
        //    стратегию, если текущая не работает. Это быстрее, чем гонять
        //    двенадцать отдельных процессов, и так же делает zapret.
        if (saved != BypassStrategies.defaultHead) {
            _detail.value = "Подбираю обход: авто-цепочка"
            BypassLog.add("Запускаю авто-цепочку стратегий")
            if (attemptChain(BypassStrategies.defaultHead, save = true, timeoutMs = 12_000)) return
        }

        // 3) Готовые курированные стратегии с внутренними auto-группами.
        for (curated in BypassStrategies.curated) {
            _detail.value = "Готовая стратегия: ${names[curated]}"
            BypassLog.add("Пробую готовую стратегию: ${names[curated]}")
            if (attemptChain(curated, save = true, timeoutMs = 8_000)) return
        }

        // 3) Маскировка SNI: поддельный домен + разрезанный настоящий ClientHello.
        for (mask in BypassStrategies.masking) {
            _detail.value = "Маскировка: ${names[mask]}"
            BypassLog.add("Пробую маскировку SNI: ${names[mask]}")
            if (attemptChain(mask, save = true, timeoutMs = 8_000)) return
        }

        // 4) Встроенный Kotlin-обход: split первого пакета + DoH.
        _detail.value = "Пробую встроенный обход без ByeDPI"
        BypassLog.add("ByeDPI не помог — пробую встроенный split + DoH")
        if (attemptSplitRelay()) return

        // 4) Возможно, сеть вообще не блокирует: тогда обход не нужен.
        if (probeDirect()) {
            stop()
            lastCheckAt = System.currentTimeMillis()
            directVerifiedAt = lastCheckAt
            _state.value = BypassState.DIRECT
            _detail.value = "YouTube доступен напрямую — обход не требуется"
            _strategy.value = ""
            BypassLog.add("Прямое подключение работает: обход не требуется")
            return
        }

        stop()
        lastCheckAt = System.currentTimeMillis()
        _state.value = BypassState.FAILED
        _detail.value = "Сеть блокирует YouTube: локальный обход не сработал"
        BypassLog.add("Обход не найден: ни одна стратегия и прямое подключение не работают")
        BypassLog.add("Если напрямую тоже нет — оператор блокирует по IP, нужен VPN/прокси")
    }

    /**
     * Пробует авто-цепочку стратегий одним запуском ciadpi.
     * Если первая группа не проходит, ByeDPI сам переключается на следующую.
     */
    private fun attemptChain(head: Int, save: Boolean, timeoutMs: Int): Boolean {
        val standalone = BypassStrategies.isStandalone(head)
        val started = if (standalone) proxy.start(head) else proxy.startAuto(head)
        if (!started) {
            BypassLog.add("  ciadpi не запустился (порт занят или ошибка параметров)")
            return false
        }
        if (probeSocksAny(proxy.port, timeoutMs)) {
            if (standalone) {
                BypassLog.add("Сработала готовая стратегия: ${ByeDpiProxy.strategyNames.getOrElse(head) { "?" }}")
                return readyWith(head, relay = false, save = true)
            }
            val group = proxy.lastGroup()
            val actual = if (group >= 0) {
                BypassStrategies.autoStrategyIndex(head, group) ?: head
            } else {
                head
            }
            if (group >= 0) {
                BypassLog.add(
                    "Сработала группа ${group + 1}: " +
                        ByeDpiProxy.strategyNames.getOrElse(actual) { "?" },
                )
            }
            return readyWith(actual, relay = false, save = save || actual != head)
        }
        BypassLog.add("  авто-цепочка не прошла проверку TLS")
        proxy.stop()
        return false
    }

    private fun readyWith(index: Int, relay: Boolean, save: Boolean): Boolean {
        useRelay = relay
        ready = true
        lastCheckAt = System.currentTimeMillis()
        lastRetuneAt = lastCheckAt
        if (save) SettingsStore.setBypassStrategy(index)
        _strategy.value = "авто: " +
            ByeDpiProxy.strategyNames.getOrElse(index) { "" }
        _state.value = BypassState.READY
        _detail.value = if (relay) "Работает (DoH-ретранслятор)" else "Работает"
        BypassLog.add(
            "Обход работает: ${ByeDpiProxy.strategyNames.getOrElse(index) { "?" }}" +
                " (+ резервные стратегии)" +
                if (relay) " (через DoH-ретранслятор)" else "",
        )
        return true
    }

    private fun attemptSplitRelay(): Boolean {
        val split = LocalHttpProxy(0)
        httpProxy = split
        useRelay = true
        split.start()
        if (probeHttp(split.port, 4_000)) {
            ready = true
            lastCheckAt = System.currentTimeMillis()
            _state.value = BypassState.READY
            _strategy.value = "встроенный split"
            _detail.value = "Работает (встроенный обход)"
            BypassLog.add("Работает встроенный Kotlin-обход (split + DoH)")
            return true
        }
        split.stop()
        httpProxy = null
        useRelay = false
        return false
    }

    /**
     * Диагностика: проверяет стратегии по очереди и отдаёт результат сразу,
     * не дожидаясь конца списка. Параллельно запускать нельзя: ByeDPI хранит
     * параметры в глобальных переменных одного процесса.
     */
    suspend fun testProtocols(
        context: Context,
        indices: List<Int>? = null,
    ): List<ProtocolTest> {
        if (!mutex.tryLock()) {
            _detail.value = "Идёт проверка обхода — подождите пару секунд"
            return _tests.value
        }
        try {
            return withContext(Dispatchers.IO) {
                val app = context.applicationContext
                appContext = app
                stop()
                ready = false
                _tests.value = emptyList()
                val names = ByeDpiProxy.strategyNames
                val targets = indices ?: (0 until names.size).toList()
                for ((position, i) in targets.withIndex()) {
                    if (i !in names.indices) continue
                    _detail.value = "Проверка ${position + 1}/${targets.size}: ${names[i]}"
                    val started = System.currentTimeMillis()
                    val running = proxy.start(i)
                    val ok = running && probeSocksAny(proxy.port, 1_500)
                    proxy.stop()
                    val result = ProtocolTest(
                        names[i],
                        ok,
                        System.currentTimeMillis() - started,
                    )
                    _tests.value = _tests.value + result
                    BypassLog.add(
                        "Тест ${names[i]}: " +
                            if (ok) "работает (${result.elapsedMs} мс)" else "нет ответа",
                    )
                }
                lastCheckAt = System.currentTimeMillis()
                // После теста возвращаем рабочий обход, а не оставляем «не удалось».
                refreshLocked(app, force = true, networkChanged = true)
                _tests.value
            }
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Одна кнопка: перебрать стратегии, проверить реальный YouTube
     * (HTTP 204, а не только TLS) и применить лучшую по успехам и отклику.
     */
    suspend fun optimize(context: Context): StrategyCheck? {
        if (!mutex.tryLock()) {
            _detail.value = "Уже проверяю…"
            return _best.value
        }
        try {
            return withContext(Dispatchers.IO) {
                val app = context.applicationContext
                appContext = app
                SettingsStore.setBypass(true)
                stop()
                ready = false
                _state.value = BypassState.STARTING
                _best.value = null
                _strategy.value = ""
                var best: StrategyCheck? = null
                val list = BypassStrategies.checkList
                for ((number, index) in list.withIndex()) {
                    val name = ByeDpiProxy.strategyNames.getOrElse(index) { "?" }
                    _detail.value = "Проверяю ${number + 1}/${list.size}: $name"
                    if (!proxy.start(index)) {
                        proxy.stop()
                        continue
                    }
                    val port = proxy.port
                    val checks = coroutineScope {
                        checkHosts.map { host ->
                            async(Dispatchers.IO) { probeHttpTtfb(port, host, 2_500) }
                        }.awaitAll()
                    }
                    proxy.stop()
                    val successes = checks.count { it.first }
                    if (successes == 0) continue
                    val latency = checks.filter { it.first }
                        .map { it.second }
                        .average()
                        .toLong()
                    val candidate = StrategyCheck(
                        index = index,
                        name = name,
                        successes = successes,
                        total = checkHosts.size,
                        ttfbMs = latency,
                    )
                    if (best == null ||
                        candidate.successes > best.successes ||
                        (candidate.successes == best.successes &&
                            candidate.ttfbMs < best.ttfbMs)
                    ) {
                        best = candidate
                    }
                }
                val winner = best
                if (winner != null && proxy.start(winner.index) &&
                    probeHttpTtfb(proxy.port, "www.youtube.com", 4_000).first
                ) {
                    SettingsStore.setBypassStrategy(winner.index)
                    ready = true
                    _state.value = BypassState.READY
                    _strategy.value = winner.name
                    _detail.value = "Лучшая: ${winner.name} · ${winner.ttfbMs} мс"
                    _best.value = winner
                    BypassLog.add(
                        "Лучшая стратегия: ${winner.name}, " +
                            "${winner.successes}/${winner.total}, ${winner.ttfbMs} мс",
                    )
                    return@withContext winner
                }
                proxy.stop()
                ready = false
                _state.value = BypassState.FAILED
                _detail.value = "Рабочая стратегия не найдена"
                _best.value = null
                null
            }
        } finally {
            mutex.unlock()
        }
    }

    private fun probeHttpTtfb(port: Int, host: String, timeoutMs: Int): Pair<Boolean, Long> {
        val started = System.nanoTime()
        var raw: Socket? = null
        var ssl: SSLSocket? = null
        return try {
            val socket = Socket(
                Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port)),
            )
            raw = socket
            socket.connect(probeTarget(host), timeoutMs)
            socket.soTimeout = timeoutMs
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val tls = factory.createSocket(socket, host, 443, true) as SSLSocket
            ssl = tls
            val params = tls.sslParameters
            params.endpointIdentificationAlgorithm = "HTTPS"
            tls.sslParameters = params
            tls.startHandshake()
            val request = ("GET /generate_204 HTTP/1.1\r\n" +
                "Host: $host\r\n" +
                "User-Agent: Mozilla/5.0 (Linux; Android 13) VolnaPlayer\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
            tls.outputStream.apply {
                write(request)
                flush()
            }
            val status = tls.inputStream.bufferedReader().readLine().orEmpty()
            val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
            val elapsed = (System.nanoTime() - started) / 1_000_000L
            (code == 204) to elapsed
        } catch (_: Exception) {
            false to ((System.nanoTime() - started) / 1_000_000L)
        } finally {
            runCatching { ssl?.close() }
            runCatching { raw?.close() }
        }
    }

    /** Ручной перебор: включает следующую стратегию и сразу проверяет её. */
    suspend fun tryNextStrategy(context: Context): ProtocolTest = mutex.withLock {
        withContext(Dispatchers.IO) {
            appContext = context.applicationContext
            val count = ByeDpiProxy.strategyCount
            val names = ByeDpiProxy.strategyNames
            manualCursor = if (manualCursor + 1 in 0 until count) manualCursor + 1 else 0
            val index = manualCursor
            stop()
            ready = false
            _state.value = BypassState.STARTING
            _detail.value = "Стратегия ${index + 1}/$count: ${names[index]}"
            val startedAt = System.currentTimeMillis()
            val started = proxy.start(index)
            val ok = started && probeSocksAny(proxy.port, 3_000)
            if (ok) {
                readyWith(index, relay = false, save = true)
            } else {
                proxy.stop()
                _state.value = BypassState.FAILED
                _detail.value = "Стратегия не подошла"
                _strategy.value = ""
            }
            val result = ProtocolTest(names[index], ok, System.currentTimeMillis() - startedAt)
            BypassLog.add(
                "Вручную: ${names[index]} — " + if (ok) "работает" else "нет ответа",
            )
            result
        }
    }

    /**
     * Проверяет весь путь музыки: поиск → ссылка на поток → первые 64 КБ аудио.
     * Именно здесь видно, работает ли обход для реального трафика, а не только
     * для TLS-рукопожатия.
     */
    suspend fun testMedia(): MediaTestResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        fun fail(stage: String, message: String) = MediaTestResult(
            ok = false,
            bytes = 0,
            elapsedMs = System.currentTimeMillis() - started,
            detail = "$stage: $message",
        )
        var stage = "поиск"
        try {
            val track = OnlineRepository.search(
                ServiceList.YouTube,
                "The Weeknd Blinding Lights",
                5,
            ).firstOrNull() ?: return@withContext fail("поиск", "ничего не найдено")
            stage = "получение потока"
            val page = track.pageUrl ?: return@withContext fail(stage, "нет ссылки")
            val resolved = OnlineRepository.resolve(page)
            val url = resolved.url.takeIf { it.isNotBlank() }
                ?: return@withContext fail(stage, "пустая ссылка на аудио")
            stage = "загрузка аудио"
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .dns(DoH.dns)
                .proxySelector(mediaProxySelector)
                .build()
            client.newCall(
                Request.Builder()
                    .url(url)
                    .header("Range", "bytes=0-65535")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) VolnaPlayer")
                    .build(),
            ).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext fail(stage, "HTTP ${response.code}")
                }
                val input = response.body?.byteStream()
                    ?: return@withContext fail(stage, "пустой ответ")
                val buffer = ByteArray(16 * 1024)
                var read = 0
                while (read < 64 * 1024) {
                    val n = input.read(buffer, 0, minOf(buffer.size, 64 * 1024 - read))
                    if (n < 0) break
                    read += n
                }
                if (read <= 0) return@withContext fail(stage, "0 байт")
                MediaTestResult(true, read, System.currentTimeMillis() - started, "OK")
            }
        } catch (e: Exception) {
            fail(stage, e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Ждёт завершения подбора обхода (не дольше [timeoutMs]).
     * Нужно синхронным клиентам NewPipe, чтобы не начинать поиск в момент,
     * когда обход ещё не поднят, и не получить пустой ответ.
     */
    fun awaitReadyBlocking(timeoutMs: Long = 6_000L): Boolean {
        if (!SettingsStore.bypass.value) return false
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            when (_state.value) {
                BypassState.READY -> return true
                BypassState.DIRECT, BypassState.FAILED,
                BypassState.DISABLED, BypassState.VPN_ACTIVE -> return false
                BypassState.STARTING -> Thread.sleep(100)
            }
        }
        return ready
    }

    /** Проверка прямого подключения без обхода (для экрана диагностики). */
    suspend fun checkDirect(): Boolean = withContext(Dispatchers.IO) {
        val ok = probeDirect()
        BypassLog.add("Прямое подключение: ${if (ok) "работает" else "не работает"}")
        ok
    }

    private fun stop() {
        ready = false
        useRelay = false
        httpProxy?.stop()
        httpProxy = null
        proxy.stop()
    }

    fun isVpnActive(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(false)
    }

    /**
     * Проверяет страницу, API и медиа-CDN параллельно: достаточно, чтобы
     * прошёл хотя бы один — значит обход уже полезен приложению.
     */
    private fun probeSocksAny(port: Int, timeoutMs: Int): Boolean {
        if (port <= 0) return false
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        val queue = LinkedBlockingQueue<Boolean>(probeHosts.size)
        for (host in probeHosts) {
            thread(isDaemon = true, name = "volna-probe") {
                queue.offer(probeTls(proxy, probeTarget(host), host, timeoutMs))
            }
        }
        val deadline = System.currentTimeMillis() + timeoutMs + 500L
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0L) return false
            val ok = queue.poll(left, TimeUnit.MILLISECONDS) ?: return false
            if (ok) return true
        }
    }

    /** Прокси 127.0.0.1:2080 от выключенного/упавшего Xray не должен мешать ByeDPI. */
    private fun isStaleXrayProxy(proxy: Proxy): Boolean {
        val address = proxy.address() as? InetSocketAddress ?: return false
        if (address.port != XrayConfig.SOCKS_PORT) return false
        if (address.hostString != "127.0.0.1" && address.hostString != "localhost") return false
        return XrayCore.state.value == XrayCore.State.IDLE ||
            XrayCore.state.value == XrayCore.State.FAILED
    }

    private fun portOpen(port: Int): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 300) }
        true
    }.getOrDefault(false)

    /** Разбирает строку вида host:port, socks5://host:port, http://host:port. */
    private fun externalProxy(): Proxy? {
        val raw = SettingsStore.proxy.value.trim()
        if (raw.isBlank()) return null
        val http = raw.startsWith("http://") || raw.startsWith("http:")
        val clean = raw
            .removePrefix("socks5://")
            .removePrefix("socks://")
            .removePrefix("http://")
            .removePrefix("http:")
        val host = clean.substringBeforeLast(':', "").trim()
        val port = clean.substringAfterLast(':', "").toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        return runCatching {
            Proxy(
                if (http) Proxy.Type.HTTP else Proxy.Type.SOCKS,
                InetSocketAddress(host, port),
            )
        }.getOrNull()
    }

    private fun probeSocks(port: Int, timeoutMs: Int): Boolean {
        if (port <= 0) return false
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        return probeTls(proxy, probeTarget(PROBE_HOST), PROBE_HOST, timeoutMs)
    }

    private fun probeHttp(port: Int, timeoutMs: Int): Boolean {
        if (port <= 0) return false
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port))
        return probeTls(proxy, probeTarget(PROBE_HOST), PROBE_HOST, timeoutMs)
    }

    private fun probeDirect(): Boolean =
        probeTls(null, InetSocketAddress(PROBE_HOST, 443), PROBE_HOST, 3_500)

    /**
     * Адрес для проверки: сначала IP из DoH — ровно так же его видит плеер.
     * Если DoH недоступен, оставляем домен, и его разрешит сам ByeDPI.
     */
    private fun probeTarget(host: String): InetSocketAddress {
        val ips = runCatching { DoH.dns.lookup(host) }.getOrDefault(emptyList())
        val ip = ips.firstOrNull { it.address.size == 4 } ?: ips.firstOrNull()
        return if (ip != null) {
            InetSocketAddress(ip, 443)
        } else {
            InetSocketAddress.createUnresolved(host, 443)
        }
    }

    /**
     * Проверяет именно то, что ломает DPI: TLS-рукопожатие с YouTube.
     *
     * В отличие от старой проверки здесь нет OkHttp: короткий таймаут и
     * никакой зависимости от доступности DoH-сервера.
     */
    private fun probeTls(
        proxy: Proxy?,
        target: InetSocketAddress,
        host: String,
        timeoutMs: Int,
    ): Boolean {
        var raw: Socket? = null
        var ssl: SSLSocket? = null
        return try {
            val socket = if (proxy == null) Socket() else Socket(proxy)
            raw = socket
            socket.connect(target, timeoutMs)
            socket.soTimeout = timeoutMs
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val tls = factory.createSocket(socket, host, 443, true) as SSLSocket
            ssl = tls
            val params = tls.sslParameters
            params.endpointIdentificationAlgorithm = "HTTPS"
            tls.sslParameters = params
            tls.startHandshake()

            // Рукопожатия мало: проверяем, что через обход реально идут данные.
            // Любой HTTP-ответ годится (у CDN generate_204 может быть 404).
            val request = ("GET /generate_204 HTTP/1.1\r\n" +
                "Host: $host\r\n" +
                "User-Agent: Mozilla/5.0 (Linux; Android 13) VolnaPlayer\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
            tls.outputStream.apply {
                write(request)
                flush()
            }
            val status = tls.inputStream.bufferedReader().readLine().orEmpty()
            status.startsWith("HTTP/")
        } catch (e: Exception) {
            false
        } finally {
            runCatching { ssl?.close() }
            runCatching { raw?.close() }
        }
    }

    /** Прокси для скачивания: работает и тогда, когда проверка ещё не выставила READY. */
    fun downloadProxy(): Proxy? {
        if (!SettingsStore.bypass.value) return null
        val external = externalProxy()?.takeUnless { isStaleXrayProxy(it) }
        if (external != null) return external
        val relay = useRelay
        val port = (if (relay) httpProxy?.port else proxy.port) ?: 0
        if (port <= 0 || !portOpen(port)) return null
        return Proxy(
            if (relay) Proxy.Type.HTTP else Proxy.Type.SOCKS,
            InetSocketAddress("127.0.0.1", port),
        )
    }

    /** Текущий прокси для произвольных запросов (например, подписки https://). */
    fun currentProxy(): Proxy? {
        if (!SettingsStore.bypass.value) return null
        val external = externalProxy()
        if (external != null && !isStaleXrayProxy(external)) return external
        if (!ready) return null
        return if (useRelay) {
            val relay = httpProxy?.port ?: 0
            if (relay > 0) Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", relay)) else null
        } else {
            val socks = proxy.port
            if (socks > 0) Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socks)) else null
        }
    }

    fun statusText(): String = when (_state.value) {
        BypassState.DISABLED -> "Выключен"
        BypassState.STARTING -> "Запуск…"
        BypassState.READY -> "Работает"
        BypassState.DIRECT -> "Не требуется"
        BypassState.VPN_ACTIVE -> "Не работает"
        BypassState.FAILED -> "Не удалось запустить"
    }
}
