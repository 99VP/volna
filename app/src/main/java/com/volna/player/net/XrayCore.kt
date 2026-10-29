package com.volna.player.net

import android.content.Context
import android.os.Build
import android.util.Log
import com.volna.player.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/** Встроенный Xray: отдельный процесс, SOCKS на 127.0.0.1:2080. */
object XrayCore {

    enum class State { IDLE, STARTING, RUNNING, FAILED }

    private const val TAG = "VolnaXray"
    private const val CONFIG_DIR = "xray"
    private const val CONFIG_NAME = "config.json"
    private const val BINARY = "libxray.so"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _detail = MutableStateFlow("")
    val detail: StateFlow<String> = _detail.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    @Volatile
    private var process: Process? = null

    private var job: Job? = null

    val isSupported: Boolean
        get() = Build.SUPPORTED_ABIS.any { it == "arm64-v8a" }

    val isRunning: Boolean
        get() = process?.isAlive == true && _state.value == State.RUNNING

    fun start(context: Context, link: String) {
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch { startNow(app, link) }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        job?.cancel()
        job = null
        stopNow()
        SettingsStore.setXray(SettingsStore.xrayLink.value, false)
        clearProxyIfOurs()
        _state.value = State.IDLE
        _detail.value = ""
        _log.value = emptyList()
        ProxyRuntime.retry(app)
    }

    fun clearLog() {
        _log.value = emptyList()
    }

    private suspend fun startNow(app: Context, link: String) {
        stopNow()
        _log.value = emptyList()
        clearProxyIfOurs()
        if (!isSupported) {
            fail("VLESS (Xray) работает только на 64-битных ARM-устройствах")
            return
        }
        val profile = if (link.trim().startsWith("http://", true) ||
            link.trim().startsWith("https://", true)
        ) {
            SubscriptionLoader.resolve(app, link.trim()).getOrElse {
                fail("Подписка: ${it.message}")
                return
            }
        } else {
            XrayConfig.resolve(link).getOrElse {
                fail("Ссылка: ${it.message}")
                return
            }
        }
        val dir = File(app.filesDir, CONFIG_DIR).apply { mkdirs() }
        val config = File(dir, CONFIG_NAME)
        runCatching { config.writeText(XrayConfig.build(profile)) }.onFailure {
            fail("Не удалось записать конфиг: ${it.message}")
            return
        }
        val binary = File(app.applicationInfo.nativeLibraryDir, BINARY)
        if (!binary.exists()) {
            fail("В этой сборке нет ядра Xray")
            return
        }
        if (!binary.canExecute()) {
            runCatching { binary.setExecutable(true) }
        }
        _state.value = State.STARTING
        _detail.value = "Запуск Xray…"
        appendLog("Старт: ${profile.host}:${profile.port}, ${profile.security}/${profile.network}")

        val started = runCatching {
            ProcessBuilder(binary.absolutePath, "run", "-c", config.absolutePath)
                .directory(dir)
                .redirectErrorStream(true)
                .start()
        }.getOrElse {
            fail("Не удалось запустить Xray: ${it.message}")
            return
        }
        process = started

        scope.launch {
            runCatching {
                started.inputStream.bufferedReader().forEachLine { line ->
                    appendLog(line)
                }
            }
        }

        var ready = false
        withTimeoutOrNull(12_000L) {
            while (isActive) {
                if (!started.isAlive) return@withTimeoutOrNull
                if (portOpen(XrayConfig.SOCKS_PORT)) {
                    ready = true
                    return@withTimeoutOrNull
                }
                delay(200)
            }
        }
        if (ready && started.isAlive) {
            SettingsStore.setProxy("${XrayConfig.SOCKS_HOST}:${XrayConfig.SOCKS_PORT}")
            _state.value = State.RUNNING
            _detail.value = "VLESS подключён: ${profile.host}"
            appendLog("SOCKS готов: ${XrayConfig.SOCKS_HOST}:${XrayConfig.SOCKS_PORT}")
            ProxyRuntime.retry(app)
        } else {
            stopNow()
            fail("Xray не поднял SOCKS. Проверь ссылку и лог ниже.")
        }
    }

    private fun fail(message: String) {
        _state.value = State.FAILED
        _detail.value = message
        appendLog("Ошибка: $message")
    }

    private fun clearProxyIfOurs() {
        val ours = "${XrayConfig.SOCKS_HOST}:${XrayConfig.SOCKS_PORT}"
        if (SettingsStore.proxy.value == ours) SettingsStore.setProxy("")
    }

    private fun stopNow() {
        val current = process
        process = null
        if (current != null) {
            runCatching { current.destroy() }
            runCatching {
                if (!current.waitFor(1, TimeUnit.SECONDS)) current.destroyForcibly()
            }
        }
    }

    private fun portOpen(port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 300)
        }
        true
    }.getOrDefault(false)

    private fun appendLog(line: String) {
        Log.d(TAG, line)
        _log.value = (_log.value + line).takeLast(200)
    }
}
