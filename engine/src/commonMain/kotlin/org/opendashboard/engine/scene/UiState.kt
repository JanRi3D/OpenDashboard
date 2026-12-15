package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.theme.Theme

/**
 * The current values of a theme's state variables (theme format 4): which panel is open, which tab is
 * selected. It belongs to the running theme, not to one page, so it survives going to another page and back.
 */
class UiState(private val theme: Theme) {
    private val cells = Array(theme.states.size) { Cell() }

    /** Goes up with every change. */
    var version: Int = 0
        private set

    init {
        reset()
    }

    fun reset() {
        for (i in cells.indices) {
            val s = theme.states[i]
            when (s.kind) {
                Kind.TEXT -> cells[i].setText(s.defaultText)
                Kind.BOOL -> cells[i].setBoolean(s.defaultNumber != 0.0)
                else -> cells[i].setNumber(s.defaultNumber)
            }
        }
        version++
    }

    internal fun read(index: Int, into: Cell) = into.set(cells[index])

    /** The value of a choice, or null if there is no such choice. */
    fun text(name: String): String? = cell(name, Kind.TEXT)?.text

    fun boolean(name: String): Boolean = cell(name, Kind.BOOL)?.boolean ?: false

    /** The value of a number, or NaN if there is no such number. */
    fun number(name: String): Double = cell(name, Kind.NUMBER)?.number ?: Double.NaN

    /** Returns false, and changes nothing, if there is no such choice or [value] is not one of its values. */
    fun setText(name: String, value: String): Boolean {
        val c = cell(name, Kind.TEXT) ?: return false
        val def = theme.states[theme.stateIndex(name)]
        if (def.free) {
            if (value.length > MAX_TYPED) return false
        } else if (value !in def.values) {
            return false
        }
        if (c.text != value) {
            c.setText(value)
            version++
        }
        return true
    }

    fun setBoolean(name: String, value: Boolean): Boolean {
        val c = cell(name, Kind.BOOL) ?: return false
        if (c.boolean != value) {
            c.setBoolean(value)
            version++
        }
        return true
    }

    fun setNumber(name: String, value: Double): Boolean {
        val c = cell(name, Kind.NUMBER) ?: return false
        if (value.isNaN() || value.isInfinite()) return false
        if (c.number != value) {
            c.setNumber(value)
            version++
        }
        return true
    }

    /** True becomes false and back. A choice goes to [value], or back to its default if it is already there. */
    fun toggle(name: String, value: String?): Boolean {
        val index = theme.stateIndex(name)
        if (index < 0) return false
        val s = theme.states[index]
        return when {
            s.kind == Kind.BOOL -> setBoolean(name, !cells[index].boolean)
            s.kind == Kind.TEXT && !s.free && value != null -> setText(name, if (cells[index].text == value) s.defaultText else value)
            else -> false
        }
    }

    private fun cell(name: String, kind: Int): Cell? {
        val index = theme.stateIndex(name)
        return if (index >= 0 && theme.states[index].kind == kind) cells[index] else null
    }

    private companion object {
        const val MAX_TYPED = 500
    }
}
