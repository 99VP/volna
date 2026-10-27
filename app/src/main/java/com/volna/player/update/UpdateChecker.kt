package com.volna.player.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.volna.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class UpdateCheckResult(
    val info: UpdateInfo?,
    val success: Boolean,
)

data class UpdateInfo(
    val version: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val notes: String = "",
    val buildId: String = "",
    val apkSha256: String = "",
)

/**
 * Проверка обновлений через публичный GitHub Releases.
 * Токен в приложение не встраивается: репозиторий 99VP/volna публичный.
 */
object UpdateChecker {

    private const val REPO = "99VP/volna"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val CHECK_INTERVAL_MS = 10 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    suspend fun check(context: Context, force: Boolean = false): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("volna_update", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (!force && now - prefs.getLong("checkedAt", 0L) < CHECK_INTERVAL_MS) {
                return@withContext UpdateCheckResult(
                    cached(prefs),
                    prefs.getBoolean("lastSuccess", false),
                )
            }
            val result = runCatching { fetch() }
            if (result.isFailure) {
                prefs.edit().putLong("checkedAt", now).putBoolean("lastSuccess", false).apply()
                return@withContext UpdateCheckResult(cached(prefs), false)
            }
            val info = result.getOrNull()
            prefs.edit()
                .putLong("checkedAt", now)
                .putBoolean("lastSuccess", true)
                .putString("version", info?.version.orEmpty())
                .putString("releaseUrl", info?.releaseUrl.orEmpty())
                .putString("apkUrl", info?.apkUrl.orEmpty())
                .putString("notes", info?.notes.orEmpty())
                .putString("buildId", info?.buildId.orEmpty())
                .putString("apkSha256", info?.apkSha256.orEmpty())
                .apply()
            UpdateCheckResult(info, true)
        }

    private fun cached(prefs: android.content.SharedPreferences): UpdateInfo? {
        val version = prefs.getString("version", null) ?: return null
        val releaseUrl = prefs.getString("releaseUrl", null) ?: return null
        val apk = prefs.getString("apkUrl", null).orEmpty().ifBlank { null }
        val notes = prefs.getString("notes", "").orEmpty()
        val buildId = prefs.getString("buildId", "").orEmpty()
        val sha = prefs.getString("apkSha256", "").orEmpty()
        val info = UpdateInfo(version, releaseUrl, apk, notes, buildId, sha)
        return if (needsUpdate(info)) info else null
    }

    private fun fetch(): UpdateInfo? {
        val request = Request.Builder()
            .url(API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Volna-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) throw java.io.IOException("Пустой ответ GitHub")
            val json = JSONObject(body)
            val tag = json.optString("tag_name").removePrefix("v").removePrefix("V")
            if (tag.isBlank()) return null
            val html = json.optString("html_url")
            val fullNotes = json.optString("body")
            val notes = fullNotes.take(1600)
            val remoteBuild = Regex("(?m)^Build:\\s*(\\S+)")
                .find(fullNotes)?.groupValues?.get(1).orEmpty()
            val apkSha = Regex("(?i)SHA-256 APK:\\s*`?([a-f0-9]{64})`?")
                .find(fullNotes)?.groupValues?.get(1).orEmpty()
            val assets = json.optJSONArray("assets")
            var apk: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apk = a.optString("browser_download_url").ifBlank { null }
                        if (apk != null) break
                    }
                }
            }
            val info = UpdateInfo(
                version = tag,
                releaseUrl = html,
                apkUrl = apk,
                notes = notes,
                buildId = remoteBuild,
                apkSha256 = apkSha,
            )
            return if (needsUpdate(info)) info else null
        }
    }

    /** Нужно ли предлагать обновление: новая версия или другая сборка 1.1. */
    private fun needsUpdate(info: UpdateInfo): Boolean {
        val cmp = compare(info.version, BuildConfig.VERSION_NAME)
        if (cmp < 0) return false
        if (cmp > 0) return true
        val remoteN = buildNumber(info.buildId)
        val localN = buildNumber(BuildConfig.BUILD_ID)
        if (remoteN != null && localN != null) return remoteN > localN
        val remote = info.buildId.ifBlank { info.version }
        return remote != BuildConfig.BUILD_ID
    }

    private fun buildNumber(id: String): Int? =
        Regex("^\\d+\\.\\d+\\.(\\d+)$").find(id)?.groupValues?.get(1)?.toIntOrNull()

    /** Простое сравнение версий вида 1.1 / 1.2.3. */
    fun isNewer(candidate: String): Boolean = compare(candidate, BuildConfig.VERSION_NAME) > 0

    private fun compare(a: String, b: String): Int {
        val x = numbers(a)
        val y = numbers(b)
        val n = maxOf(x.size, y.size)
        for (i in 0 until n) {
            val av = x.getOrElse(i) { 0 }
            val bv = y.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    private fun numbers(v: String): List<Int> =
        v.split(Regex("[^0-9]+")).filter { it.isNotBlank() }.mapNotNull { it.toIntOrNull() }

    suspend fun downloadApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val url = info.apkUrl ?: throw IllegalStateException("В релизе нет APK")
        val dir = File(context.cacheDir, "volna-update").apply { mkdirs() }
        val target = File(dir, "volna-${info.version}-${info.buildId.ifBlank { "latest" }}.apk")
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Volna-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body ?: throw IllegalStateException("Пустой ответ")
            val total = body.contentLength()
            var read = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        read += n
                        if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            onProgress(1f)
        }
        target
    }

    fun install(context: Context, file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openRelease(context: Context, info: UpdateInfo) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
