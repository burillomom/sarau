package app.sarau

import app.sarau.ui.components.StoryStyle
import app.sarau.ui.components.WrappedFocus
import app.sarau.ui.components.formatStatMonthLabel
import app.sarau.ui.components.formatWrappedHoursMins
import app.sarau.ui.components.wrappedFilename
import org.junit.Assert.assertEquals
import org.junit.Test

class WrappedCardTest {
    @Test
    fun `formatStatMonthLabel converts yyyy-mm keys to Portuguese labels`() {
        assertEquals("Janeiro 2026", formatStatMonthLabel("2026-01"))
        assertEquals("Março 2026", formatStatMonthLabel("2026-03"))
        assertEquals("Dezembro 2026", formatStatMonthLabel("2026-12"))
        assertEquals("invalid", formatStatMonthLabel("invalid"))
        assertEquals("2026-13", formatStatMonthLabel("2026-13"))
    }

    @Test
    fun `formatWrappedHoursMins formats durations cleanly`() {
        assertEquals("0 min", formatWrappedHoursMins(0L))
        assertEquals("45 min", formatWrappedHoursMins(45 * 60_000L))
        assertEquals("2h 15m", formatWrappedHoursMins(135 * 60_000L))
        assertEquals("0 min", formatWrappedHoursMins(-5000L))
    }

    @Test
    fun `wrappedFilename sanitizes suffix and appends style`() {
        assertEquals("sarau-wrapped-2026-12-vinyl.png", wrappedFilename("2026-12", StoryStyle.VINYL))
        assertEquals("sarau-wrapped-30d-poster.png", wrappedFilename("30d", StoryStyle.POSTER))
        assertEquals("sarau-wrapped-resumo-obi.png", wrappedFilename("   ", StoryStyle.OBI))
    }

    @Test
    fun `WrappedFocus exposes expected Portuguese labels`() {
        assertEquals("Tudo", WrappedFocus.ALL.label)
        assertEquals("Álbuns", WrappedFocus.ALBUMS.label)
        assertEquals("Artistas", WrappedFocus.ARTISTS.label)
    }
}
