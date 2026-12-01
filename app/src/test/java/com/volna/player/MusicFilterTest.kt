package com.volna.player

import com.volna.player.data.MusicFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicFilterTest {

    @Test
    fun podcastsAndLongVideosAreRejected() {
        assertFalse(MusicFilter.isSong("Подкаст #12: как всё устроено", 3600))
        assertFalse(MusicFilter.isSong("The Sacred Life Podcast", 3215))
        assertFalse(MusicFilter.isSong("Интервью 3", 101))
        assertFalse(MusicFilter.isSong("Lo-Fi Mix 2026", 259))
        assertFalse(MusicFilter.isSong("Artist - Song", 3600))
        assertTrue(MusicFilter.isSong("Artist - Song", 210))
        assertTrue(MusicFilter.isSong("Моя песня", 180))
        assertTrue(MusicFilter.isSong("Сказка", 357))
        assertTrue(MusicFilter.isSong("Heart Shaped Box (2013 Mix)", 279))
    }

    @Test
    fun titleFamilyGroupsSameFirstWord() {
        assertEquals("крест", MusicFilter.titleFamily("Крест"))
        assertEquals("крест", MusicFilter.titleFamily("Крест и меч"))
        assertFalse(MusicFilter.titleFamily("Крест") == MusicFilter.titleFamily("Пламя"))
    }

    @Test
    fun cautiousDedupeKeepsLiveAndRemix() {
        val base = "Artist - Song (Official Video)"
        assertTrue(MusicFilter.sameSongCautious(base, "Artist - Topic", "Song", "Artist"))
        assertTrue(MusicFilter.sameSongCautious("Song (Lyrics)", "Artist", "Song", "ArtistVEVO"))
        assertFalse(MusicFilter.sameSongCautious("Song (Live)", "Artist", "Song", "Artist"))
        assertFalse(MusicFilter.sameSongCautious("Song (Remix)", "Artist", "Song", "Artist"))
        assertFalse(MusicFilter.sameSongCautious("Song", "Artist", "Another Song", "Artist"))
    }

    @Test
    fun artistPrefixAndTopicAreNormalized() {
        assertEquals("artist|song", MusicFilter.dedupeKey("Artist - Song", "Artist - Topic"))
        assertEquals("artist|song", MusicFilter.dedupeKey("Song (Official Video)", "ArtistVEVO"))
        assertEquals("artist|song live", MusicFilter.dedupeKey("Song (Live)", "Artist"))
    }

    @Test
    fun splitsArtistAndSongFromTitle() {
        val chinese = MusicFilter.splitArtistTitle("周杰伦 - 晴天 (Official Video)", "周杰伦 - Topic")
        assertEquals("周杰伦", chinese.artist)
        assertEquals("晴天 (Official Video)", chinese.title)
        assertEquals("晴天", MusicFilter.cleanSongTitle(chinese.title))

        val reversed = MusicFilter.splitArtistTitle("晴天 - 周杰伦", "周杰伦")
        assertEquals("周杰伦", reversed.artist)
        assertEquals("晴天", reversed.title)

        val label = MusicFilter.splitArtistTitle("Jay Chou - 晴天 [官方MV]", "Some Label")
        assertEquals("Jay Chou", label.artist)
        assertEquals("晴天 [官方MV]", label.title)

        val fullWidth = MusicFilter.splitArtistTitle("周杰伦－晴天", "")
        assertEquals("周杰伦", fullWidth.artist)
        assertEquals("晴天", fullWidth.title)

        val noSeparator = MusicFilter.splitArtistTitle("晴天", "周杰伦 - Topic")
        assertEquals("周杰伦", noSeparator.artist)
        assertEquals("晴天", noSeparator.title)

        val variant = MusicFilter.splitArtistTitle("Song - Live", "Artist")
        assertEquals("Artist", variant.artist)
        assertEquals("Song - Live", variant.title)

        val insideBrackets = MusicFilter.splitArtistTitle("Song (Live - 2024)", "Artist")
        assertEquals("Artist", insideBrackets.artist)
        assertEquals("Song (Live - 2024)", insideBrackets.title)
    }

    @Test
    fun searchFilterKeepsOfficialUploads() {
        assertTrue(MusicFilter.isSongForSearch("Song (Official Video)", 210))
        assertTrue(MusicFilter.isSongForSearch("周杰伦 - 晴天 (官方MV)", 269))
        assertFalse(MusicFilter.isSongForSearch("Podcast #12", 3600))
        assertFalse(MusicFilter.isSongForSearch("Lo-Fi Mix 2026", 259))
    }

    @Test
    fun chineseTokensStayInQuery() {
        assertEquals(listOf("周杰伦", "晴天"), MusicFilter.queryTokens("周杰伦 晴天"))
        assertEquals(listOf("王菲"), MusicFilter.queryTokens("王菲"))
    }

    @Test
    fun instrumentalHintsCoverDifferentGenres() {
        assertTrue(MusicFilter.isInstrumentalText("Piano Theme"))
        assertTrue(MusicFilter.isInstrumentalText("Guitar instrumental"))
        assertTrue(MusicFilter.isInstrumentalText("Lofi chill beats"))
        assertTrue(MusicFilter.isInstrumentalText("Orchestral soundtrack"))
        assertTrue(MusicFilter.isInstrumentalText("No vocals ambient"))
        assertTrue(MusicFilter.isInstrumentalText("纯音乐"))
        assertFalse(MusicFilter.isInstrumentalText("Love song"))
        assertFalse(MusicFilter.isInstrumentalText("Lost in the dark"))
        assertFalse(MusicFilter.isInstrumentalText("Post Malone - Circles"))
    }

    @Test
    fun russianTrendsRejectOtherLanguages() {
        assertFalse(MusicFilter.isRussianText("Соғиндим бугун"))
        assertFalse(MusicFilter.isRussianText("Йолғонмиди Айт"))
        assertFalse(MusicFilter.isRussianText("Arshavir Martirosyan"))
        assertFalse(MusicFilter.isRussianText("СУДЬБА | JAKATAGIR | ARMENIAN SO..."))
        assertFalse(MusicFilter.isRussianText("Вадичон Азизов“Мехрубоном“2026"))

        assertTrue(MusicFilter.isRussianText("Огонь в душе"))
        assertTrue(MusicFilter.isRussianText("Слишком поздно"))
        assertTrue(MusicFilter.isRussianText("Луиза"))
        assertTrue(MusicFilter.isRussianText("КОД ГИАС"))
    }
}
