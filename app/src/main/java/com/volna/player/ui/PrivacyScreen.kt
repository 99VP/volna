package com.volna.player.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.volna.player.R

@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize().edgeSwipeBack { onBack() },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Text("Политика конфиденциальности", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            Paragraph(
                "Избранное, история, плейлисты, настройки и кэш хранятся только на телефоне. " +
                    "Аккаунта, рекламы и аналитики нет.",
            )
            Paragraph(
                "В сеть уходят запросы к YouTube и SoundCloud для поиска и воспроизведения " +
                    "и проверка обновлений на GitHub.",
            )
            Paragraph(
                "Разрешения: уведомления, доступ к аудиофайлам и установка обновлений. " +
                    "SMS, контакты, геолокация и специальные возможности не используются.",
            )
            Paragraph(
                "Обход DPI — локальный прокси на 127.0.0.1, а не VPN. " +
                    "Трафик других приложений не перехватывается.",
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Paragraph(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
