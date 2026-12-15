package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.ListValue
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.RecordValue
import org.opendashboard.engine.expr.Status

/**
 * The latest value of every data key (architecture 5.2). The launcher's data hub, the Studio's simulator and
 * tests write into it; scenes read from it.
 *
 * A key nobody has written has no value, with the status "unsupported": no provider offers it. The engine
 * never invents a value.
 */
class DataStore {
    private val index = HashMap<String, Int>()
    private val names = ArrayList<String>()
    private var cells = arrayOfNulls<Cell>(32)
    private var quantities = IntArray(32)

    /** Goes up with every change, so a scene can tell whether anything happened since it last looked. */
    var version: Int = 0
        private set

    val keyCount: Int get() = names.size

    fun keyAt(index: Int): String = names[index]

    /** The position of [key] in the store. A key that is new gets one, without a value. */
    fun slotOf(key: String): Int {
        index[key]?.let { return it }
        val slot = names.size
        if (slot == cells.size) {
            cells = cells.copyOf(slot * 2)
            quantities = quantities.copyOf(slot * 2)
        }
        names.add(key)
        index[key] = slot
        val cell = Cell()
        cell.setNone(Status.UNSUPPORTED)
        cells[slot] = cell
        return slot
    }

    internal fun read(slot: Int, into: Cell) = into.set(cells[slot]!!)

    internal fun quantity(slot: Int): Int = quantities[slot]

    /** [quantity] says what the number measures, one of [Quantity], so that it is shown in the user's unit. */
    fun setNumber(key: String, value: Double, quantity: Int = Quantity.NONE, status: Int = Status.OK) {
        val slot = slotOf(key)
        val c = cells[slot]!!
        if (c.kind == Kind.NUMBER && c.number == value && c.status == status && quantities[slot] == quantity) return
        c.setNumber(value, status)
        quantities[slot] = quantity
        version++
    }

    fun setText(key: String, value: String, status: Int = Status.OK) {
        val c = cells[slotOf(key)]!!
        if (c.kind == Kind.TEXT && c.status == status && c.text == value) return
        c.setText(value, status)
        version++
    }

    fun setBoolean(key: String, value: Boolean, status: Int = Status.OK) {
        val c = cells[slotOf(key)]!!
        if (c.kind == Kind.BOOL && c.status == status && c.boolean == value) return
        c.setBoolean(value, status)
        version++
    }

    /** A moment as local wall-clock time, in milliseconds since 1 January 1970, 00:00. */
    fun setInstant(key: String, localMillis: Double, status: Int = Status.OK) {
        val c = cells[slotOf(key)]!!
        if (c.kind == Kind.INSTANT && c.status == status && c.number == localMillis) return
        c.setInstant(localMillis, status)
        version++
    }

    fun setList(key: String, value: ListValue, status: Int = Status.OK) {
        cells[slotOf(key)]!!.setList(value, status)
        version++
    }

    /** The key has no value, for the reason [status] gives: loading, unavailable, unsupported, denied, error. */
    fun setMissing(key: String, status: Int) {
        val c = cells[slotOf(key)]!!
        if (c.kind == Kind.NONE && c.status == status) return
        c.setNone(if (status <= Status.STALE) Status.UNAVAILABLE else status)
        version++
    }
}

/** A list of items for a list-valued key such as `vehicle.warnings`. */
class ItemList(private val items: List<RecordValue>) : ListValue {
    override val size: Int get() = items.size

    override fun read(index: Int, into: Cell) {
        if (index < 0 || index >= items.size) into.setNone(Status.UNAVAILABLE) else into.setRecord(items[index])
    }
}

/** One item with named fields. A field holds a text, a number or a boolean. */
class Item(private val fields: Map<String, Any>) : RecordValue {
    override fun read(field: String, into: Cell) {
        when (val v = fields[field]) {
            is String -> into.setText(v)
            is Double -> into.setNumber(v)
            is Int -> into.setNumber(v.toDouble())
            is Boolean -> into.setBoolean(v)
            else -> into.setNone(Status.UNSUPPORTED)
        }
    }
}
