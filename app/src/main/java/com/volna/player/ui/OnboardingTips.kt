package com.volna.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.volna.player.R

@Composable
fun OnboardingTips() {
    val steps = listOf(
        OnboardingStep(
            title = "Добро пожаловать в Волну",
            subtitle = "Спокойный медиаплеер без аккаунтов, рекламы и аналитики",
            icon = R.drawable.ic_playlist_add,
            color = MaterialTheme.colorScheme.primary,
        ),
        OnboardingStep(
            title = "Ваша музыка остаётся на телефоне",
            subtitle = "Ничего не уходит в сеть, никакой слежки и сбор данных",
            icon = R.drawable.ic_playlist_add,
            color = MaterialTheme.colorScheme.secondary,
        ),
        OnboardingStep(
            title = "Лайкайте треки для «Моей волны»",
            subtitle = "Плеер подберет похожую музыку по вашему вкусу",
            icon = R.drawable.ic_playlist_add,
            color = MaterialTheme.colorScheme.primary,
        ),
    )

    val currentStep = remember { mutableIntStateOf(0) }
    val isLast = currentStep.value == steps.size - 1

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .width(320.dp)
                .padding(24.dp),
        ) {
            Spacer(Modifier.height(40.dp))
            Icon(
                painterResource(steps[currentStep.value].icon),
                contentDescription = null,
                tint = steps[currentStep.value].color,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(24.dp))
            Text(
                steps[currentStep.value].title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                steps[currentStep.value].subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(40.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row {
                    repeat(steps.size) { i ->
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (i <= currentStep.value) steps[currentStep.value].color.copy(alpha = 0.9f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                                ),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                }

                if (!isLast) {
                    TextButton(
                        onClick = { currentStep.value = currentStep.value + 1 },
                    ) {
                        Text("Пропустить")
                    }
                } else {
                    Button(
                        onClick = { /* завершить наboarding */ },
                    ) {
                        Text("Начать")
                    }
                }
            }
        }
    }
}

private data class OnboardingStep(
    val title: String,
    val subtitle: String,
    val icon: Int,
    val color: androidx.compose.ui.graphics.Color,
)
