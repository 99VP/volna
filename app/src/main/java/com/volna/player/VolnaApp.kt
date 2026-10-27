package com.volna.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.volna.player.data.GameSave
import com.volna.player.data.GameStore
import com.volna.player.data.SettingsStore
import com.volna.player.data.VolnaDownloader
import com.volna.player.net.ProxyRuntime
import com.volna.player.net.XrayConfig
import com.volna.player.update.UpdateDownloadManager
import com.volna.player.net.XrayCore
import com.volna.player.util.DoH
import okhttp3.Cache
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.TimeUnit

class VolnaApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()

        // Ловим падения (в т.ч. сервиса плеера) и сохраняем текст, чтобы показать его в приложении.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                getSharedPreferences("volna_crash", MODE_PRIVATE)
                    .edit().putString("last", sw.toString()).commit()
            }
            previous?.uncaughtException(thread, error)
        }

        SettingsStore.init(this)
        GameStore.init(this)
        GameSave.init(this)
        // Если Xray выключен, не оставляем его SOCKS-порт в настройках:
        // иначе обход DPI будет ждать несуществующий прокси.
        val xrayProxy = "127.0.0.1:${XrayConfig.SOCKS_PORT}"
        if (!SettingsStore.xrayEnabled.value && SettingsStore.proxy.value == xrayProxy) {
            SettingsStore.setProxy("")
        }
        // Старые APK обновлений больше не занимают место.
        runCatching { UpdateDownloadManager.cleanupOld(this) }
        // Встроенный VLESS/Xray, если пользователь его включил.
        if (SettingsStore.xrayEnabled.value && SettingsStore.xrayLink.value.isNotBlank()) {
            XrayCore.start(this, SettingsStore.xrayLink.value)
        }
        // Локальный обход DPI для YouTube/SoundCloud (по умолчанию включён).
        ProxyRuntime.init(this)
        // Пока пользователь открывает приложение, прогреваем DNS для первых запросов.
        DoH.prewarm()
        // Инициализация движка извлечения аудио до первого использования.
        runCatching { NewPipe.init(VolnaDownloader(this), Localization("ru", "RU")) }
    }

    /** Кэш обложек: 20% RAM и 128 МБ на диске. */
    override fun newImageLoader(): ImageLoader {
        val http = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .dns(DoH.dns)
            .proxySelector(ProxyRuntime.mediaProxySelector)
            .cache(Cache(File(cacheDir, "image_http"), 16L * 1024L * 1024L))
            .build()
        return ImageLoader.Builder(this)
            .callFactory(http)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
