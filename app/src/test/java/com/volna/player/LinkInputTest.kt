package com.volna.player

import com.volna.player.data.OnlineRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkInputTest {

    @Test
    fun youtubeLinksAreNormalized() {
        val id = "dQw4w9WgXcQ"
        assertEquals(
            "https://www.youtube.com/watch?v=$id",
            OnlineRepository.linkFromInput("https://youtu.be/$id?si=abc"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=$id",
            OnlineRepository.linkFromInput("https://music.youtube.com/watch?v=$id&list=RD"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=$id",
            OnlineRepository.linkFromInput("https://www.youtube.com/shorts/$id"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=$id",
            OnlineRepository.linkFromInput(id),
        )
    }

    @Test
    fun textIsNotLink() {
        assertNull(OnlineRepository.linkFromInput("просто название песни"))
    }
}
