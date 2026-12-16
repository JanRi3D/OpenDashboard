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
        p.theme = "a"
        p.weather = Profile.Spot("Hamburg, Deutschland", 53.55, -9.99)
        p.folders["1"] = Profile.Folder("Reise", arrayListOf("org.example.maps"))
        p.put("home.2", "folder:1")
        p.shortcuts["2"] = Profile.Shortcut("Home", "intent:#Intent;end", "0123456789abcdef0123456789abcdef.png")
        p.put("home.3", "shortcut:2")
        p.looks["org.example.maps"] = Profile.Look("Karten", null)
        val q = Profile.parse(p.toJson())
        assertEquals(p.toJson(), q.toJson())
        assertEquals("", q.forTheme("a").slots["home.topRight"])
        assertEquals("Reise", q.folders["1"]!!.label)
        assertEquals(-9.99, q.weather!!.longitude, 0.0)
        assertEquals(setOf("0123456789abcdef0123456789abcdef.png"), q.pictures)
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

    @Test
    fun whatIsNowhereIsDropped() {
        val p = Profile()
        p.folders["1"] = Profile.Folder("A")
        p.put("home.1", "folder:1")
        p.shortcuts[p.free(p.shortcuts)] = Profile.Shortcut("B", "x", null)
        p.put("home.2", "shortcut:1")
        assertEquals("2", p.free(p.folders))
        p.put("home.1", "org.example.maps")
        assertTrue(p.folders.isEmpty())
        assertEquals(1, p.shortcuts.size)
        p.put("home.2", null)
        assertTrue(p.shortcuts.isEmpty())
    }

    @Test
    fun namesOfPicturesLeadNowhereElse() {
        val p = Profile.parse("""{"version":1,"looks":{"a":{"icon":"../start.json"},"b":{"label":"B","icon":"0123456789abcdef0123456789abcdef.png"}},"weather":{"name":"x","latitude":120,"longitude":0}}""")
        assertNull(p.looks["a"]!!.icon)
        assertEquals("B", p.looks["b"]!!.label)
        assertEquals(1, p.pictures.size)
        assertNull(p.weather)
    }
}
