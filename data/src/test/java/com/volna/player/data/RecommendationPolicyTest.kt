package com.volna.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationPolicyTest {

    private fun track(title: String, artist: String, id: String = title + artist) = Track(
        id = id,
        title = title,
        artist = artist,
        durationMs = 180_000L,
    )

    private fun candidate(
        title: String,
        artist: String,
        source: CandidateSource,
        shared: Boolean = true,
        score: Double = 1.0,
    ) = ScoredCandidate(track(title, artist), score, source, shared)

    @Test
    fun titleSearchTakesNoMoreThanQuarter() {
        val primary = (1..20).map {
            candidate("Трек$it", "Артист $it", CandidateSource.ARTIST, score = 2.0)
        }
        val title = (1..20).map {
            candidate("Название$it", "Другой $it", CandidateSource.TITLE, score = 3.0)
        }
        val result = RecommendationPolicy.compose(primary + title, limit = 40)
        val selectedTitles = result.count { it.title.startsWith("Название") }
        assertEquals(5, selectedTitles)
    }

    @Test
    fun sameTitleFamilyAppearsOnce() {
        val candidates = listOf(
            candidate("Крест", "Первый", CandidateSource.TITLE),
            candidate("Крест и меч", "Второй", CandidateSource.TITLE),
            candidate("Крест мой", "Третий", CandidateSource.TITLE),
        )
        val result = RecommendationPolicy.compose(candidates, limit = 10)
        assertEquals(1, result.size)
    }

    @Test
    fun mediumKeepsTwoSharedOfThree() {
        val candidates = listOf(
            candidate("Один", "А", CandidateSource.RELATED, shared = true),
            candidate("Два", "Б", CandidateSource.RELATED, shared = false),
            candidate("Три", "В", CandidateSource.RELATED, shared = false),
            candidate("Четыре", "Г", CandidateSource.RELATED, shared = true),
        )
        val result = RecommendationPolicy.compose(candidates, limit = 4, medium = true)
        assertEquals(4, result.size)
        assertEquals(0, result.take(3).count { it.title == "Три" })
        assertTrue(result.any { it.title == "Один" })
        assertTrue(result.any { it.title == "Четыре" })
    }

    @Test
    fun artistDoesNotRepeatMoreThanTwice() {
        val candidates = (1..5).map {
            candidate("Песня$it", "Один артист", CandidateSource.ARTIST)
        }
        val result = RecommendationPolicy.compose(candidates, limit = 5)
        assertEquals(2, result.size)
    }

    @Test
    fun sameTitleFamilyIsBlockedFromAnySource() {
        val candidates = listOf(
            candidate("Крест", "Первый", CandidateSource.ARTIST),
            candidate("Крест и меч", "Второй", CandidateSource.RELATED),
            candidate("Крест мой", "Третий", CandidateSource.ARTIST),
        )
        val result = RecommendationPolicy.compose(candidates, limit = 10)
        assertEquals(1, result.size)
    }

    @Test
    fun mediumFillsQueueAfterSharedCandidatesEnd() {
        val candidates = listOf(
            candidate("Общая", "А", CandidateSource.RELATED, shared = true),
        ) + (1..10).map {
            candidate("Свободная$it", "Б $it", CandidateSource.RELATED, shared = false)
        }
        val result = RecommendationPolicy.compose(candidates, limit = 5, medium = true)
        assertEquals(5, result.size)
    }

    @Test
    fun titleOnlyQueueTakesQuarterOfLimit() {
        val candidates = (1..20).map {
            candidate("Название$it", "Артист $it", CandidateSource.TITLE)
        }
        val result = RecommendationPolicy.compose(candidates, limit = 20)
        assertEquals(5, result.size)
    }
}
