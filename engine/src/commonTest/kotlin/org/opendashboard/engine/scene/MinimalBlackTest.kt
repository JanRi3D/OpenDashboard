package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.layout.TextBlock
import org.opendashboard.engine.layout.TextLayouter
import org.opendashboard.engine.layout.TextStyle
import org.opendashboard.engine.minimalBlack
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.TokenTable
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The example theme of the format description, from its files to drawing operations. */
class MinimalBlackTest {
    private val diagnostics = Diagnostics()
    private val theme: Theme = ThemeValidator.load(minimalBlack(), diagnostics) ?: error(diagnostics.items.joinToString("\n"))
    private val data = DataStore()
    private val state = UiState(theme)
    private val tokens = TokenTable(theme).also { it.select(null, true, emptyMap()) }
    private val formats = Formats()
    private val done = ArrayList<String>()
    private val host = object : ActionHost {
        override fun perform(action: Action) {
            done.add(action.name + " " + (action.text("page") ?: action.text("key") ?: ""))
        }
    }

    /** Tuesday, 15 December 2026, 12:47 local time. */
    private val moment = 1797338820000.0

    private fun scene(page: String = "home", width: Double = 1920.0, height: Double = 720.0): Scene {
        val d = Diagnostics()
        val scene = Scene.build(theme, page, theme.matchScreen(width, height)!!, data, state, tokens, formats, d)
        assertEquals(emptyList(), d.items.map { it.toString() })
        return scene!!
    }

    private fun fill() {
        data.setInstant("system.time", moment)
        data.setNumber("vehicle.speed", 20.0, Quantity.SPEED)
        data.setNumber("vehicle.fuel.level", 0.64, Quantity.FRACTION)
        data.setNumber("vehicle.temperature.outside", 4.0, Quantity.TEMPERATURE)
        data.setList("vehicle.warnings", ItemList(emptyList()))
    }

    private fun Scene.node(id: String): SceneNode = find(id) ?: error("no node '$id'")

    private fun near(expected: Double, actual: Double, what: String) =
        assertTrue(abs(expected - actual) < 1e-9, "$what: expected $expected but was $actual")

    private fun box(n: SceneNode, left: Double, top: Double, width: Double, height: Double) {
        near(left, n.left, "${n.id} left")
        near(top, n.top, "${n.id} top")
        near(width, n.width, "${n.id} width")
        near(height, n.height, "${n.id} height")
    }

    private fun measure(text: String, style: String): Double {
        val s = theme.styles[style]!!
        val block = TextBlock()
        TextLayouter().layout(text, TextStyle(theme.fonts[theme.fontIndex(s.family, s.weight)].file, s.size, s.lineHeight, s.tracking, s.tabularDigits, s.case), TextLayouter.UNBOUNDED, 1, true, block)
        return block.width
    }

    @Test
    fun loadsWithoutFindings() {
        assertEquals(emptyList(), diagnostics.items.map { it.toString() })
        assertEquals("org.opendashboard.fixture.minimal-black", theme.id)
        assertEquals("home", theme.startPage)
        assertEquals(listOf("dock", "reading", "shortcut"), theme.componentMap.keys.sorted())
    }

    @Test
    fun placesEverythingOnTheHeadUnitsScreen() {
        fill()
        val s = scene()
        assertEquals("ultrawide", s.match.screen.id)
        s.update()
        box(s.node("shell"), 0.0, 0.0, 1920.0, 720.0)
        box(s.node("page"), 0.0, 0.0, 1920.0, 608.0)
        box(s.node("home.root"), 0.0, 0.0, 1920.0, 608.0)
        box(s.node("dock/root"), 0.0, 608.0, 1920.0, 112.0)

        // Clock: three lines, 6 apart, inside the page's padding.
        assertEquals("12:47", s.node("clock.time").text)
        assertEquals("Tuesday", s.node("clock.day").text)
        assertEquals("15 December", s.node("clock.date").text)
        box(s.node("clock.time"), 56.0, 32.0, measure("12:47", "display"), 128.0)
        box(s.node("clock.day"), 56.0, 166.0, measure("Tuesday", "title"), 44 * 1.15)
        near(166.0 + 44 * 1.15 + 6.0, s.node("clock.date").top, "date top")

        // Readings: along the bottom edge of the padding, the bar as wide as the module.
        val speed = s.node("reading.speed")
        assertEquals("72", s.node("reading.speed/value").text)
        assertEquals("km/h", s.node("reading.speed/unit").text)
        near(580.0, speed.top + speed.height, "speed bottom")
        near(56.0, speed.left, "speed left")
        near(210.0, s.node("reading.speed/bar").width, "bar width")
        near(2.0, s.node("reading.speed/bar").height, "bar height")
        near(56.0 + 210.0 + 64.0, s.node("reading.fuel").left, "fuel left")
        assertEquals("64", s.node("reading.fuel/value").text)

        // The unit stands on the same baseline as the value.
        val value = s.node("reading.speed/value")
        val unit = s.node("reading.speed/unit")
        near(value.top + value.baseline, unit.top + unit.baseline, "baseline")

        // Shortcuts: three equal columns, the fourth in a second row.
        val cell = (420.0 - 2 * 28.0) / 3
        near(1920.0 - 56.0 - 420.0, s.node("shortcut.seats").left, "first column")
        near(1444.0 + cell + 28.0, s.node("shortcut.wheelHeat").left, "second column")
        near(1444.0 + 2 * (cell + 28.0), s.node("shortcut.vehicle").left, "third column")
        near(1444.0, s.node("shortcut.lock").left, "fourth left")
        val first = s.node("shortcut.seats")
        near(first.top + first.height + 24.0, s.node("shortcut.lock").top, "second row")
        near(580.0, s.node("shortcut.lock").top + s.node("shortcut.lock").height, "grid bottom")
        near(first.left + (cell - 88.0) / 2, s.node("shortcut.seats/disc").left, "disc centred")
        near(88.0, s.node("shortcut.seats/disc").width, "disc")
    }

    @Test
    fun usesTheVariantOnAnOrdinaryScreen() {
        fill()
        val s = scene(width = 1280.0, height = 800.0)
        assertEquals("wide", s.match.screen.id)
        near(1.0, s.match.scale, "scale")
        near(800.0, s.match.height, "height")
        s.update()
        near(1280.0 - 56.0 - 280.0, s.node("shortcut.seats").left, "first column")
        near(s.node("shortcut.seats").left, s.node("shortcut.vehicle").left, "third goes to the second row")
        box(s.node("page"), 0.0, 0.0, 1280.0, 688.0)
    }

    @Test
    fun showsDashesInsteadOfInventedValues() {
        val s = scene()
        s.update()
        assertEquals("—", s.node("clock.time").text)
        assertEquals("—", s.node("reading.speed/value").text)
        assertEquals("—", s.node("dock/outside").text)
        assertFalse(s.node("warning").isShown)
        assertEquals(0.0, s.node("reading.fuel/bar").curValue)

        data.setMissing("vehicle.speed", Status.DENIED)
        s.update()
        assertEquals("—", s.node("reading.speed/value").text)
    }

    @Test
    fun warningPillAppearsWithAWarning() {
        fill()
        val s = scene()
        s.update()
        assertFalse(s.node("warning").isShown)
        data.setList("vehicle.warnings", ItemList(listOf(Item(mapOf("text" to "Tyre pressure low", "severity" to "warn")))))
        s.update()
        assertTrue(s.node("warning").isShown)
        assertEquals("Tyre pressure low", s.node("warning.text").text)
        val w = 24.0 + 12.0 + 14.0 + measure("Tyre pressure low", "body") + 28.0
        box(s.node("warning"), 56.0 + (1808.0 - w) / 2, 36.0, w, 64.0)
        near(36.0 + 26.0, s.node("warning.dot").top, "dot centred")
    }

    @Test
    fun rulesFollowTheData() {
        fill()
        val s = scene()
        s.update()
        assertEquals(0xFFFFFFFF.toInt(), s.node("reading.fuel/value").curColor)
        data.setNumber("vehicle.fuel.level", 0.1, Quantity.FRACTION)
        s.update()
        assertEquals(0xFFFFB224.toInt(), s.node("reading.fuel/value").curColor)
        assertEquals(0xFFFFB224.toInt(), s.node("reading.fuel/bar").curFill)
        // Not the other reading, whose condition nobody filled in.
        assertEquals(0xFFFFFFFF.toInt(), s.node("reading.speed/value").curColor)
    }

    @Test
    fun paletteAndOptionsChangeColoursWithoutANewScene() {
        fill()
        val s = scene()
        s.update()
        assertEquals(0xFF000000.toInt(), s.node("shell").curFill)
        tokens.select("paper", false, mapOf("accent" to "mint"))
        assertFalse(s.needsRebuild)
        state.setText("seatPanel", "driver")
        s.update()
        assertEquals(0xFFF3F1EC.toInt(), s.node("shell").curFill)
        assertEquals(0xFF0B7A5C.toInt(), s.node("shortcut.seats/disc").curFill)
        // A text without a colour is black on a light palette.
        assertEquals(0xFF000000.toInt(), s.node("shortcut.seats/label").curColor)

        tokens.select("paper", false, mapOf("buttons" to "large"))
        assertTrue(s.needsRebuild)
        val larger = scene()
        larger.update()
        near(104.0, larger.node("shortcut.seats/disc").width, "disc")
    }

    @Test
    fun tapsReachTheRightNode() {
        fill()
        val s = scene()
        s.update()
        val seats = s.node("shortcut.seats")
        val hit = assertNotNull(s.hitTest(seats.left + 50.0, seats.top + 50.0))
        assertEquals("shortcut.seats", hit.id)

        // The finger goes down: everything inside the shortcut counts as pressed, its neighbour does not.
        s.setPressed(hit)
        s.update()
        assertEquals(0.6, s.node("shortcut.seats/disc").curOpacity)
        assertEquals(0xFFA0A0A0.toInt(), s.node("shortcut.seats/label").curColor)
        assertEquals(1.0, s.node("shortcut.lock/disc").curOpacity)
        s.setPressed(null)

        assertTrue(s.tap(hit, host))
        assertEquals("driver", state.text("seatPanel"))
        s.update()
        assertEquals(0xFFFFFFFF.toInt(), s.node("shortcut.seats/disc").curFill)
        s.tap(hit, host)
        assertEquals("none", state.text("seatPanel"))
        assertEquals(emptyList(), done)

        s.tap(s.node("shortcut.vehicle"), host)
        s.tap(s.node("shortcut.lock"), host)
        assertEquals(listOf("nav.open vehicle", "command vehicle.lock.toggle"), done)

        // The hidden warning pill cannot be hit; the empty middle of the page has nothing to hit.
        assertEquals(null, s.hitTest(960.0, 60.0))
        assertEquals("dock/apps", s.hitTest(1920.0 - 60.0, 664.0)?.id)
    }

    @Test
    fun onlyTheLayerThatChangedIsMarked() {
        fill()
        val s = scene()
        val first = s.update()
        assertEquals(
            listOf("shell", "page", "home.root", "home.topLeft", "warning", "home.bottomLeft", "shortcuts", "dock"),
            first.layers.map { it.id },
        )
        assertEquals(emptyList(), s.update().layers.filter { it.changed }.map { it.id })
        data.setInstant("system.time", moment + 60_000.0)
        assertEquals(listOf("home.topLeft"), s.update().layers.filter { it.changed }.map { it.id })
        data.setNumber("vehicle.speed", 20.1, Quantity.SPEED)
        assertEquals(emptyList(), s.update().layers.filter { it.changed }.map { it.id }) // still shows 72
        data.setNumber("vehicle.speed", 25.0, Quantity.SPEED)
        assertEquals(listOf("home.bottomLeft"), s.update().layers.filter { it.changed }.map { it.id })
    }

    @Test
    fun namesTheDataItNeeds() {
        assertEquals(
            listOf(
                "system.time", "vehicle.climate.wheelHeat", "vehicle.fuel.level", "vehicle.speed",
                "vehicle.temperature.outside", "vehicle.warnings",
            ),
            scene().usedKeys.sorted(),
        )
    }

    @Test
    fun growFillsWhatIsLeft() {
        val s = scene("vehicle")
        s.update()
        val title = s.node("vehicle.title")
        near(1920.0 - 112.0, title.width, "stretched title")
        box(s.node("vehicle.range"), 56.0, 32.0 + title.height + 16.0, 1808.0, 608.0 - 64.0 - title.height - 16.0)
        assertEquals("No range", s.node("vehicle.range.value").text)
        data.setNumber("vehicle.range", 420_000.0, Quantity.DISTANCE)
        s.update()
        assertEquals("420 km", s.node("vehicle.range.value").text)
        val v = s.node("vehicle.range.value")
        near(960.0, v.left + v.width / 2, "centred")
    }
}
