package com.volna.player

import com.volna.player.data.OnlineRepository
import com.volna.player.data.Track
import com.volna.player.data.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankingTest {

    private fun track(title: String, artist: String, url: String) = Track(
        id = url,
        title = title,
        artist = artist,
        pageUrl = url,
        source = TrackSource.YOUTUBE,
    )

    @Test
    fun keepsDifferentVersionsOfSameSong() {
        val list = listOf(
            track("Song", "Artist", "https://youtu.be/a"),
            track("Song", "Artist", "https://youtu.be/b"),
            track("Song", "Artist", "https://youtu.be/a"),
        )
        assertEquals(2, OnlineRepository.uniqueResults(list).size)
    }

    @Test
    fun exactMatchGoesFirstAndLiveStaysBelow() {
        val list = listOf(
            track("Song (Live)", "Artist", "https://youtu.be/live"),
            track("Song", "Artist", "https://youtu.be/original"),
            track("Another Song", "Artist", "https://youtu.be/other"),
        )
        val ranked = OnlineRepository.rankForQuery(list, "Artist - Song")
        assertEquals("Song", ranked.first().title)
    }

    @Test
    fun artistSearchPutsThatArtistOnTop() {
        val list = listOf(
            track("Other", "Someone", "https://youtu.be/other"),
            track("Hit", "Artist", "https://youtu.be/hit"),
            track("Song", "Artist", "https://youtu.be/song"),
        )
        val ranked = OnlineRepository.rankForQuery(list, "Artist")
        assertEquals("Artist", ranked.first().artist)
    }
}
