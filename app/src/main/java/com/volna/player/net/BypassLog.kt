package com.volna.player.net

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Небольшой журнал работы обхода DPI.
 *
 * Пишется и в logcat, и в память: журнал виден на экране «Диагностика» и его
 * можно скопировать с телефона, не подключая adb. На реальном устройстве это
 * единственный быстрый способ понять, почему стратегия не сработала.
 */
object BypassLog {

    private const val MAX_LINES = 250
    private const val TAG = "VolnaBypass"

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    fun add(message: String) {
        Log.d(TAG, message)
        val line = "${timeFormat.format(Date())}  $message"
        _lines.value = (_lines.value + line).takeLast(MAX_LINES)
    }

    fun clear() {
        _lines.value = emptyList()
    }

    fun dump(): String = _lines.value.joinToString("\n")
}
