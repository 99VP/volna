package com.volna.player.net

/**
 * Локальный SOCKS5-обход DPI (ByeDPI, https://github.com/hufrea/byedpi).
 *
 * Это не VPN и не удалённый прокси: процесс слушает 127.0.0.1 и меняет
 * способ отправки первых пакетов TLS-соединения, как zapret на компьютере.
 * Трафик приложения при этом не покидает устройство.
 *
 * Нативная часть собрана из исходников ByeDPI (MIT) и обёртки ByeDPIAndroid
 * (GPL-3.0); проект «Волна» распространяется под GPL-3.0.
 */
class ByeDpiProxy {

    companion object {
        /** Библиотека может отсутствовать на экзотической ABI — тогда просто
         *  работаем напрямую, без обхода. */
        private val nativeAvailable: Boolean by lazy {
            runCatching { System.loadLibrary("volna_byedpi") }.isSuccess
        }

        fun isNativeAvailable(): Boolean = nativeAvailable

        private fun candidatePorts(): IntArray {
            val random = java.util.Random()
            val ports = LinkedHashSet<Int>()
            while (ports.size < 12) ports += 20000 + random.nextInt(40000)
            return ports.toIntArray()
        }

        private val STRATEGIES = BypassStrategies.all

        val strategyNames: List<String> get() = STRATEGIES.map { it.name }
        val strategyCount: Int get() = STRATEGIES.size
    }

    private var fd = -1
    private var worker: Thread? = null

    @Volatile
    var port: Int = 0
        private set

    @Volatile
    var strategyIndex: Int = -1
        private set

    val isRunning: Boolean get() = fd >= 0

    /** Индекс группы внутри запущенной цепочки, которая реально применилась. */
    fun lastGroup(): Int = if (fd >= 0) runCatching { jniLastGroup() }.getOrDefault(-1) else -1

    /**
     * Запускает локальный SOCKS5 с одной стратегией (для диагностики).
     * Возвращает true, если сокет открылся.
     */
    @Synchronized
    fun start(strategy: Int = 0): Boolean {
        val args = STRATEGIES.getOrNull(strategy)?.args ?: STRATEGIES[0].args
        return startWithArgs(args, strategy)
    }

    /**
     * Запускает цепочку стратегий: ByeDPI сам переключится на следующую,
     * если соединение оборвалось или DPI сломал TLS.
     */
    @Synchronized
    fun startAuto(head: Int = 0): Boolean {
        if (BypassStrategies.isStandalone(head)) return start(head)
        return startWithArgs(BypassStrategies.autoArgs(head), head)
    }

    private fun startWithArgs(args: List<String>, index: Int): Boolean {
        if (!nativeAvailable) return false
        if (fd >= 0) return true
        for (p in candidatePorts()) {
            val argv = ArrayList<String>(args.size + 6)
            argv += "ciadpi"
            argv += "-i"
            argv += "127.0.0.1"
            argv += "-p"
            argv += p.toString()
            argv += args
            val socket = runCatching {
                jniCreateSocketWithCommandLine(argv.toTypedArray())
            }.getOrDefault(-1)
            if (socket >= 0) {
                fd = socket
                port = p
                strategyIndex = index
                // jniStartProxy блокируется до shutdown; поэтому отдельный поток.
                val t = Thread {
                    runCatching { jniStartProxy(socket) }
                    if (fd == socket) fd = -1
                }
                t.name = "volna-byedpi"
                t.isDaemon = true
                worker = t
                t.start()
                return true
            }
        }
        return false
    }

    @Synchronized
    fun stop() {
        val socket = fd
        fd = -1
        if (socket >= 0) {
            runCatching { jniStopProxy(socket) }
        }
        worker?.let { runCatching { it.join(1200) } }
        worker = null
        port = 0
        strategyIndex = -1
    }

    // JNI-функции из native-lib.c.
    private external fun jniCreateSocketWithCommandLine(args: Array<String>): Int
    private external fun jniLastGroup(): Int
    private external fun jniStartProxy(fd: Int): Int
    private external fun jniStopProxy(fd: Int): Int
}
