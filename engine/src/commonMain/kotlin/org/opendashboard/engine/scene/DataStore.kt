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

    /** The slot first: a new key can replace [cells] by a larger array. */
    private fun cell(key: String): Cell {
        val slot = slotOf(key)
        return cells[slot]!!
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
        val c = cell(key)
        if (c.kind == Kind.TEXT && c.status == status && c.text == value) return
        c.setText(value, status)
        version++
    }

    fun setBoolean(key: String, value: Boolean, status: Int = Status.OK) {
        val c = cell(key)
        if (c.kind == Kind.BOOL && c.status == status && c.boolean == value) return
        c.setBoolean(value, status)
        version++
    }

    /** A moment as local wall-clock time, in milliseconds since 1 January 1970, 00:00. */
    fun setInstant(key: String, localMillis: Double, status: Int = Status.OK) {
        val c = cell(key)
        if (c.kind == Kind.INSTANT && c.status == status && c.number == localMillis) return
        c.setInstant(localMillis, status)
        version++
    }

    fun setList(key: String, value: ListValue, status: Int = Status.OK) {
        cell(key).setList(value, status)
        version++
    }

    /** A picture the host holds, for example the cover of the music that is playing. */
    fun setImage(key: String, value: ImageValue, status: Int = Status.OK) {
        val c = cell(key)
        if (c.kind == Kind.OPAQUE && c.ref === value && c.status == status) return
        c.setOpaque(value, status)
        version++
    }

    /** One item with named fields, for example the app in a place of the theme. */
    fun setRecord(key: String, value: RecordValue, status: Int = Status.OK) {
        cell(key).setRecord(value, status)
        version++
    }

    /** The values as they are now, for work on another thread. */
    fun copy(): DataStore {
        val out = DataStore()
        for (i in names.indices) {
            val slot = out.slotOf(names[i])
            out.cells[slot]!!.set(cells[i]!!)
            out.quantities[slot] = quantities[i]
        }
        return out
    }

    /** The key's current kind of value, one of [Kind]. */
    fun kindOf(key: String): Int = cell(key).kind

    /** The key's current status, one of [Status]. */
    fun statusOf(key: String): Int = cell(key).status

    /** Writes the current value into [into], for hosts and tests. */
    fun read(key: String, into: Cell) = read(slotOf(key), into)

    /** The key has no value, for the reason [status] gives: loading, unavailable, unsupported, denied, error. */
    fun setMissing(key: String, status: Int) {
        val c = cell(key)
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

/**
 * A picture that does not come from the theme: an app's icon, an album cover. The host gives it a number of its
 * choice and finds the picture again by it when the display list is drawn. Sizes are in pixels.
 */
class ImageValue(val id: Int, val width: Int, val height: Int)

/** One item with named fields. A field holds a text, a number, a boolean, an [ImageValue] or a list. */
class Item(private val fields: Map<String, Any>) : RecordValue {
    /** The field's plain value, for hosts. */
    operator fun get(field: String): Any? = fields[field]

    override fun read(field: String, into: Cell) {
        when (val v = fields[field]) {
            is String -> into.setText(v)
            is Double -> into.setNumber(v)
            is Int -> into.setNumber(v.toDouble())
            is Boolean -> into.setBoolean(v)
            is ImageValue -> into.setOpaque(v)
            is ListValue -> into.setList(v)
            else -> into.setNone(Status.UNSUPPORTED)
        }
    }
}
