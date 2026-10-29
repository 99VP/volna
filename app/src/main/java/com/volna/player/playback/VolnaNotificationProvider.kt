package com.volna.player.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.volna.player.R

/** Уведомление плеера: лайк, назад, пауза, вперёд, повтор. */
@androidx.annotation.OptIn(UnstableApi::class)
class VolnaNotificationProvider(
    private val context: Context,
    private val isFavorite: (MediaItem) -> Boolean = { false },
) : MediaNotification.Provider {

    private val iconLike = IconCompat.createWithResource(context, R.drawable.ic_favorite_border)
    private val iconLikeOn = IconCompat.createWithResource(context, R.drawable.ic_favorite)
    private val iconRepeat = IconCompat.createWithResource(context, R.drawable.ic_repeat)
    private val iconRepeatOne = IconCompat.createWithResource(context, R.drawable.ic_repeat_one)
    private val iconRepeatOff = IconCompat.createWithResource(context, R.drawable.ic_repeat_off)
    private val iconPrev = IconCompat.createWithResource(context, R.drawable.ic_prev)
    private val iconNext = IconCompat.createWithResource(context, R.drawable.ic_next)
    private val iconPlay = IconCompat.createWithResource(context, R.drawable.ic_play)
    private val iconPause = IconCompat.createWithResource(context, R.drawable.ic_pause)

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        callback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        ensureChannel()
        val player = mediaSession.player
        val metadata = player.mediaMetadata
        val title = metadata.title?.toString().orEmpty().ifBlank { "Волна" }
        val artist = metadata.artist?.toString().orEmpty()
        val isPlaying = player.isPlaying
        val liked = player.currentMediaItem?.let { item ->
            runCatching { isFavorite(item) }.getOrDefault(false)
        } == true

        val like = actionFactory.createCustomAction(
            mediaSession,
            if (liked) iconLikeOn else iconLike,
            if (liked) "Убрать из избранного" else "В избранное",
            ACTION_LIKE,
            Bundle.EMPTY,
        )
        val prev = actionFactory.createCustomAction(
            mediaSession, iconPrev, "Назад", ACTION_PREV, Bundle.EMPTY,
        )
        val playPause = actionFactory.createCustomAction(
            mediaSession,
            if (isPlaying) iconPause else iconPlay,
            if (isPlaying) "Пауза" else "Играть",
            ACTION_PLAY_PAUSE,
            Bundle.EMPTY,
        )
        val repeatIcon = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> iconRepeatOne
            Player.REPEAT_MODE_ALL -> iconRepeat
            else -> iconRepeatOff
        }
        val repeatLabel = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> "Повтор одного"
            Player.REPEAT_MODE_ALL -> "Повтор всех"
            else -> "Повтор выключен"
        }
        val repeat = actionFactory.createCustomAction(
            mediaSession, repeatIcon, repeatLabel, ACTION_REPEAT, Bundle.EMPTY,
        )

        val actions = ArrayList<NotificationCompat.Action>(5)
        val compact = ArrayList<Int>(3)
        actions += like
        compact += actions.size
        actions += prev
        compact += actions.size
        actions += playPause
        if (player.hasNextMediaItem()) {
            compact += actions.size
            actions += actionFactory.createCustomAction(
                mediaSession, iconNext, "Вперёд", ACTION_NEXT, Bundle.EMPTY,
            )
        }
        actions += repeat

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(mediaSession.sessionActivity)
            .setDeleteIntent(
                actionFactory.createMediaActionPendingIntent(mediaSession, Player.COMMAND_STOP.toLong()),
            )
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        actions.forEach { builder.addAction(it) }
        builder.setStyle(
            MediaNotificationCompat.MediaStyle()
                .setMediaSession(mediaSession.sessionCompatToken)
                .setShowActionsInCompactView(*compact.take(3).toIntArray()),
        )

        return MediaNotification(NOTIFICATION_ID, builder.build())
    }

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean = false

    private fun ensureChannel() {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Воспроизведение",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "volna_playback"
        const val NOTIFICATION_ID = 1001
        const val ACTION_LIKE = "com.volna.player.LIKE"
        const val ACTION_REPEAT = "com.volna.player.REPEAT"
        const val ACTION_PREV = "com.volna.player.PREV"
        const val ACTION_PLAY_PAUSE = "com.volna.player.PLAY_PAUSE"
        const val ACTION_NEXT = "com.volna.player.NEXT"
    }
}
