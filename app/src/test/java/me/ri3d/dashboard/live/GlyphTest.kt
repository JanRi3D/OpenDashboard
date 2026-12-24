package me.ri3d.dashboard.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlyphTest {
    @Test
    fun `knows an app by its package or by its name`() {
        assertEquals(Glyph.MAPS, Glyph.of("com.google.android.apps.maps", "Maps"))
        assertEquals(Glyph.RADIO, Glyph.of("com.syu.radio", "Radio"))
        assertEquals(Glyph.SETTINGS, Glyph.of("com.maker.setup", " Einstellungen "))
        assertEquals(Glyph.AUDIOBOOKS, Glyph.of("de.verlag", "Hörbücher"))
        // The package counts more than a name that could mean anything.
        assertEquals(Glyph.AUTO, Glyph.of("me.ri3d.openauto", "Radio"))
    }

    @Test
    fun `does not take one app for another`() {
        assertNull(Glyph.of("com.spotify.music", "Spotify"))
        assertNull(Glyph.of("org.radio.garden", "Radio Garden"))
        assertNull(Glyph.of("com.waze", "Waze"))
    }
}
