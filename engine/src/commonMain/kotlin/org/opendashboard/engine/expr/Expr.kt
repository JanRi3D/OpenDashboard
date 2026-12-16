package org.opendashboard.engine.expr

/**
 * A parsed expression. Every part remembers where it stood in the expression's text, so that a message
 * about it can point there.
 *
 * [stackNeed] is the number of cells evaluation uses below this part. The evaluator sizes its stack from it
 * once, and then evaluates without creating objects.
 *
 * [treeSize] is the number of parts evaluation visits. Filling in component parameters can put the same part
 * into an expression many times, so this is what limits have to look at, not the length of the text.
 */
sealed class Expr(val offset: Int) {
    abstract val stackNeed: Int

    open val treeSize: Int get() = 1

    protected fun sum(a: Int, b: Int, c: Int = 0): Int {
        // Stops counting far above every limit instead of overflowing.
        val total = 1.0 + a + b + c
        return if (total > MAX_COUNTED) MAX_COUNTED else total.toInt()
    }

    private companion object {
        const val MAX_COUNTED = 1_000_000_000
    }
}

class NumberLit(offset: Int, val value: Double) : Expr(offset) {
    override val stackNeed: Int get() = 1
}

class TextLit(offset: Int, val value: String) : Expr(offset) {
    override val stackNeed: Int get() = 1
}

class BoolLit(offset: Int, val value: Boolean) : Expr(offset) {
    override val stackNeed: Int get() = 1
}

/**
 * A dotted name: a data key (`vehicle.speed`), a component parameter (`props.value`), a state variable
 * (`state.seatPanel`), an interaction flag (`pressed`) or a screen property (`aspect`).
 * What it refers to is decided by the [Scope] it is evaluated in, not by the parser.
 */
class PathRef(offset: Int, val segments: List<String>) : Expr(offset) {
    val text: String = segments.joinToString(".")

    /**
     * Free for the owner of the scope: the scene stores the index of the value here when it compiles a theme,
     * so that reading it later needs no lookup by name. -1 until then.
     */
    var slot: Int = -1

    override val stackNeed: Int get() = 1

    override fun toString(): String = text
}

class Unary(offset: Int, val op: Int, val operand: Expr) : Expr(offset) {
    override val stackNeed: Int = operand.stackNeed
    override val treeSize: Int = sum(operand.treeSize, 0)
}

class Binary(offset: Int, val op: Int, val left: Expr, val right: Expr) : Expr(offset) {
    override val stackNeed: Int = maxOf(left.stackNeed, 1 + right.stackNeed)
    override val treeSize: Int = sum(left.treeSize, right.treeSize)
}

/** `condition ? then : otherwise` */
class Conditional(offset: Int, val condition: Expr, val then: Expr, val otherwise: Expr) : Expr(offset) {
    override val stackNeed: Int = maxOf(condition.stackNeed, then.stackNeed, otherwise.stackNeed)
    override val treeSize: Int = sum(condition.treeSize, then.treeSize, otherwise.treeSize)
}

class Call(offset: Int, val function: Int, val args: List<Expr>, val formatStyle: Int = -1) : Expr(offset) {
    override val stackNeed: Int = run {
        var need = 1
        for (i in args.indices) need = maxOf(need, i + args[i].stackNeed)
        need
    }
    override val treeSize: Int = run {
        var total = 0
        for (arg in args) total = sum(total, arg.treeSize) - 1
        sum(total, 0)
    }
}

/** `target.name`: a field of an item, as in `first(vehicle.warnings).text`. */
class Field(offset: Int, val target: Expr, val name: String) : Expr(offset) {
    override val stackNeed: Int = target.stackNeed
    override val treeSize: Int = sum(target.treeSize, 0)
}

object Op {
    const val NOT = 1
    const val NEGATE = 2
    const val ADD = 3
    const val SUBTRACT = 4
    const val MULTIPLY = 5
    const val DIVIDE = 6
    const val EQUAL = 7
    const val NOT_EQUAL = 8
    const val LESS = 9
    const val LESS_EQUAL = 10
    const val GREATER = 11
    const val GREATER_EQUAL = 12
    const val AND = 13
    const val OR = 14

    /** `a ?? b`: b when a has no value. */
    const val COALESCE = 15

    fun symbol(op: Int): String = when (op) {
        NOT -> "!"
        NEGATE, SUBTRACT -> "-"
        ADD -> "+"
        MULTIPLY -> "*"
        DIVIDE -> "/"
        EQUAL -> "=="
        NOT_EQUAL -> "!="
        LESS -> "<"
        LESS_EQUAL -> "<="
        GREATER -> ">"
        GREATER_EQUAL -> ">="
        AND -> "&&"
        OR -> "||"
        else -> "??"
    }
}

/** The fixed function library (architecture 5.4). Themes cannot define functions. */
object Fn {
    const val FORMAT = 0
    const val ROUND = 1
    const val FLOOR = 2
    const val CEIL = 3
    const val CLAMP = 4
    const val MIN = 5
    const val MAX = 6
    const val MAP_RANGE = 7
    const val UPPER = 8
    const val LOWER = 9
    const val AVAILABLE = 10
    const val STATUS = 11
    const val UNIT = 12
    const val COUNT = 13
    const val FIRST = 14

    /** `contains(text, part)`, without regard to capitals. An empty part is contained in every text. */
    const val CONTAINS = 15

    /**
     * `app('home.shortcut.1')`: the app the user put into this place, as an item with `assigned`, `label`, `icon`
     * and `package`. The name is fixed when the scene is built; the call then becomes the data key `slot.` + name.
     */
    const val APP = 16

    /** The whole hour from 0 to 23 and the whole minute of a time, for the hands of a clock. */
    const val HOUR = 17
    const val MINUTE = 18

    private val NAMES = arrayOf(
        "format", "round", "floor", "ceil", "clamp", "min", "max", "mapRange",
        "upper", "lower", "available", "status", "unit", "count", "first", "contains", "app", "hour", "minute",
    )

    /** Fewest and most arguments; -1 for "any number". */
    private val MIN_ARGS = intArrayOf(2, 1, 1, 1, 3, 2, 2, 5, 1, 1, 1, 1, 1, 1, 1, 2, 1, 1, 1)
    private val MAX_ARGS = intArrayOf(2, 1, 1, 1, 3, -1, -1, 5, 1, 1, 1, 1, 1, 1, 1, 2, 1, 1, 1)

    fun byName(name: String): Int = NAMES.indexOf(name)

    fun name(function: Int): String = NAMES[function]

    fun minArgs(function: Int): Int = MIN_ARGS[function]

    fun maxArgs(function: Int): Int = MAX_ARGS[function]

    /** Functions that ask about a name itself, not about its value, and so need a name as their argument. */
    fun takesName(function: Int): Boolean = function == AVAILABLE || function == STATUS || function == UNIT

    val allNames: List<String> get() = NAMES.asList()
}
