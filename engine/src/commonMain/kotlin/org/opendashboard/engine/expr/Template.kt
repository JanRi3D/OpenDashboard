package org.opendashboard.engine.expr

/**
 * A text property as a theme writes it: plain text with `{{ expression }}` bindings in it.
 *
 * "Speed" is a constant. "{{ format(vehicle.speed, 'speed') }} {{ unit(vehicle.speed) }}" has two bindings.
 * If the whole text is one binding, [single] is that expression, and a property that is not a text
 * (a number, a condition) takes the expression's value with its own kind.
 */
class Template private constructor(
    private val literals: Array<String?>,
    private val exprs: Array<Expr?>,
    /** The text itself when it contains no binding. */
    val constant: String?,
) {
    val partCount: Int get() = literals.size

    fun literalAt(index: Int): String = literals[index] ?: ""

    /** The expression at [index], or null when that part is plain text. */
    fun exprAt(index: Int): Expr? = exprs[index]

    /** The expression when the text is exactly one binding and nothing else. */
    val single: Expr? get() = if (exprs.size == 1) exprs[0] else null

    val hasBindings: Boolean get() = constant == null

    /** Calls [visit] for every expression in the text. */
    fun forEachExpr(visit: (Expr) -> Unit) {
        for (e in exprs) if (e != null) visit(e)
    }

    /** Puts a text together from pieces, as happens when a component's parameters are filled in. */
    class Builder {
        private val literals = ArrayList<String?>()
        private val exprs = ArrayList<Expr?>()
        private var bindings = 0

        fun literal(text: String): Builder {
            if (text.isEmpty()) return this
            val last = literals.size - 1
            if (last >= 0 && exprs[last] == null) {
                literals[last] = literals[last] + text
            } else {
                literals.add(text)
                exprs.add(null)
            }
            return this
        }

        fun expr(expr: Expr): Builder {
            literals.add(null)
            exprs.add(expr)
            bindings++
            return this
        }

        fun append(template: Template): Builder {
            for (k in 0 until template.partCount) {
                val e = template.exprAt(k)
                if (e == null) literal(template.literalAt(k)) else expr(e)
            }
            return this
        }

        fun build(): Template {
            if (bindings == 0) {
                val text = if (literals.isEmpty()) "" else literals[0] ?: ""
                return Template(arrayOf<String?>(text), arrayOfNulls<Expr>(1), text)
            }
            return Template(literals.toTypedArray(), exprs.toTypedArray(), null)
        }
    }

    companion object {
        /**
         * Splits [text] at its bindings and parses each one. Positions in the expressions and in a thrown
         * [ExprSyntaxError] count characters from the start of [text].
         */
        fun parse(text: String): Template {
            var open = text.indexOf("{{")
            if (open < 0) return Template(arrayOf<String?>(text), arrayOfNulls<Expr>(1), text)
            val literals = ArrayList<String?>()
            val exprs = ArrayList<Expr?>()
            var from = 0
            while (open >= 0) {
                if (open > from) {
                    literals.add(text.substring(from, open))
                    exprs.add(null)
                }
                val close = text.indexOf("}}", open + 2)
                if (close < 0) {
                    throw ExprSyntaxError("expr.syntax", "The binding that starts with {{ is not closed with }}", open)
                }
                literals.add(null)
                exprs.add(ExprParser.parse(text.substring(open + 2, close), open + 2))
                from = close + 2
                open = text.indexOf("{{", from)
            }
            if (from < text.length) {
                literals.add(text.substring(from))
                exprs.add(null)
            }
            return Template(literals.toTypedArray(), exprs.toTypedArray(), null)
        }
    }
}
