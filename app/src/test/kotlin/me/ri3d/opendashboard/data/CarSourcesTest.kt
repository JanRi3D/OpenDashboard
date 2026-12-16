package me.ri3d.opendashboard.data

import me.ri3d.opendashboard.provider.Kinds
import me.ri3d.opendashboard.provider.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.opendashboard.engine.data.DataCatalog
import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import java.io.File

class CarSourcesTest {
    private val store = DataStore()
    private val sources = CarSources(store)

    private fun source(id: String, vararg keys: String) =
        CarSources.Source(id, ProviderDescription.parse("""{"interface": 1, "id": "$id", "keys": [${keys.joinToString { "\"$it\"" }}]}"""))

    private fun number(v: Double, at: Long) = RawValue(Kinds.NUMBER, v, null, at)

    private fun CarSources.Source.says(key: String, value: RawValue, now: Long) = sources.receive(this, mapOf(key to value), now)

    /** What a theme would read: a number, or the name of the status. */
    private fun shown(key: String): String {
        val c = Cell()
        store.read(key, c)
        return if (c.status > Status.STALE) Status.name(c.status) else (if (c.kind == Kind.TEXT) c.text else c.number.toString()) + if (c.status == Status.STALE) " old" else ""
    }

    @Test
    fun aValueAgesAndDisappears() {
        val bus = source("bus", "vehicle.speed")
        sources.use(listOf(bus), 0)
        assertEquals("loading", shown("vehicle.speed"))
        bus.says("vehicle.speed", number(10.0, 1_000), 1_000)
        assertEquals(3_001, sources.write(1_000))
        assertEquals("10.0", shown("vehicle.speed"))
        assertEquals(11_001, sources.write(3_001))
        assertEquals("10.0 old", shown("vehicle.speed"))
        assertEquals(Long.MAX_VALUE, sources.write(11_001))
        assertEquals("unavailable", shown("vehicle.speed"))
        // A head unit that slept: the clock went on, so nothing from before is taken for true.
        bus.says("vehicle.speed", number(20.0, 12_000), 12_000)
        sources.write(90_000_000)
        assertEquals("unavailable", shown("vehicle.speed"))
    }

    @Test
    fun theFirstSourceWithAGoodValueWins() {
        val bus = source("bus", "vehicle.speed", "vehicle.rpm")
        val gps = source("gps", "vehicle.speed")
        sources.use(listOf(bus, gps), 0)
        gps.says("vehicle.speed", number(11.0, 0), 0)
        sources.write(0)
        assertEquals("11.0", shown("vehicle.speed"))
        bus.says("vehicle.speed", number(10.0, 100), 100)
        sources.write(100)
        assertEquals("10.0", shown("vehicle.speed"))
        // The bus goes quiet, the position is still known.
        gps.says("vehicle.speed", number(12.0, 2_500), 2_500)
        sources.write(2_500)
        assertEquals("12.0", shown("vehicle.speed"))
        // Both old: the user's order counts again.
        sources.write(6_000)
        assertEquals("10.0 old", shown("vehicle.speed"))
        sources.use(listOf(gps, bus), 6_000)
        assertEquals("12.0 old", shown("vehicle.speed"))
    }

    @Test
    fun aSourceThatIsGoneIsOldAtOnce() {
        val bus = source("bus", "vehicle.speed", "vehicle.rpm")
        sources.use(listOf(bus), 0)
        bus.says("vehicle.speed", number(10.0, 0), 0)
        sources.lost(bus)
        sources.write(10)
        assertEquals("10.0 old", shown("vehicle.speed"))
        assertEquals("unavailable", shown("vehicle.rpm"))
        bus.says("vehicle.speed", number(10.0, 20), 20)
        sources.write(20)
        assertEquals("10.0", shown("vehicle.speed"))
    }

    @Test
    fun nothingWrongReachesATheme() {
        val bus = source("bus", "vehicle.speed", "vehicle.gear", "vehicle.locked", "vehicle.warnings", "vehicle.fuel.level")
        sources.use(listOf(bus), 0)
        for ((key, raw) in listOf(
            "vehicle.speed" to number(1_000.0, 0), "vehicle.speed" to number(-1.0, 0), "vehicle.speed" to number(Double.NaN, 0),
            "vehicle.speed" to RawValue(Kinds.TEXT, 0.0, "fast", 0), "vehicle.fuel.level" to number(62.0, 0), "vehicle.gear" to number(1.0, 0),
            "vehicle.gear" to RawValue(Kinds.TEXT, 0.0, null, 0), "vehicle.locked" to number(1.0, 0), "vehicle.warnings" to RawValue(Kinds.LIST, 0.0, "[{", 0),
            "vehicle.warnings" to RawValue(Kinds.LIST, 0.0, "[1]", 0), "vehicle.speed" to RawValue(77, 3.0, null, 0), "vehicle.speed" to RawValue(Kinds.NONE, 99.0, null, 0),
        )) {
            bus.says(key, raw, 0)
            sources.write(0)
            assertEquals("$key ${raw.kind} ${raw.number} ${raw.text}", "error", shown(key))
        }
        bus.says("vehicle.gear", RawValue(Kinds.TEXT, 0.0, "  D\n\u202E" + "x".repeat(500), 0), 0)
        sources.write(0)
        assertEquals("D" + "x".repeat(199), shown("vehicle.gear"))
        // A value from the future would otherwise never grow old.
        bus.says("vehicle.speed", number(5.0, 1_000_000), 100)
        sources.write(5_000)
        assertEquals("5.0 old", shown("vehicle.speed"))
    }

    @Test
    fun theReasonForNoValueIsKept() {
        val bus = source("bus", "vehicle.speed")
        val gps = source("gps", "vehicle.speed")
        sources.use(listOf(bus, gps), 0)
        bus.says("vehicle.speed", RawValue(Kinds.NONE, Reason.UNSUPPORTED.toDouble(), null, 0), 0)
        gps.says("vehicle.speed", RawValue(Kinds.NONE, Reason.DENIED.toDouble(), null, 0), 0)
        sources.write(0)
        assertEquals("unsupported", shown("vehicle.speed"))
        sources.use(listOf(gps), 0)
        assertEquals("denied", shown("vehicle.speed"))
        sources.use(emptyList(), 0)
        assertEquals("unsupported", shown("vehicle.speed"))
    }

    @Test
    fun warningsAreCutToWhatCanBeShown() {
        val bus = source("bus", "vehicle.warnings")
        sources.use(listOf(bus), 0)
        bus.says("vehicle.warnings", RawValue(Kinds.LIST, 0.0, "[" + List(50) { """{"text": "W$it", "severity": "${if (it == 7) "crit" else "loud"}"}""" }.joinToString() + "]", 0), 0)
        sources.write(0)
        val c = Cell()
        store.read("vehicle.warnings", c)
        val list = c.ref as ItemList
        assertEquals(20, list.size)
        list.read(0, c)
        assertEquals("crit", (c.ref as Item)["severity"])
        list.read(1, c)
        assertEquals("warn", (c.ref as Item)["severity"])
    }

    @Test
    fun inventedAndRealValuesDoNotMix() {
        val bus = source("bus", "vehicle.speed")
        sources.use(listOf(bus), 0)
        sources.silent = true
        store.setNumber("vehicle.speed", 1.0)
        bus.says("vehicle.speed", number(10.0, 0), 0)
        sources.write(0)
        assertEquals("1.0", shown("vehicle.speed"))
    }

    @Test
    fun aDescriptionOffersOnlyWhatItMay() {
        val d = ProviderDescription.parse(
            """{"interface": 1, "id": "bus", "keys": ["vehicle.speed", {"key": "ext.bus.boost", "label": {"en": "Boost", "de": "Ladedruck"}, "quantity": "pressure", "min": 0, "max": 300},
                {"key": "ext.bus.ac.mode", "type": "text"}], "commands": ["vehicle.climate.fan.set", {"key": "ext.bus.horn"}]}""",
        )
        assertEquals(listOf("vehicle.speed", "ext.bus.boost", "ext.bus.ac.mode"), d.keys.keys.toList())
        assertEquals("Boost" to "Ladedruck", d.keys.getValue("ext.bus.boost").label)
        assertEquals(300.0, d.keys.getValue("ext.bus.boost").max, 0.0)
        assertEquals(Kind.NONE, d.commands.getValue("ext.bus.horn").kind)
        assertEquals(1.0, d.commands.getValue("vehicle.climate.fan.set").max, 0.0)
        assertNull(d.keys["media.title"])
        for (wrong in listOf(
            "", "[]", "{}", """{"interface": 2, "id": "bus", "keys": ["vehicle.speed"]}""", """{"interface": 1, "id": "Bus!", "keys": ["vehicle.speed"]}""",
            """{"interface": 1, "id": "bus"}""", """{"interface": 1, "id": "bus", "keys": ["vehicle.wings"]}""", """{"interface": 1, "id": "bus", "keys": ["media.title"]}""",
            """{"interface": 1, "id": "bus", "keys": ["vehicle.speed", "vehicle.speed"]}""", """{"interface": 1, "id": "bus", "keys": [{"key": "vehicle.speed"}]}""",
            """{"interface": 1, "id": "bus", "keys": [{"key": "ext.other.boost"}]}""", """{"interface": 1, "id": "bus", "keys": [{"key": "ext.bus.a b"}]}""",
            """{"interface": 1, "id": "bus", "keys": [{"key": "ext.bus.a", "type": "list"}]}""", """{"interface": 1, "id": "bus", "keys": [{"key": "ext.bus.a", "quantity": "taste"}]}""",
            """{"interface": 1, "id": "bus", "keys": [7]}""", """{"interface": 1, "id": "bus", "commands": ["vehicle.gear.set"]}""", """{"interface": 1, "id": "bus", "commands": ["vehicle.speed"]}""",
            """{"interface": 1, "id": "bus", "keys": [${List(1_001) { "{\"key\": \"ext.bus.a$it\"}" }.joinToString()}]}""",
        )) {
            val refused = try {
                ProviderDescription.parse(wrong)
                false
            } catch (_: IllegalArgumentException) {
                true
            }
            assertEquals(wrong.take(120), true, refused)
        }
    }

    @Test
    fun nestingWithoutEndIsAMistakeLikeAnyOther() {
        val deep = "[".repeat(100_000)
        for (text in listOf("""{"interface": 1, "id": "bus", "keys": $deep""", deep)) {
            val refused = try {
                ProviderDescription.parse(text)
                false
            } catch (_: IllegalArgumentException) {
                true
            }
            assertEquals(true, refused)
        }
        val bus = source("bus", "vehicle.warnings")
        sources.use(listOf(bus), 0)
        bus.says("vehicle.warnings", RawValue(Kinds.LIST, 0.0, deep, 0), 0)
        sources.write(0)
        assertEquals("error", shown("vehicle.warnings"))
    }

    @Test
    fun aThemeLearnsWhatCanBeSet() {
        val bus = CarSources.Source("bus", ProviderDescription.parse("""{"interface": 1, "id": "bus", "keys": ["vehicle.climate.fan"], "commands": ["vehicle.climate.fan.set"]}"""))
        assertNotEquals("1.0", shown("vehicle.climate.fan.set"))
        sources.use(listOf(bus), 0)
        assertEquals("1.0", shown("vehicle.climate.fan.set"))
        bus.says("vehicle.climate.fan", number(0.4, 0), 0)
        sources.write(0)
        sources.refused(bus, 0)
        assertEquals("unavailable", shown("vehicle.climate.fan"))
        assertNotEquals("1.0", shown("vehicle.climate.fan.set"))
        sources.linked(bus, 0)
        assertEquals("1.0", shown("vehicle.climate.fan.set"))
        sources.use(emptyList(), 0)
        assertNotEquals("1.0", shown("vehicle.climate.fan.set"))
    }

    /** The apps that come with the launcher describe themselves with files; those must be ones it accepts. */
    @Test
    fun theAppsOfThisRepositoryAreUnderstood() {
        fun read(file: String) = ProviderDescription.parse(File("../integrations/$file").readText())
        val demo = read("demo-provider/src/main/res/raw/provider.json")
        assertEquals(true, demo.simulated)
        assertEquals(true, "vehicle.climate.fan.set" in demo.commands)
        val obd = read("obd/src/main/res/raw/obd.json")
        assertEquals(false, obd.simulated)
        // It only reads.
        assertEquals(0, obd.commands.size)
        assertEquals(setOf("vehicle.speed", "ext.gps.altitude", "ext.gps.direction"), read("obd/src/main/res/raw/gps.json").keys.keys)
    }

    @Test
    fun valuesAreWrittenInTheUsersWay() {
        var language = "en"
        val formats = Formats()
        val text = CarText(formats) { language }
        val offers = ProviderDescription.parse(
            """{"interface": 1, "id": "bus", "keys": ["vehicle.speed", "vehicle.temperature.inside", "vehicle.gear", "vehicle.doors.open", {"key": "ext.bus.ratio"}]}""",
        ).keys
        fun shown(key: String, number: Double, words: String = "", status: Int = Status.OK) =
            offers.getValue(key).let { text.value(status, it, Reading(status, it.kind, number, words, null, 0)) }
        assertEquals("72 km/h", shown("vehicle.speed", 20.0))
        assertEquals("72 km/h (old)", shown("vehicle.speed", 20.0, status = Status.STALE))
        assertEquals("21.5 °C", shown("vehicle.temperature.inside", 21.5))
        assertEquals("R", shown("vehicle.gear", 0.0, "R"))
        assertEquals("3.14", shown("ext.bus.ratio", 3.14159))
        assertEquals("Not in this car", shown("vehicle.speed", 0.0, status = Status.UNSUPPORTED))
        language = "de"
        assertEquals("Ja", shown("vehicle.doors.open", 1.0))
        assertEquals("Nicht in diesem Auto", shown("vehicle.speed", 0.0, status = Status.UNSUPPORTED))
    }

    @Test
    fun theUsersDecisionsSurviveOnDisk() {
        val s = CarSettings()
        s.picked.addAll(listOf("vehicle.oil.temperature", "ext.bus.boost"))
        s.connect("a/.A", "key1")
        s.connect("b/.B", "key2")
        s.prefer("b/.B")
        s.approve("theme.odtheme", "a/.A")
        val back = CarSettings.parse(s.toJson())
        assertEquals(listOf("b/.B", "a/.A"), back.sources.map { it.id })
        assertEquals("key2", back.sources[0].signer)
        assertEquals(listOf("vehicle.oil.temperature", "ext.bus.boost"), back.picked.toList())
        assertEquals(true, back.approves("theme.odtheme", "a/.A"))
        assertEquals(false, back.approves("theme.odtheme", "b/.B"))
        assertEquals(false, back.approves("other.odtheme", "a/.A"))
        // The same app again keeps what it was trusted with; somebody else's under its name does not.
        back.connect("a/.A", "key1")
        assertEquals(true, back.approves("theme.odtheme", "a/.A"))
        back.connect("a/.A", "another key")
        assertEquals(false, back.approves("theme.odtheme", "a/.A"))
        back.connect("a/.A", "key1")
        assertEquals(false, back.approves("theme.odtheme", "a/.A"))
        back.approve("theme.odtheme", "a/.A")
        // Connected once more, it starts without any rights.
        back.disconnect("a/.A")
        back.connect("a/.A", "key1")
        assertEquals(false, back.approves("theme.odtheme", "a/.A"))
    }

    @Test
    fun everyValueHasAGermanName() {
        for (k in DataCatalog.keys.filter { it.key.startsWith("vehicle.") }) assertNotEquals(k.key, "", CarWords.german(k.key, ""))
    }
}
