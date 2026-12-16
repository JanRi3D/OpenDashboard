package org.opendashboard.engine.data

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.readFixture
import org.opendashboard.engine.scene.DataStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DataCatalogTest {
    @Test
    fun everyKeyExistsOnce() {
        val names = DataCatalog.keys.map { it.key }
        assertEquals(names.size, names.toSet().size)
        for (k in DataCatalog.keys) {
            assertTrue(Regex("[a-z]+(\\.[a-z][a-zA-Z]*)+").matches(k.key), k.key)
            assertTrue(k.min < k.max && k.interval > 0 && k.lifetime > k.interval, k.key)
            assertEquals(k, DataCatalog.find(k.key))
        }
        assertEquals(0.0, DataCatalog.find("vehicle.fuel.level")!!.min)
        assertEquals(1.0, DataCatalog.find("vehicle.fuel.level")!!.max)
    }

    /** What is invented has to be something a car could say, or the Studio promises too much. */
    @Test
    fun inventedValuesKeepToTheCatalogue() {
        val cell = Cell()
        for (scenario in SampleData.scenarios) {
            val store = DataStore()
            for (second in 0..120) {
                SampleData.write(store, scenario.id, second.toDouble())
                for (k in DataCatalog.keys.filter { it.key.startsWith("vehicle.") }) {
                    store.read(k.key, cell)
                    if (cell.status == Status.UNAVAILABLE) continue
                    assertEquals(k.kind, cell.kind, "${scenario.id}: ${k.key}")
                    if (k.kind == Kind.NUMBER) assertTrue(cell.number in k.min..k.max, "${scenario.id}: ${k.key} is ${cell.number}")
                }
            }
            SampleData.write(store, null, 0.0)
            for (k in DataCatalog.keys) if (k.key.startsWith("vehicle.")) assertEquals(Status.UNSUPPORTED, store.statusOf(k.key), k.key)
        }
    }

    /** The table for people who write a car data app. */
    @Test
    fun theTableInTheSpecificationIsTheCatalogue() {
        val units = mapOf(
            Quantity.SPEED to "metres per second", Quantity.DISTANCE to "metres", Quantity.TEMPERATURE to "°C", Quantity.FRACTION to "0 to 1",
            Quantity.ROTATION to "per minute", Quantity.PRESSURE to "kPa",
        )
        val table = StringBuilder()
        for (k in DataCatalog.keys.filter { it.key.startsWith("vehicle.") }) {
            val type = when (k.kind) {
                Kind.NUMBER -> "number" + (units[k.quantity]?.let { ", $it" } ?: "")
                Kind.BOOL -> "true or false"
                Kind.LIST -> "list"
                else -> "text"
            }
            val range = if (k.kind != Kind.NUMBER || k.quantity == Quantity.FRACTION) "" else "${whole(k.min)} to ${whole(k.max)}"
            table.append("| `${k.key}` | ${k.label} | $type | $range | ${k.lifetime / 1000} s | ${if (k.vss.isEmpty()) "" else "`${k.vss}`"} |\n")
        }
        val written = readFixture("../format/data-keys.md").decodeToString().replace("\r\n", "\n")
        val begin = written.indexOf("|---|")
        val from = written.indexOf('\n', begin) + 1
        val to = written.indexOf("\n\n", from) + 1
        assertTrue(begin > 0 && to > from)
        if (written.substring(from, to) != table.toString()) {
            println(table)
            throw AssertionError("spec/format/data-keys.md does not match the catalogue; the right table is in the output of this test")
        }
    }

    private fun whole(v: Double): String = v.toLong().toString()
}
