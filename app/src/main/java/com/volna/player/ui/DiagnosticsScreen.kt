package com.volna.player.ui

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.volna.player.BuildConfig
import com.volna.player.R
import com.volna.player.net.BypassState
import com.volna.player.net.ProxyRuntime
import kotlinx.coroutines.launch
import java.security.MessageDigest

@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val state by ProxyRuntime.state.collectAsState()
    val strategy by ProxyRuntime.strategy.collectAsState()
    val detail by ProxyRuntime.detail.collectAsState()
    val best by ProxyRuntime.best.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize().edgeSwipeBack { onBack() },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Text("Диагностика", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Обход: " + when (state) {
                    BypassState.READY -> "работает"
                    BypassState.STARTING -> "проверка"
                    BypassState.DIRECT -> "не требуется"
                    BypassState.DISABLED -> "выключен"
                    BypassState.VPN_ACTIVE -> "приостановлен (включён VPN)"
                    BypassState.FAILED -> "не удалось запустить"
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (strategy.isNotBlank()) {
                Text(
                    "Стратегия: $strategy",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        ProxyRuntime.optimize(context)
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Проверяю…" else "Проверить стратегии")
            }
            if (busy) {
                Spacer(Modifier.height(14.dp))
                CircularProgressIndicator()
                Spacer(Modifier.height(8.dp))
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                best?.let { result ->
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Лучшая: ${result.name}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "YouTube: ${result.successes}/${result.total} · отклик ${result.ttfbMs} мс",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (best == null && detail.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${BuildConfig.VERSION_NAME} · сборка ${BuildConfig.BUILD_ID}",
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "код ${BuildConfig.VERSION_CODE}",
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "SHA-256 подписи ${signingSha(context).take(20)}…",
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

internal fun signingSha(context: android.content.Context): String {
    val pm = context.packageManager
    val packageInfo = runCatching {
        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    }.getOrNull() ?: return "—"
    val signature = packageInfo.signingInfo?.apkContentsSigners?.firstOrNull() ?: return "—"
    val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}
