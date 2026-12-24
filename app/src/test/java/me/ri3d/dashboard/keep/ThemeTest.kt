package me.ri3d.dashboard.keep

import me.ri3d.dashboard.look.Hour
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Palette
import me.ri3d.dashboard.look.rgb
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThemeTest {
    private fun Palette.all() = listOf(sky, ground, text, muted, tile, edge, line, tick, light)

    private fun changed(change: JSONObject.() -> Unit) = JSONObject(Theme("", "Test").asText()).apply(change).toString()

    private fun unfit(text: String) = assertThrows(Theme.Unfit::class.java) { Theme.read(text, "test") }

    @Test
    fun `comes back as it was saved`() {
        val theme = Theme(
            "", "Meine Farben", 3, mapOf(Hour.DAY to Looks.DUSK), mapOf(Tint.BLUE to Looks.MINT), Layout.ROUND, Tint.BLUE,
            mapOf(Slot.APP1 to "MAPS", Slot.RIGHT to "WEATHER"), studio = true,
        )
        val again = Theme.read(theme.asText(), "meine-farben")
        assertEquals("meine-farben", again.id)
        assertEquals("Meine Farben", again.name)
        assertEquals(3, again.version)
        for (hour in Hour.entries) assertEquals(theme.palette(hour).all(), again.palette(hour).all())
        for (tint in Tint.entries) assertEquals(theme.accent(tint).run { listOf(top, low, ink) }, again.accent(tint).run { listOf(top, low, ink) })
        assertEquals(Layout.ROUND, again.layout)
        assertEquals(Tint.BLUE, again.tint)
        assertEquals(theme.slots, again.slots)
        assertTrue(again.studio)
    }

    @Test
    fun `what is missing comes from Horizon`() {
        val theme = Theme.read("""{"odtheme":1,"name":"Small","skies":{"day":{"sky":"#F2D7C2"}}}""", "small")
        assertEquals(rgb(0xF2D7C2), theme.palette(Hour.DAY).sky)
        assertEquals(Looks.DAY.text, theme.palette(Hour.DAY).text)
        assertEquals(Looks.NIGHT.all(), theme.palette(Hour.NIGHT).all())
        assertEquals(Looks.AMBER, theme.accent(Tint.AMBER))
        assertEquals(Layout.ALL, theme.layout)
        assertFalse(theme.studio)
    }

    @Test
    fun `refuses what nobody could read`() {
        // 4.35 to 1 on the sky is just too little, 4.7 is enough.
        unfit(changed { getJSONObject("skies").getJSONObject("day").put("text", "#546565") })
        Theme.read(changed { getJSONObject("skies").getJSONObject("day").put("text", "#4F6060") }, "")
        unfit(changed { getJSONObject("skies").getJSONObject("night").put("ground", "#F0F0F0") })
        unfit(changed { getJSONObject("accents").getJSONObject("amber").put("ink", "#5F3F1F") })
    }

    @Test
    fun `refuses what is no theme`() {
        for (text in listOf("", "{", "[]", "Hello", "{}", """{"odtheme":2,"name":"Later"}""", """{"odtheme":1}""", """{"odtheme":1,"name":"  "}""")) unfit(text)
        unfit(changed { getJSONObject("skies").getJSONObject("day").put("sky", "red") })
        unfit(changed { getJSONObject("skies").getJSONObject("day").put("sky", "#12345") })
        unfit(changed { put("more", "x".repeat(600_000)) })
    }

    @Test
    fun `reads colours with and without transparency`() {
        assertEquals(0xFF102030.toInt(), Theme.color("#102030"))
        assertEquals(0x80102030.toInt(), Theme.color("#80102030"))
    }

    @Test
    fun `cuts names that are too long and leaves out places that do not exist`() {
        val theme = Theme.read(changed { put("name", "n".repeat(200)); put("places", JSONObject().put("p1", "MUSIC").put("p9", "MAPS").put("b", "w".repeat(60))) }, "")
        assertEquals(40, theme.name.length)
        assertEquals(mapOf(Slot.APP2 to "MUSIC"), theme.slots)
    }

    @Test
    fun `the example in the documents can be used`() {
        val theme = Theme.read(File("../docs/theme-format.md").readText().substringAfter("```json").substringBefore("```"), "")
        assertEquals("Sunset", theme.name)
        assertEquals(rgb(0x2B1A12), theme.palette(Hour.DAY).text)
        assertEquals(mapOf(Slot.LEFT to "WEATHER", Slot.GO to "auto", Slot.APP1 to "MAPS", Slot.APP2 to "MUSIC"), theme.slots)
    }

    /** The colours of the design have to pass what is asked of others, and small texts too. */
    @Test
    fun `the built-in colours can be read`() {
        for (one in Hour.entries.map(Looks::palette) + Looks.WARNING) for (behind in listOf(one.sky, one.ground, one.tile)) {
            assertTrue(Theme.contrast(one.text, behind) >= 7)
            assertTrue(Theme.contrast(one.muted, behind) >= 4.5)
        }
        for (one in listOf(Looks.AMBER, Looks.MINT, Looks.BLUE)) for (behind in listOf(one.top, one.low)) assertTrue(Theme.contrast(one.ink, behind) >= 4.5)
    }

    @Test
    fun `measures contrast like the WCAG`() {
        assertEquals(21.0, Theme.contrast(rgb(0x000000), rgb(0xFFFFFF)), .001)
        assertEquals(1.0, Theme.contrast(rgb(0x123456), rgb(0x123456)), 0.0)
        assertEquals(4.54, Theme.contrast(rgb(0x767676), rgb(0xFFFFFF)), .01)
    }
}
