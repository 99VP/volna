package com.volna.player

import com.volna.player.data.audiblePosition
import com.volna.player.data.keptSegments
import com.volna.player.data.removedIntervals
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalCutTest {

    @Test
    fun flagsCutOnlyInPairs() {
        assertEquals(listOf(10_000L to 20_000L), removedIntervals(listOf(10_000, 20_000)))
        assertEquals(
            listOf(10_000L to 20_000L, 30_000L to 40_000L),
            removedIntervals(listOf(10_000, 20_000, 30_000, 40_000)),
        )
        assertEquals(listOf(10_000L to 20_000L), removedIntervals(listOf(10_000, 20_000, 30_000)))
        assertEquals(emptyList<Pair<Long, Long>>(), removedIntervals(listOf(10_000)))
    }

    @Test
    fun keptSegmentsSkipRemovedPairs() {
        assertEquals(
            listOf(0L to 10_000L, 20_000L to 60_000L),
            keptSegments(0, 60_000, listOf(10_000, 20_000)),
        )
        assertEquals(
            listOf(0L to 10_000L, 20_000L to 30_000L, 40_000L to 60_000L),
            keptSegments(0, 60_000, listOf(10_000, 20_000, 30_000, 40_000)),
        )
        assertEquals(
            listOf(5_000L to 10_000L, 20_000L to 50_000L),
            keptSegments(5_000, 50_000, listOf(10_000, 20_000, 40_000)),
        )
    }

    @Test
    fun playbackSkipsRemovedPart() {
        val flags = listOf(10_000L, 20_000L)
        assertEquals(5_000L, audiblePosition(5_000, 0, 60_000, flags))
        assertEquals(20_000L, audiblePosition(15_000, 0, 60_000, flags))
        assertEquals(30_000L, audiblePosition(30_000, 0, 60_000, flags))
        assertEquals(0L, audiblePosition(65_000, 0, 60_000, flags))
    }
}
