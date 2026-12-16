package org.opendashboard.engine.expr

/** Tells the checker what kind of value a name has. */
fun interface PathKinds {
    /** One of [Kind], or [ExprChecker.ANY] when the kind is only known at run time. */
    fun kindOf(path: PathRef): Int
}

/**
 * Checks before a theme is accepted that the kinds in an expression fit: that nobody multiplies a text,
 * negates a number or asks for the count of a speed. It reports what is certainly wrong and stays silent
 * where a kind is not known until the theme runs; the evaluator's "error" status covers that rest.
 */
class ExprChecker(
    private val kinds: PathKinds,
    private val report: (code: String, problem: String, offset: Int) -> Unit,
) {
    companion object {
        /** A value whose kind is not known before the theme runs. */
        const val ANY = -1
    }

    /** Checks [expr] and requires its result to be of [wanted] kind. [role] names the place: "A condition". */
    fun require(expr: Expr, wanted: Int, role: String) {
        val kind = check(expr)
        if (kind != ANY && kind != wanted) {
            report("expr.kind", "$role must be ${Kind.name(wanted)}, but this expression gives ${Kind.name(kind)}", expr.offset)
        }
    }

    /** Checks [expr] and returns the kind of its result, or [ANY]. */
    fun check(expr: Expr): Int = when (expr) {
        is NumberLit -> Kind.NUMBER
        is TextLit -> Kind.TEXT
        is BoolLit -> Kind.BOOL
        is PathRef -> kinds.kindOf(expr)
        is Unary -> {
            val wanted = if (expr.op == Op.NOT) Kind.BOOL else Kind.NUMBER
            operand(expr.operand, wanted, "'${Op.symbol(expr.op)}'")
            wanted
        }

        is Binary -> binary(expr)
        is Conditional -> {
            operand(expr.condition, Kind.BOOL, "The condition before '?'")
            val a = check(expr.then)
            val b = check(expr.otherwise)
            if (a != ANY && b != ANY && a != b) {
                report("expr.kind", "Both results of '? :' must be of the same kind, not ${Kind.name(a)} and ${Kind.name(b)}", expr.offset)
                ANY
            } else if (a == ANY) {
                b
            } else {
                a
            }
        }

        is Call -> call(expr)
        is Field -> {
            operand(expr.target, Kind.RECORD, "'.${expr.name}'")
            ANY
        }
    }

    private fun operand(expr: Expr, wanted: Int, user: String): Int {
        val kind = check(expr)
        if (kind != ANY && kind != wanted) {
            report("expr.kind", "$user needs ${Kind.name(wanted)}, not ${Kind.name(kind)}", expr.offset)
        }
        return kind
    }

    private fun binary(e: Binary): Int {
        val symbol = "'${Op.symbol(e.op)}'"
        when (e.op) {
            Op.ADD, Op.SUBTRACT, Op.MULTIPLY, Op.DIVIDE -> {
                operand(e.left, Kind.NUMBER, symbol)
                operand(e.right, Kind.NUMBER, symbol)
                return Kind.NUMBER
            }

            Op.AND, Op.OR -> {
                operand(e.left, Kind.BOOL, symbol)
                operand(e.right, Kind.BOOL, symbol)
                return Kind.BOOL
            }
        }
        val a = check(e.left)
        val b = check(e.right)
        when (e.op) {
            Op.COALESCE -> {
                if (a != ANY && b != ANY && a != b) {
                    report("expr.kind", "Both sides of '??' must be of the same kind, not ${Kind.name(a)} and ${Kind.name(b)}", e.offset)
                    return ANY
                }
                return if (a == ANY) b else a
            }

            Op.EQUAL, Op.NOT_EQUAL -> {
                if (a != ANY && b != ANY && a != b) {
                    report("expr.kind", "$symbol compares values of the same kind, not ${Kind.name(a)} with ${Kind.name(b)}", e.offset)
                } else {
                    val known = if (a == ANY) b else a
                    if (known == Kind.LIST || known == Kind.RECORD || known == Kind.OPAQUE) {
                        report("expr.kind", "$symbol cannot compare ${Kind.name(known)}", e.offset)
                    }
                }
                return Kind.BOOL
            }

            else -> { // < <= > >=
                for (kind in intArrayOf(a, b)) {
                    if (kind != ANY && kind != Kind.NUMBER && kind != Kind.INSTANT) {
                        report("expr.kind", "$symbol compares numbers or times, not ${Kind.name(kind)}", e.offset)
                        return Kind.BOOL
                    }
                }
                if (a != ANY && b != ANY && a != b) {
                    report("expr.kind", "$symbol compares values of the same kind, not ${Kind.name(a)} with ${Kind.name(b)}", e.offset)
                }
                return Kind.BOOL
            }
        }
    }

    private fun call(e: Call): Int {
        val name = "${Fn.name(e.function)}()"
        val args = e.args
        when (e.function) {
            Fn.AVAILABLE -> {
                check(args[0])
                return Kind.BOOL
            }

            Fn.STATUS, Fn.UNIT -> {
                check(args[0])
                return Kind.TEXT
            }

            Fn.FORMAT -> {
                val wanted = if (Formats.styleTakesInstant(e.formatStyle)) Kind.INSTANT else Kind.NUMBER
                operand(args[0], wanted, "The format style '${Formats.styleName(e.formatStyle)}'")
                return Kind.TEXT
            }

            Fn.UPPER, Fn.LOWER -> {
                operand(args[0], Kind.TEXT, name)
                return Kind.TEXT
            }

            Fn.HOUR, Fn.MINUTE -> {
                operand(args[0], Kind.INSTANT, name)
                return Kind.NUMBER
            }

            Fn.COUNT -> {
                operand(args[0], Kind.LIST, name)
                return Kind.NUMBER
            }

            Fn.FIRST -> {
                operand(args[0], Kind.LIST, name)
                return Kind.RECORD
            }

            Fn.CONTAINS -> {
                operand(args[0], Kind.TEXT, name)
                operand(args[1], Kind.TEXT, name)
                return Kind.BOOL
            }

            Fn.APP -> {
                report("expr.app", "app() needs the name of a place as a fixed text, as in app('home.shortcut.1')", e.offset)
                return Kind.RECORD
            }

            else -> {
                for (arg in args) operand(arg, Kind.NUMBER, name)
                return Kind.NUMBER
            }
        }
    }
}
