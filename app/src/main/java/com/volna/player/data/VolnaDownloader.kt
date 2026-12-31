package com.volna.player.data

import android.content.Context
import com.volna.player.net.BypassState
import com.volna.player.net.ProxyRuntime
import com.volna.player.util.DoH
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Request as OkRequest

/** Downloader для NewPipe: сначала локальный обход DPI, затем прямое подключение. */
class VolnaDownloader(context: Context) : Downloader() {

    private val httpCache = Cache(
        File(context.applicationContext.cacheDir, "http_cache"),
        24L * 1024L * 1024L,
    )

    init {
        instance = this
    }

    private val directClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .cache(httpCache)
        .dns(DoH.dns)
        .build()

    private val proxyClient: OkHttpClient = directClient.newBuilder()
        .proxySelector(ProxyRuntime.apiProxySelector)
        // Через обход первый TLS-запрос иногда дольше обычного: короткий
        // таймаут обрывал поиск до того, как стратегия успевала сработать.
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun execute(request: Request): Response {
        // Если обход ещё подбирается, подождём несколько секунд: иначе первый
        // же запрос уйдёт напрямую, оборвётся, и поиск останется пустым.
        if (ProxyRuntime.state.value == BypassState.STARTING) {
            ProxyRuntime.awaitReadyBlocking(4_000L)
        }
        val initiallyReady = ProxyRuntime.isReady
        val clients = if (initiallyReady) {
            listOf(proxyClient, directClient)
        } else {
            listOf(directClient)
        }

        var lastResponse: Response? = null
        var lastError: Exception? = null
        for (client in clients) {
            val result = runCatching { executeWith(request, client) }
            val response = result.getOrNull()
            if (response != null) {
                lastResponse = response
                if (response.responseCode() !in RETRYABLE) {
                    return response
                }
            } else {
                lastError = result.exceptionOrNull() as? Exception
            }
        }

        // Пока шли прямые запросы, обход мог успеть подняться.
        if (!initiallyReady && ProxyRuntime.isReady) {
            val proxied = runCatching { executeWith(request, proxyClient) }.getOrNull()
            if (proxied != null) {
                lastResponse = proxied
                if (proxied.responseCode() !in RETRYABLE) return proxied
            }
        }

        lastResponse?.let { response ->
            if (response.responseCode() == 429) {
                throw ReCaptchaException("reCaptcha", request.url())
            }
            return response
        }
        // Ни обход, ни прямое подключение не сработали: возможно, стратегия
        // устарела. Просим ProxyRuntime подобрать другую в фоне.
        ProxyRuntime.requestRetune()
        lastError?.let { throw it }
        throw IOException("Пустой ответ")
    }

    private fun executeWith(request: Request, client: OkHttpClient): Response {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = when {
            method == "GET" || method == "HEAD" -> null
            data != null -> data.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            else -> ByteArray(0).toRequestBody(null)
        }

        val builder = OkRequest.Builder()
            .url(request.url())
            .method(method, body)
        for ((name, values) in request.headers()) {
            for (value in values) builder.addHeader(name, value)
        }

        client.newCall(builder.build()).execute().use { response ->
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string().orEmpty(),
                response.request.url.toString(),
            )
        }
    }

    companion object {
        private val RETRYABLE = setOf(403, 429, 500, 502, 503, 504)

        @Volatile
        private var instance: VolnaDownloader? = null
        fun clearHttpCache(): Boolean = runCatching {
            val current = instance ?: return false
            current.httpCache.evictAll()
            true
        }.getOrDefault(false)
    }
}
