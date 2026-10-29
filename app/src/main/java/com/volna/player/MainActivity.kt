package com.volna.player

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.volna.player.ui.VolnaRoot
import com.volna.player.ui.WatchLink
import com.volna.player.ui.theme.VolnaTheme

class MainActivity : ComponentActivity() {

    private var pendingWatch by mutableStateOf<WatchLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        enableEdgeToEdge()
        pendingWatch = parseWatchLink(intent)
        setContent {
            VolnaTheme {
                VolnaRoot(
                    initialWatch = pendingWatch,
                    onWatchConsumed = {
                        pendingWatch = null
                        // Чтобы поворот экрана не открыл тот же просмотр снова.
                        intent?.data = null
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWatch = parseWatchLink(intent)
    }

    private fun parseWatchLink(intent: Intent?): WatchLink? {
        val data = intent?.data ?: return null
        if (data.scheme != "volna" || data.host != "watch") return null
        val url = data.getQueryParameter("url")
        if (url.isNullOrBlank()) return null
        val parsed = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val host = parsed.host?.lowercase().orEmpty()
        if (host.isBlank()) return null
        val trusted = scheme == "https" && TRUSTED_WATCH_HOSTS.any {
            host == it || host.endsWith(".$it")
        }
        val seconds = data.getQueryParameter("t")
            ?.toLongOrNull()
            ?.coerceIn(0L, 6L * 60L * 60L) ?: 0L
        return WatchLink(
            url = url,
            positionMs = seconds * 1000L,
            external = !trusted,
        )
    }

    private companion object {
        val TRUSTED_WATCH_HOSTS = listOf(
            "youtube.com", "youtu.be", "soundcloud.com", "bandcamp.com",
        )
    }
}
