package me.ri3d.opendashboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    @Test
    fun everythingComesBack() {
        val p = Profile()
        p.mode = "night"
        p.clock24 = false
        p.miles = true
        p.fahrenheit = true
        p.language = "de"
        p.reduceMotion = true
        p.fullscreen = false
        p.demo = "city"
        p.places["home.1"] = "org.example.maps"
        p.favorites.add("org.example.music")
        p.forTheme("a").day = "paper"
        p.forTheme("a").options["accent"] = "mint"
        p.forTheme("a").slots["home.topLeft"] = "speed"
        p.forTheme("a").slots["home.topRight"] = ""
        val q = Profile.parse(p.toJson())
        assertEquals(p.toJson(), q.toJson())
        assertEquals("", q.forTheme("a").slots["home.topRight"])
        assertNull(q.forTheme("a").night)
        assertEquals(listOf("org.example.music"), q.favorites)
    }

    @Test
    fun unknownAndMissingValuesKeepTheirDefaults() {
        val p = Profile.parse("""{"mode": "dawn", "language": "xx", "clock24": "maybe", "themes": {"a": 5}, "places": [], "new": 1}""")
        assertEquals("auto", p.mode)
        assertEquals("auto", p.language)
        assertTrue(p.clock24)
        assertTrue(p.places.isEmpty())
    }
}
