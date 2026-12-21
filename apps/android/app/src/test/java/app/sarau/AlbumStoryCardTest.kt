package app.sarau

import app.sarau.model.Track
import app.sarau.ui.components.StoryStyle
import app.sarau.ui.components.StoryTheme
import app.sarau.ui.components.defaultStoryThemeForStyle
import app.sarau.ui.components.formatStoryQuality
import app.sarau.ui.components.pickVisibleTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumStoryCardTest {
    private fun makeTracks(count: Int): List<Track> = (1..count).map { i ->
        Track(
            id = "t$i",
            title = "Track $i",
            artist = "Artist",
            album = "Album",
            suffix = "flac",
            bitDepth = 16,
            samplingRate = 44100,
        )
    }

    @Test
    fun `pickVisibleTracks keeps featured track 11 visible in 5-track window`() {
        val tracks = makeTracks(12)
        val visible = pickVisibleTracks(tracks, featuredTrackId = "t11", maxCount = 5)
        assertEquals(5, visible.size)
        assertTrue(visible.any { it.track.id == "t11" && it.isFeatured && it.displayIndex == 11 })
        // Order must stay strictly ascending.
        assertEquals(visible.map { it.displayIndex }.sorted(), visible.map { it.displayIndex })
    }

    @Test
    fun `pickVisibleTracks keeps featured track 11 visible in 8-track window`() {
        val tracks = makeTracks(12)
        val visible = pickVisibleTracks(tracks, featuredTrackId = "t11", maxCount = 8)
        assertEquals(8, visible.size)
        assertTrue(visible.any { it.track.id == "t11" && it.isFeatured && it.displayIndex == 11 })
        assertEquals(5, visible.first().displayIndex)
        assertEquals(12, visible.last().displayIndex)
    }

    @Test
    fun `pickVisibleTracks returns leading tracks when featured is null`() {
        val tracks = makeTracks(12)
        val visible = pickVisibleTracks(tracks, featuredTrackId = null, maxCount = 5)
        assertEquals(listOf(1, 2, 3, 4, 5), visible.map { it.displayIndex })
        assertTrue(visible.none { it.isFeatured })
    }

    @Test
    fun `pickVisibleTracks handles short album without padding`() {
        val tracks = makeTracks(3)
        val visible = pickVisibleTracks(tracks, featuredTrackId = "t2", maxCount = 8)
        assertEquals(3, visible.size)
        assertTrue(visible[1].isFeatured)
    }

    @Test
    fun `formatStoryQuality renders flac bit depth and sample rate`() {
        assertEquals("FLAC 16/44.1", formatStoryQuality(makeTracks(4)))
        val mp3Tracks = listOf(
            Track(id = "m1", title = "A", artist = "X", album = "Y", suffix = "mp3", bitRate = 320),
            Track(id = "m2", title = "B", artist = "X", album = "Y", suffix = "mp3", bitRate = 320),
        )
        assertEquals("MP3 320", formatStoryQuality(mp3Tracks))
        assertEquals("", formatStoryQuality(emptyList()))
        assertEquals("FLAC", formatStoryQuality(emptyList(), albumFormat = "flac"))
    }

    @Test
    fun `default theme is light for poster and dark for others`() {
        assertEquals(StoryTheme.LIGHT, defaultStoryThemeForStyle(StoryStyle.POSTER))
        assertEquals(StoryTheme.DARK, defaultStoryThemeForStyle(StoryStyle.VINYL))
        assertEquals(StoryTheme.DARK, defaultStoryThemeForStyle(StoryStyle.GLASS))
        assertEquals(StoryTheme.DARK, defaultStoryThemeForStyle(StoryStyle.OBI))
    }
}
