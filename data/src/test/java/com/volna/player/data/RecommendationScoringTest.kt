package com.volna.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationScoringTest {

    private fun track(title: String, artist: String) = Track(
        id = title,
        title = title,
        artist = artist,
        durationMs = 180_000L,
    )

    @Test
    fun waveRejectsForeignTrackThatOnlySharesLanguage() {
        val foreign = track("Совсем другая песня", "Другой исполнитель")
        val score = factorScore(
            foreign,
            artistKeys = setOf("любимый исполнитель"),
            moods = setOf("calm"),
            contextMoods = emptySet(),
            sounds = emptySet(),
            years = emptyList(),
            preferRu = true,
            languageFilter = -1,
            heard = emptySet(),
            requireShared = true,
        )
        assertTrue(score < 0.0)
    }

    @Test
    fun waveKeepsTrackWithSharedMood() {
        val calm = track("Calm chill song", "Another artist")
        val score = factorScore(
            calm,
            artistKeys = setOf("favorite artist"),
            moods = setOf("calm"),
            contextMoods = emptySet(),
            sounds = emptySet(),
            years = emptyList(),
            preferRu = false,
            languageFilter = -1,
            heard = emptySet(),
            requireShared = true,
        )
        assertTrue(score > 0.0)
    }

    @Test
    fun waveKeepsFavoriteArtist() {
        val sameArtist = track("Совсем другая песня", "Любимый исполнитель")
        val score = factorScore(
            sameArtist,
            artistKeys = setOf("любимый исполнитель"),
            moods = setOf("calm"),
            contextMoods = emptySet(),
            sounds = emptySet(),
            years = emptyList(),
            preferRu = true,
            languageFilter = -1,
            heard = emptySet(),
            requireShared = true,
        )
        assertTrue(score > 0.0)
    }

    @Test
    fun offlineWaveDoesNotAddRandomNoiseFile() {
        val favorite = track("Calm chill song", "Favorite artist")
        val noise = track("Brown noise 10 hours", "Nature sounds")
        val taste = OnlineRepository.MyWaveTaste(
            seeds = listOf(favorite),
            artists = listOf("Favorite artist"),
            disliked = emptySet(),
            heard = emptySet(),
            preferRu = false,
            moods = setOf("calm"),
            contextMoods = emptySet(),
        )
        val wave = OnlineRepository.localWave(taste, listOf(favorite, noise))
        assertEquals(listOf(favorite.id), wave.map { it.id })
    }
}
