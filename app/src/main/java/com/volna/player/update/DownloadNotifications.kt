package com.volna.player.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.volna.player.R

/** Одно тихое уведомление о загрузке обновления. */
object DownloadNotifications {

    private const val CHANNEL_ID = "volna_download"
    private const val NOTIFICATION_ID = 1002

    fun started(context: Context) {
        post(
            context,
            title = "Волна",
            text = "Скачивание обновления…",
            ongoing = true,
        )
    }

    fun finished(context: Context) {
        post(
            context,
            title = "Волна",
            text = "Обновление скачано",
            ongoing = false,
        )
    }

    fun failed(context: Context) {
        post(
            context,
            title = "Волна",
            text = "Не удалось скачать обновление",
            ongoing = false,
        )
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun post(context: Context, title: String, text: String, ongoing: Boolean) {
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Загрузки",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Скачивание обновлений приложения"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}
