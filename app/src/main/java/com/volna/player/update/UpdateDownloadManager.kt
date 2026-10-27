package com.volna.player.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import com.volna.player.BuildConfig
import com.volna.player.net.BypassLog
import com.volna.player.net.BypassState
import com.volna.player.net.ProxyRuntime
import com.volna.player.util.DoH
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Системный DownloadManager: скачивание продолжается, даже если приложение
 * свернули или закрыли, а прогресс виден в уведомлении.
 */
object UpdateDownloadManager {

    enum class State { NONE, RUNNING, DONE, FAILED }

    enum class InstallResult { OK, NEED_PERMISSION, STALE, FAILED }

    private fun prefs(context: Context) =
        context.getSharedPreferences("volna_update", Context.MODE_PRIVATE)

    private fun expectedName(info: UpdateInfo): String =
        "Volna-${info.version}-${info.buildId.ifBlank { "new" }}.apk"

    private fun expectedFile(context: Context, info: UpdateInfo): File {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            "volna-update",
        )
        return File(dir, expectedName(info))
    }

    private fun matchesCurrent(context: Context, info: UpdateInfo): Boolean {
        val path = prefs(context).getString("downloadPath", null) ?: return false
        return File(path).absolutePath == expectedFile(context, info).absolutePath
    }

    private fun rawState(context: Context, id: Long): State {
        if (id <= 0L) return State.NONE
        val dm = context.getSystemService(DownloadManager::class.java) ?: return State.NONE
        val cursor = dm.query(DownloadManager.Query().setFilterById(id)) ?: return State.NONE
        return cursor.use {
            if (!it.moveToFirst()) return@use State.NONE
            when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> State.RUNNING
                DownloadManager.STATUS_SUCCESSFUL -> State.DONE
                DownloadManager.STATUS_FAILED -> State.FAILED
                else -> State.NONE
            }
        }
    }

    private fun installedVersionCode(context: Context): Long =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        }.getOrDefault(0L)

    private fun signerDigests(info: android.content.pm.PackageInfo?): Set<String> {
        val signatures = info?.signingInfo?.apkContentsSigners ?: return emptySet()
        return signatures.mapNotNull { signature ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
            }.getOrNull()
        }.toSet()
    }

    private fun sha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }.getOrNull()

    /** Проверяем package name, версию, SHA-256 из релиза и подпись.
     *  SHA-256 — страховка на устройствах, где PackageManager не отдаёт
     *  signingInfo для ещё не установленного APK. */
    private fun isNewerApk(context: Context, file: File, expectedSha: String): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val pm = context.packageManager
        val archive = runCatching {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return false
        if (archive.packageName != context.packageName) return false
        if (archive.longVersionCode <= installedVersionCode(context)) return false

        val installed = runCatching {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull()
        val installedSigners = signerDigests(installed)
        val archiveSigners = signerDigests(archive)
        val signatureOk = installedSigners.isNotEmpty() &&
            archiveSigners.isNotEmpty() &&
            installedSigners == archiveSigners
        val hashOk = expectedSha.isNotBlank() &&
            sha256(file).equals(expectedSha, ignoreCase = true)
        return signatureOk || hashOk
    }

    fun enqueue(context: Context, info: UpdateInfo): Long {
        val url = info.apkUrl ?: throw IllegalStateException("В релизе нет APK")
        val dm = context.getSystemService(DownloadManager::class.java)
            ?: throw IllegalStateException("DownloadManager недоступен")

        // Если загрузка уже идёт, второй раз её не создаём: иначе в шторке
        // появляются и пропадают уведомления, а на некоторых прошивках — звук.
        val runningId = currentDownloadId(context)
        if (runningId > 0L && rawState(context, runningId) == State.RUNNING) {
            return runningId
        }

        // Старую загрузку (например, предыдущей сборки) убираем, чтобы она
        // не висела в уведомлениях и не путалась с новой.
        val oldId = currentDownloadId(context)
        if (oldId > 0L) runCatching { dm.remove(oldId) }

        val file = expectedFile(context, info)
        file.parentFile?.mkdirs()
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("Обновление Волны")
            .setDescription("Скачивание обновления")
            .setMimeType("application/vnd.android.package-archive")
            // Системное уведомление скрыто: своё, тихое, показывает приложение.
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_HIDDEN)
            .setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "volna-update/${file.name}",
            )
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
        val id = dm.enqueue(request)
        prefs(context).edit()
            .putLong("downloadId", id)
            .putString("downloadPath", file.absolutePath)
            .apply()
        DownloadNotifications.started(context)
        return id
    }

    /** Скачивание APK через обход с прогрессом, проверкой размера, SHA-256 и подписи. */
    suspend fun downloadInApp(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val url = info.apkUrl ?: throw IllegalStateException("В релизе нет APK")
        val file = expectedFile(context, info)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.part")
        runCatching { temp.delete() }

        if (ProxyRuntime.state.value == BypassState.STARTING) {
            ProxyRuntime.awaitReadyBlocking(7_000L)
        }

        val clients = ArrayList<OkHttpClient>(2)
        if (ProxyRuntime.isReady) {
            clients += client(useProxy = true)
        }
        clients += client(useProxy = false)

        var lastError: Exception? = null
        var success = false
        for ((index, http) in clients.withIndex()) {
            val result = runCatching {
                http.newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "Volna/${BuildConfig.VERSION_NAME}")
                        .build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("Пустой ответ")
                    val total = body.contentLength()
                    var read = 0L
                    temp.outputStream().use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                read += n
                                onProgress(
                                    if (total > 0) {
                                        (read.toFloat() / total).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                    if (read <= 0L) throw IOException("0 байт")
                }
            }
            if (result.isSuccess) {
                success = true
                break
            }
            lastError = result.exceptionOrNull() as? Exception
            runCatching { temp.delete() }
            if (index == 0) {
                BypassLog.add("Обновление через обход не скачалось: ${lastError?.message}")
            }
        }
        if (!success) {
            val error = lastError ?: IOException("Не удалось скачать обновление")
            DownloadNotifications.failed(context)
            throw error
        }
        if (temp.length() < 1_000_000L) {
            runCatching { temp.delete() }
            DownloadNotifications.failed(context)
            throw IOException("Файл слишком маленький: ${temp.length()} байт")
        }
        val expectedSha = info.apkSha256
        if (expectedSha.isNotBlank()) {
            val actual = sha256(temp)
            if (actual == null || !actual.equals(expectedSha, ignoreCase = true)) {
                runCatching { temp.delete() }
                DownloadNotifications.failed(context)
                throw IOException("SHA-256 не совпал")
            }
        }
        if (!isNewerApk(context, temp, expectedSha)) {
            runCatching { temp.delete() }
            DownloadNotifications.failed(context)
            throw IOException("Скачанный APK не подходит по версии или подписи")
        }
        if (file.exists()) runCatching { file.delete() }
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
        prefs(context).edit()
            .putLong("downloadId", -1L)
            .putString("downloadPath", file.absolutePath)
            .apply()
        DownloadNotifications.finished(context)
        file
    }

    private fun client(useProxy: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .dns(DoH.dns)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
        if (useProxy) builder.proxySelector(ProxyRuntime.apiProxySelector)
        return builder.build()
    }

    /** Подробная причина сбоя системной загрузки — чтобы не гадать. */
    fun failureReason(context: Context): String {
        val id = currentDownloadId(context)
        if (id <= 0L) return "загрузка не создана"
        val dm = context.getSystemService(DownloadManager::class.java) ?: return "нет DownloadManager"
        val cursor = dm.query(DownloadManager.Query().setFilterById(id)) ?: return "нет данных"
        return cursor.use {
            if (!it.moveToFirst()) return@use "загрузка не найдена"
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            val bytes = it.getLong(
                it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            )
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            "статус $status, причина $reason, $bytes из $total байт"
        }
    }

    /** Убирает старые/недокачанные APK, чтобы они не занимали десятки мегабайт. */
    fun cleanupOld(context: Context) {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            "volna-update",
        )
        val installed = installedVersionCode(context)
        dir.listFiles()?.forEach { file ->
            when {
                file.name.endsWith(".part") -> runCatching { file.delete() }
                file.name.endsWith(".apk") -> {
                    val archive = runCatching {
                        context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
                    }.getOrNull()
                    if (archive != null && archive.longVersionCode <= installed) {
                        runCatching { file.delete() }
                        val prefs = prefs(context)
                        if (prefs.getString("downloadPath", null) == file.absolutePath) {
                            prefs.edit()
                                .remove("downloadPath")
                                .putLong("downloadId", -1L)
                                .apply()
                        }
                    }
                }
            }
        }
    }

    fun currentDownloadId(context: Context): Long =
        prefs(context).getLong("downloadId", -1L)

    /**
     * Состояние только для конкретного обновления. Если в prefs остался
     * файл/загрузка другой сборки, возвращается NONE, а не DONE.
     */
    fun state(context: Context, info: UpdateInfo): State {
        if (!matchesCurrent(context, info)) return State.NONE
        val id = currentDownloadId(context)
        if (id <= 0L) {
            // Файл скачан самим приложением, без системного DownloadManager.
            val file = expectedFile(context, info)
            return if (file.exists() && isNewerApk(context, file, info.apkSha256)) {
                State.DONE
            } else {
                State.NONE
            }
        }
        val raw = rawState(context, id)
        if (raw != State.DONE) return raw
        return if (isNewerApk(context, expectedFile(context, info), info.apkSha256)) {
            State.DONE
        } else {
            State.FAILED
        }
    }

    fun isDownloading(context: Context, info: UpdateInfo): Boolean =
        state(context, info) == State.RUNNING

    fun isReadyFor(context: Context, info: UpdateInfo): Boolean =
        state(context, info) == State.DONE

    fun progress(context: Context, info: UpdateInfo): Float? {
        if (state(context, info) != State.RUNNING) return null
        val id = currentDownloadId(context)
        val dm = context.getSystemService(DownloadManager::class.java) ?: return null
        val cursor = dm.query(DownloadManager.Query().setFilterById(id)) ?: return null
        return cursor.use {
            if (!it.moveToFirst()) return@use null
            val done = it.getLong(
                it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            )
            val total = it.getLong(
                it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
            )
            if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
        }
    }

    fun installCurrent(context: Context, info: UpdateInfo): InstallResult {
        if (!isReadyFor(context, info)) return InstallResult.STALE
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return InstallResult.NEED_PERMISSION
        }
        val file = expectedFile(context, info)
        val uri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.files",
                file,
            )
        }.getOrNull() ?: return InstallResult.FAILED
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(intent) }.isSuccess) {
            DownloadNotifications.cancel(context)
            InstallResult.OK
        } else {
            InstallResult.FAILED
        }
    }

    fun versionLabel(info: UpdateInfo): String =
        "${info.version} · ${info.buildId.ifBlank { BuildConfig.BUILD_ID }}"
}
