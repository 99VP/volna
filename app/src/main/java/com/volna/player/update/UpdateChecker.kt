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

    /** Прямой клиент для проверки обновлений: без обхода DPI, системный DNS,
     *  чтобы api.github.com резолвился в любой сети. */
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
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
            val notes = sanitizeNotes(fullNotes)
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

    /** Убирает служебные строки (Build, SHA-256, HTML-комментарии) из описания. */
    private fun sanitizeNotes(raw: String): String {
        val noComments = raw.replace(Regex("(?s)<!--.*?-->"), " ")
        val lines = noComments.lines().filterNot { line ->
            val t = line.trim()
            t.startsWith("Build:") || t.startsWith("SHA-256 APK:") ||
                t.startsWith("SHA256") || t.equals("Release Notes:", ignoreCase = true)
        }
        return lines.joinToString("\n").trim().take(1200)
    }

    /**
     * Обновление определяется внутренним номером сборки из строки `Build: N`
     * в описании релиза. Версия и тег нужны только для людей.
     */
    private fun needsUpdate(info: UpdateInfo): Boolean {
        val remoteN = buildNumber(info.buildId)
        val localN = buildNumber(BuildConfig.BUILD_ID)
        if (remoteN != null && localN != null) return remoteN > localN
        return compare(info.version, BuildConfig.VERSION_NAME) > 0
    }

    private fun buildNumber(id: String): Int? =
        Regex("\\d+").find(id)?.value?.toIntOrNull()

    /** Простое сравнение версий вида 1.1 / 1.2.3. */
    fun isNewer(candidate: String): Boolean = compare(candidate, BuildConfig.VERSION_NAME) > 0

    fun isNewerThan(candidate: String, base: String): Boolean = compare(candidate, base) > 0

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

    fun openRelease(context: Context, info: UpdateInfo) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
