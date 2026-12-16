package org.opendashboard.engine.expr

/** What kind of value a [Cell] holds. */
object Kind {
    /** No value. The cell's status says why. */
    const val NONE = 0
    const val NUMBER = 1
    const val BOOL = 2
    const val TEXT = 3

    /** A moment in local time: milliseconds since 1970-01-01 00:00 on the device's own clock face. */
    const val INSTANT = 4

    /** A list of records, in [Cell.ref] as a [ListValue]. */
    const val LIST = 5

    /** One item with named fields, in [Cell.ref] as a [RecordValue]. */
    const val RECORD = 6

    /** Something expressions pass along but cannot look into, for example an image. */
    const val OPAQUE = 7

    fun name(kind: Int): String = when (kind) {
        NONE -> "no value"
        NUMBER -> "a number"
        BOOL -> "true or false"
        TEXT -> "a text"
        INSTANT -> "a time"
        LIST -> "a list"
        RECORD -> "an item"
        else -> "a value"
    }
}

/**
 * Every value has a status (architecture 5.2). A value is present when the status is [OK] or [STALE].
 * The numbers are ordered so that the larger one wins when two values are combined.
 */
object Status {
    const val OK = 0

    /** The source stopped updating; the last value is still shown. */
    const val STALE = 1
    const val LOADING = 2

    /** The source exists but has no value now. */
    const val UNAVAILABLE = 3

    /** No provider offers this key. */
    const val UNSUPPORTED = 4

    /** A permission is missing. */
    const val DENIED = 5
    const val ERROR = 6

    fun name(status: Int): String = when (status) {
        OK -> "ok"
        STALE -> "stale"
        LOADING -> "loading"
        UNAVAILABLE -> "unavailable"
        UNSUPPORTED -> "unsupported"
        DENIED -> "denied"
        else -> "error"
    }
}

/** What a number measures, which decides how it is shown in the user's units. */
object Quantity {
    const val NONE = 0

    /** Metres per second. */
    const val SPEED = 1

    /** Metres. */
    const val DISTANCE = 2

    /** Degrees Celsius. */
    const val TEMPERATURE = 3

    /** 0 to 1. */
    const val FRACTION = 4

    /** Revolutions per minute. */
    const val ROTATION = 5

    /** Seconds. */
    const val DURATION = 6

    /** Kilopascals. */
    const val PRESSURE = 7
}

/**
 * One value during evaluation. Cells are reused: evaluating an expression writes into cells that already
 * exist and creates no objects, apart from texts it has to build.
 */
class Cell {
    var kind: Int = Kind.NONE
    var status: Int = Status.UNAVAILABLE

    /** The value of a number or a time; 1.0 or 0.0 for true and false. */
    var number: Double = 0.0

    /** The value of a text, list, record or opaque value. */
    var ref: Any? = null

    val isPresent: Boolean get() = kind != Kind.NONE

    val boolean: Boolean get() = number != 0.0

    val text: String get() = ref as String

    fun setNone(status: Int) {
        kind = Kind.NONE
        this.status = status
        number = 0.0
        ref = null
    }

    fun setNumber(value: Double, status: Int = Status.OK) {
        // Infinity and "not a number" must never reach layout or a display list.
        if (value.isNaN() || value.isInfinite()) {
            setNone(Status.ERROR)
            return
        }
        kind = Kind.NUMBER
        this.status = status
        number = value
        ref = null
    }

    fun setBoolean(value: Boolean, status: Int = Status.OK) {
        kind = Kind.BOOL
        this.status = status
        number = if (value) 1.0 else 0.0
        ref = null
    }

    fun setText(value: String, status: Int = Status.OK) {
        kind = Kind.TEXT
        this.status = status
        number = 0.0
        ref = value
    }

    fun setInstant(localMillis: Double, status: Int = Status.OK) {
        if (localMillis.isNaN() || localMillis.isInfinite()) {
            setNone(Status.ERROR)
            return
        }
        kind = Kind.INSTANT
        this.status = status
        number = localMillis
        ref = null
    }

    fun setList(value: ListValue, status: Int = Status.OK) {
        kind = Kind.LIST
        this.status = status
        number = 0.0
        ref = value
    }

    fun setRecord(value: RecordValue, status: Int = Status.OK) {
        kind = Kind.RECORD
        this.status = status
        number = 0.0
        ref = value
    }

    fun setOpaque(value: Any, status: Int = Status.OK) {
        kind = Kind.OPAQUE
        this.status = status
        number = 0.0
        ref = value
    }

    fun set(other: Cell) {
        kind = other.kind
        status = other.status
        number = other.number
        ref = other.ref
    }
}

/** A list-valued data key, for example `vehicle.warnings`. */
interface ListValue {
    val size: Int

    /** Writes item [index] into [into], normally as a record. */
    fun read(index: Int, into: Cell)
}

/** One item of a list, for example a warning with `severity` and `text`. */
interface RecordValue {
    /** Writes the field into [into]; an unknown field gives no value with status "unsupported". */
    fun read(field: String, into: Cell)
}

/**
 * Where an expression's names get their values: data keys, component parameters, state, interaction flags.
 * The engine's scene supplies the real one; tests and screen-class matching supply small ones.
 */
interface Scope {
    /** Writes the current value of [path] into [into]. A name the scope does not know gives "unsupported". */
    fun read(path: PathRef, into: Cell)

    /** What the value of [path] measures, one of [Quantity]. Only data keys have a quantity. */
    fun quantity(path: PathRef): Int = Quantity.NONE
}
