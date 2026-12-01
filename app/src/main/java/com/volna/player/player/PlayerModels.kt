package com.volna.player.player

data class NowPlaying(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val isLocal: Boolean = false,
    val isCopy: Boolean = false,
)

data class QueueEntry(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val isLocal: Boolean = false,
    val isCopy: Boolean = false,
)

data class TrendFolder(
    val id: String,
    val title: String,
    val subtitle: String,
)
