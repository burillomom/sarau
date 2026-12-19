package app.sarau

import app.sarau.playback.SarauAutoIds
import app.sarau.playback.SarauAutoIds.AutoNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoMediaLibraryTest {
    @Test
    fun roundTripsAllAutoNodesIncludingSpecialCharacters() {
        val nodes = listOf(
            AutoNode.Root,
            AutoNode.Recent,
            AutoNode.TabHome,
            AutoNode.TabAlbums,
            AutoNode.TabArtists,
            AutoNode.TabGenres,
            AutoNode.Album("al-123:special/id with spaces"),
            AutoNode.Artist("ar:99/café"),
            AutoNode.Genre("MPB / Bossa Nova"),
            AutoNode.Genre("Rock & Roll · Clássico"),
            AutoNode.PlayAlbumTrack("album:xyz/1", 7),
            AutoNode.PlayMix(kind = "random"),
            AutoNode.PlayMix(kind = "albums"),
            AutoNode.PlayMix(kind = "artist", arg = "ar:42/ção"),
            AutoNode.PlayMix(kind = "genre", arg = "MPB / Bossa Nova", mode = "albums"),
            AutoNode.PlayMix(kind = "genre", arg = "Pós-Punk / Wave", mode = "tracks"),
            AutoNode.PlaySearchTrack("tr:88/a+b"),
        )

        for (node in nodes) {
            val encoded = SarauAutoIds.encode(node)
            val parsed = SarauAutoIds.parse(encoded)
            assertEquals("Failed round-trip for $encoded", node, parsed)
        }
    }

    @Test
    fun parseRejectsInvalidIds() {
        assertNull(SarauAutoIds.parse(""))
        assertNull(SarauAutoIds.parse("unknown:id"))
        assertNull(SarauAutoIds.parse("play:album:abc:-1"))
        assertNull(SarauAutoIds.parse("play:album:abc:notanumber"))
        assertNull(SarauAutoIds.parse("play:mix:unknown_kind:arg"))
    }

    @Test
    fun paginateHandlesBoundsAndEdgeCases() {
        val items = (0 until 10).toList()

        assertEquals(listOf(0, 1, 2), SarauAutoIds.paginate(items, page = 0, pageSize = 3))
        assertEquals(listOf(3, 4, 5), SarauAutoIds.paginate(items, page = 1, pageSize = 3))
        assertEquals(listOf(9), SarauAutoIds.paginate(items, page = 3, pageSize = 3))
        assertEquals(emptyList<Int>(), SarauAutoIds.paginate(items, page = 4, pageSize = 3))
        assertEquals(items, SarauAutoIds.paginate(items, page = 0, pageSize = Int.MAX_VALUE))
        assertEquals(emptyList<Int>(), SarauAutoIds.paginate(items, page = 1, pageSize = Int.MAX_VALUE))
        assertEquals(emptyList<Int>(), SarauAutoIds.paginate(items, page = -1, pageSize = 3))
        assertEquals(emptyList<Int>(), SarauAutoIds.paginate(items, page = 0, pageSize = 0))
        assertEquals(emptyList<Int>(), SarauAutoIds.paginate(emptyList<Int>(), page = 0, pageSize = 10))
    }
}
