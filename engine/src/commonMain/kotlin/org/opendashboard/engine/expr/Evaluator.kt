package org.opendashboard.engine.expr

import org.opendashboard.engine.text.CaseMap
import org.opendashboard.engine.text.Decimal
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Evaluates parsed expressions.
 *
 * Rules that hold for every operator and function, unless stated otherwise:
 *
 * - **No value in, no value out.** If an operand has no value, the result has none, with the operand's
 *   status as the reason. `??`, `available()` and `status()` are the ways to ask about a missing value.
 * - **A stale value makes a stale result**, so a theme can dim what was computed from old data.
 * - **A value of the wrong kind gives no value with status "error"**, never a guess. The validator finds
 *   most of these before a theme is accepted; this is the backstop for kinds only known at run time.
 * - **Results are never infinite or "not a number".** Dividing by zero gives no value.
 *
 * Evaluation creates no objects except the texts it builds. One evaluator serves a whole scene.
 * Not safe for use from several threads at once; the engine is single-threaded.
 */
class Evaluator(val formats: Formats = Formats()) {
    private var stack = Array(32) { Cell() }
    private val formatText = StringBuilder()
    private val templateText = StringBuilder()

    /** Evaluates [expr] and writes the result into [into]. */
    fun evaluate(expr: Expr, scope: Scope, into: Cell) {
        reserve(expr.stackNeed)
        eval(expr, scope, 0)
        into.set(stack[0])
    }

    /**
     * Evaluates a condition (`visibleWhen`, the `if` of a rule). A condition without a value counts as false:
     * a warning pill bound to a key nobody provides stays hidden.
     */
    fun evaluateCondition(expr: Expr, scope: Scope): Boolean {
        reserve(expr.stackNeed)
        eval(expr, scope, 0)
        val result = stack[0]
        return result.kind == Kind.BOOL && result.boolean
    }

    /**
     * Evaluates a text with `{{ … }}` bindings and writes the complete text into [into].
     * If any binding has no value, the whole text has none: the node then shows its fallback or a dash,
     * not a sentence with a hole in it.
     */
    fun evaluateText(template: Template, scope: Scope, into: Cell) {
        val constant = template.constant
        if (constant != null) {
            into.setText(constant)
            return
        }
        val sb = templateText
        sb.clear()
        var status = Status.OK
        for (k in 0 until template.partCount) {
            val expr = template.exprAt(k)
            if (expr == null) {
                sb.append(template.literalAt(k))
                continue
            }
            reserve(expr.stackNeed)
            eval(expr, scope, 0)
            val v = stack[0]
            if (v.status > status) status = v.status
            when (v.kind) {
                Kind.TEXT -> sb.append(v.text)
                Kind.NUMBER -> if (!formats.appendPlain(sb, v.number)) {
                    into.setNone(Status.ERROR)
                    return
                }

                Kind.BOOL -> sb.append(if (v.boolean) "true" else "false")
                Kind.NONE -> {
                    into.setNone(v.status)
                    return
                }

                // A time, a list or an item has no text of its own; it needs format(), count() or a field.
                else -> {
                    into.setNone(Status.ERROR)
                    return
                }
            }
        }
        into.setText(sb.toString(), status)
    }

    private fun reserve(need: Int) {
        if (need > stack.size) {
            val old = stack
            stack = Array(maxOf(need, old.size * 2)) { if (it < old.size) old[it] else Cell() }
        }
    }

    private fun eval(e: Expr, scope: Scope, sp: Int) {
        val out = stack[sp]
        when (e) {
            is NumberLit -> out.setNumber(e.value)
            is TextLit -> out.setText(e.value)
            is BoolLit -> out.setBoolean(e.value)
            is PathRef -> scope.read(e, out)
            is Unary -> {
                eval(e.operand, scope, sp)
                if (!out.isPresent) return
                if (e.op == Op.NOT) {
                    if (out.kind == Kind.BOOL) out.setBoolean(!out.boolean, out.status) else out.setNone(Status.ERROR)
                } else {
                    if (out.kind == Kind.NUMBER) out.setNumber(-out.number, out.status) else out.setNone(Status.ERROR)
                }
            }

            is Binary -> binary(e, scope, sp)
            is Conditional -> {
                eval(e.condition, scope, sp)
                if (!out.isPresent) return
                if (out.kind != Kind.BOOL) {
                    out.setNone(Status.ERROR)
                    return
                }
                val status = out.status
                eval(if (out.boolean) e.then else e.otherwise, scope, sp)
                if (out.isPresent && status > out.status) out.status = status
            }

            is Call -> call(e, scope, sp)
            is Field -> {
                eval(e.target, scope, sp)
                if (!out.isPresent) return
                if (out.kind != Kind.RECORD) {
                    out.setNone(Status.ERROR)
                    return
                }
                val status = out.status
                (out.ref as RecordValue).read(e.name, out)
                if (out.isPresent && status > out.status) out.status = status
            }
        }
    }

    private fun binary(e: Binary, scope: Scope, sp: Int) {
        val out = stack[sp]
        eval(e.left, scope, sp)
        when (e.op) {
            Op.COALESCE -> {
                if (!out.isPresent) eval(e.right, scope, sp)
                return
            }

            Op.AND, Op.OR -> {
                if (!out.isPresent) return
                if (out.kind != Kind.BOOL) {
                    out.setNone(Status.ERROR)
                    return
                }
                // The right side is not looked at when the left side already decides the answer.
                if (out.boolean == (e.op == Op.OR)) return
                val status = out.status
                eval(e.right, scope, sp)
                if (!out.isPresent) return
                if (out.kind != Kind.BOOL) {
                    out.setNone(Status.ERROR)
                    return
                }
                if (status > out.status) out.status = status
                return
            }
        }
        val right = stack[sp + 1]
        eval(e.right, scope, sp + 1)
        if (!out.isPresent) return
        if (!right.isPresent) {
            out.setNone(right.status)
            return
        }
        val status = if (right.status > out.status) right.status else out.status
        val a = out.number
        val b = right.number
        when (e.op) {
            Op.ADD, Op.SUBTRACT, Op.MULTIPLY, Op.DIVIDE -> {
                if (out.kind != Kind.NUMBER || right.kind != Kind.NUMBER) {
                    out.setNone(Status.ERROR)
                    return
                }
                out.setNumber(
                    when (e.op) {
                        Op.ADD -> a + b
                        Op.SUBTRACT -> a - b
                        Op.MULTIPLY -> a * b
                        else -> a / b
                    },
                    status,
                )
            }

            Op.LESS, Op.LESS_EQUAL, Op.GREATER, Op.GREATER_EQUAL -> {
                if (out.kind != right.kind || (out.kind != Kind.NUMBER && out.kind != Kind.INSTANT)) {
                    out.setNone(Status.ERROR)
                    return
                }
                out.setBoolean(
                    when (e.op) {
                        Op.LESS -> a < b
                        Op.LESS_EQUAL -> a <= b
                        Op.GREATER -> a > b
                        else -> a >= b
                    },
                    status,
                )
            }

            else -> { // == and !=
                if (out.kind != right.kind) {
                    out.setNone(Status.ERROR)
                    return
                }
                val same = when (out.kind) {
                    Kind.NUMBER, Kind.BOOL, Kind.INSTANT -> a == b
                    Kind.TEXT -> out.text == right.text
                    else -> {
                        out.setNone(Status.ERROR)
                        return
                    }
                }
                out.setBoolean(same == (e.op == Op.EQUAL), status)
            }
        }
    }

    private fun call(e: Call, scope: Scope, sp: Int) {
        val out = stack[sp]
        val args = e.args
        when (e.function) {
            Fn.AVAILABLE -> {
                eval(args[0], scope, sp)
                out.setBoolean(out.isPresent)
            }

            Fn.STATUS -> {
                eval(args[0], scope, sp)
                out.setText(Status.name(out.status))
            }

            Fn.UNIT -> {
                val name = args[0]
                if (name is PathRef) out.setText(formats.unitLabel(scope.quantity(name))) else out.setNone(Status.ERROR)
            }

            Fn.FORMAT -> {
                eval(args[0], scope, sp)
                if (!out.isPresent) return
                val sb = formatText
                sb.clear()
                if (formats.append(sb, e.formatStyle, out)) out.setText(sb.toString(), out.status) else out.setNone(Status.ERROR)
            }

            Fn.UPPER, Fn.LOWER -> {
                eval(args[0], scope, sp)
                if (!out.isPresent) return
                if (out.kind != Kind.TEXT) {
                    out.setNone(Status.ERROR)
                    return
                }
                out.setText(if (e.function == Fn.UPPER) CaseMap.upper(out.text) else CaseMap.lower(out.text), out.status)
            }

            Fn.HOUR, Fn.MINUTE -> {
                eval(args[0], scope, sp)
                if (!out.isPresent) return
                if (out.kind != Kind.INSTANT) {
                    out.setNone(Status.ERROR)
                    return
                }
                val minutes = floor(formats.millisOfDay(out.number) / 60_000.0)
                val hours = floor(minutes / 60.0)
                out.setNumber(if (e.function == Fn.HOUR) hours else minutes - hours * 60.0, out.status)
            }

            Fn.COUNT -> {
                eval(args[0], scope, sp)
                if (!out.isPresent) return
                if (out.kind == Kind.LIST) out.setNumber((out.ref as ListValue).size.toDouble(), out.status) else out.setNone(Status.ERROR)
            }

            Fn.FIRST -> {
                eval(args[0], scope, sp)
                if (!out.isPresent) return
                if (out.kind != Kind.LIST) {
                    out.setNone(Status.ERROR)
                    return
                }
                val list = out.ref as ListValue
                val status = out.status
                if (list.size == 0) {
                    out.setNone(Status.UNAVAILABLE)
                } else {
                    list.read(0, out)
                    if (out.isPresent && status > out.status) out.status = status
                }
            }

            Fn.CONTAINS -> {
                eval(args[0], scope, sp)
                eval(args[1], scope, sp + 1)
                val part = stack[sp + 1]
                if (!out.isPresent) return
                if (!part.isPresent) {
                    out.setNone(part.status)
                    return
                }
                if (out.kind != Kind.TEXT || part.kind != Kind.TEXT) {
                    out.setNone(Status.ERROR)
                    return
                }
                val status = if (part.status > out.status) part.status else out.status
                out.setBoolean(part.text.isEmpty() || CaseMap.lower(out.text).contains(CaseMap.lower(part.text)), status)
            }

            // Replaced by a data key when the scene is built.
            Fn.APP -> out.setNone(Status.ERROR)
            else -> numeric(e, scope, sp)
        }
    }

    /** The functions whose arguments and result are all numbers. */
    private fun numeric(e: Call, scope: Scope, sp: Int) {
        val out = stack[sp]
        val args = e.args
        var status = Status.OK
        for (k in args.indices) eval(args[k], scope, sp + k)
        for (k in args.indices) {
            val arg = stack[sp + k]
            if (!arg.isPresent) {
                out.setNone(arg.status)
                return
            }
            if (arg.kind != Kind.NUMBER) {
                out.setNone(Status.ERROR)
                return
            }
            if (arg.status > status) status = arg.status
        }
        val x = out.number
        val result = when (e.function) {
            Fn.ROUND -> Decimal.round(x)
            Fn.FLOOR -> floor(x)
            Fn.CEIL -> ceil(x)
            Fn.CLAMP -> {
                val low = stack[sp + 1].number
                val high = stack[sp + 2].number
                if (x < low) low else if (x > high) high else x
            }

            Fn.MIN, Fn.MAX -> {
                var best = x
                for (k in 1 until args.size) {
                    val v = stack[sp + k].number
                    if (if (e.function == Fn.MIN) v < best else v > best) best = v
                }
                best
            }

            else -> { // mapRange(value, fromLow, fromHigh, toLow, toHigh), held inside the target range
                val fromLow = stack[sp + 1].number
                val fromHigh = stack[sp + 2].number
                val toLow = stack[sp + 3].number
                val toHigh = stack[sp + 4].number
                if (fromLow == fromHigh) {
                    toLow
                } else {
                    var t = (x - fromLow) / (fromHigh - fromLow)
                    if (t < 0.0) t = 0.0 else if (t > 1.0) t = 1.0
                    toLow + t * (toHigh - toLow)
                }
            }
        }
        out.setNumber(result, status)
    }
}
