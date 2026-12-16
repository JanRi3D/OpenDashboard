package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import kotlin.test.Test
import kotlin.test.assertEquals

class DataStoreTest {
    /** Every way to write a key has to survive that the key is the one that makes the store grow. */
    @Test
    fun growsWithEveryKindOfValue() {
        val writers = listOf<Pair<Int, (DataStore, String) -> Unit>>(
            Kind.NUMBER to { s, k -> s.setNumber(k, 1.0) },
            Kind.TEXT to { s, k -> s.setText(k, "a") },
            Kind.BOOL to { s, k -> s.setBoolean(k, true) },
            Kind.INSTANT to { s, k -> s.setInstant(k, 5.0) },
            Kind.LIST to { s, k -> s.setList(k, ItemList(emptyList())) },
            Kind.OPAQUE to { s, k -> s.setImage(k, ImageValue(1, 2, 3)) },
            Kind.RECORD to { s, k -> s.setRecord(k, Item(emptyMap())) },
            Kind.NONE to { s, k -> s.setMissing(k, Status.DENIED) },
        )
        for ((kind, write) in writers) {
            val store = DataStore()
            repeat(200) { write(store, "key.$it") }
            assertEquals(200, store.keyCount)
            val cell = Cell()
            repeat(200) {
                store.read("key.$it", cell)
                assertEquals(kind, cell.kind)
            }
        }
        val store = DataStore()
        repeat(200) { assertEquals(Status.UNSUPPORTED, store.statusOf("key.$it")) }
    }

    @Test
    fun aCopyStaysAsItWas() {
        val store = DataStore()
        repeat(50) { store.setNumber("key.$it", it.toDouble(), Quantity.SPEED) }
        store.setMissing("gone", Status.DENIED)
        val copy = store.copy()
        repeat(50) { store.setNumber("key.$it", -1.0) }
        store.setText("new", "a")
        val cell = Cell()
        repeat(50) {
            copy.read("key.$it", cell)
            assertEquals(it.toDouble(), cell.number)
            assertEquals(Quantity.SPEED, copy.quantity(copy.slotOf("key.$it")))
        }
        assertEquals(Status.DENIED, copy.statusOf("gone"))
        assertEquals(Status.UNSUPPORTED, copy.statusOf("new"))
    }
}
