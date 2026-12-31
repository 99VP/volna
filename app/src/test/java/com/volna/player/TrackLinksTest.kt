package com.volna.player

import com.volna.player.data.TrackLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackLinksTest {

    @Test
    fun youtubeVariantsKeepSameVideoId() {
        val variants = TrackLinks.variants("https://youtu.be/dQw4w9WgXcQ")
        val id = "dQw4w9WgXcQ"
        assertEquals(4, variants.size)
        assertTrue(variants.all { it.contains(id) })
        assertTrue(variants.any { it.startsWith("https://music.youtube.com/watch?v=$id") })
    }

    @Test
    fun watchUrlWithExtraParamsKeepsVideoId() {
        val variants = TrackLinks.variants("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RD123")
        assertTrue(variants.all { it.contains("dQw4w9WgXcQ") })
        assertTrue(variants.drop(1).none { it.contains("list=") })
    }

    @Test
    fun nonYoutubeUrlIsNotRewritten() {
        val page = "https://soundcloud.com/artist/track"
        assertEquals(listOf(page), TrackLinks.variants(page))
    }
}
