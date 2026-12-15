package org.opendashboard.engine.expr

/** An expression that could not be parsed. [offset] counts characters from the start of the expression. */
class ExprSyntaxError(val code: String, val problem: String, val offset: Int) : Exception("$problem at offset $offset")

/**
 * Parses the expression language of bindings and conditions (architecture 5.4).
 *
 * From loosest to tightest binding:
 *
 *     a ? b : c
 *     ||
 *     &&
 *     ==  !=
 *     <  <=  >  >=          (one comparison, not chained)
 *     ??
 *     +  -
 *     *  /
 *     !  -                  (in front of a value)
 *     name(...)  item.field  (grouping)
 *
 * `??` binds tighter than comparisons, so `vehicle.speed ?? 0 > 100` asks whether the speed, or 0 when
 * there is none, is above 100.
 *
 * The language has no loops, no assignment and no way to define functions. Parsing and evaluation time
 * are bounded by the expression's length, and length and nesting are capped here.
 */
class ExprParser private constructor(private val s: String, private val base: Int) {
    private var i = 0
    private var depth = 0

    companion object {
        /** The longest expression a theme may contain, in characters (theme format 9.2). */
        const val MAX_LENGTH = 512

        /** How deep brackets, calls and prefix operators may nest. */
        const val MAX_DEPTH = 32

        /**
         * Parses one expression. [baseOffset] is added to every position, for an expression that is part
         * of a longer text such as a `{{ … }}` template. Throws [ExprSyntaxError].
         */
        fun parse(text: String, baseOffset: Int = 0): Expr {
            if (text.length > MAX_LENGTH) {
                throw ExprSyntaxError("expr.tooLong", "The expression is longer than $MAX_LENGTH characters", baseOffset)
            }
            val p = ExprParser(text, baseOffset)
            p.ws()
            if (p.i >= text.length) p.fail("expr.empty", "The expression is empty")
            val e = p.ternary()
            p.ws()
            if (p.i < text.length) p.fail("expr.syntax", "Unexpected '${text[p.i]}'")
            return e
        }
    }

    private fun fail(code: String, problem: String, at: Int = i): Nothing = throw ExprSyntaxError(code, problem, base + at)

    private fun ws() {
        while (i < s.length) {
            val c = s[i]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++ else break
        }
    }

    private fun peek(): Char = if (i < s.length) s[i] else '\u0000'

    private fun peek2(): Char = if (i + 1 < s.length) s[i + 1] else '\u0000'

    private fun enter() {
        if (++depth > MAX_DEPTH) fail("expr.tooDeep", "The expression is nested more than $MAX_DEPTH levels deep")
    }

    private fun ternary(): Expr {
        enter()
        val condition = or()
        ws()
        val result = if (peek() == '?' && peek2() != '?') {
            val at = i
            i++
            val then = ternary()
            ws()
            if (peek() != ':') fail("expr.syntax", "A ':' was expected to complete the '?' at position ${at + 1}")
            i++
            val otherwise = ternary()
            Conditional(base + at, condition, then, otherwise)
        } else {
            condition
        }
        depth--
        return result
    }

    private fun or(): Expr {
        var left = and()
        while (true) {
            ws()
            if (peek() == '|' && peek2() == '|') {
                val at = i
                i += 2
                left = Binary(base + at, Op.OR, left, and())
            } else {
                return left
            }
        }
    }

    private fun and(): Expr {
        var left = equality()
        while (true) {
            ws()
            if (peek() == '&' && peek2() == '&') {
                val at = i
                i += 2
                left = Binary(base + at, Op.AND, left, equality())
            } else {
                return left
            }
        }
    }

    private fun equality(): Expr {
        var left = comparison()
        while (true) {
            ws()
            val c = peek()
            if ((c == '=' || c == '!') && peek2() == '=') {
                val at = i
                i += 2
                left = Binary(base + at, if (c == '=') Op.EQUAL else Op.NOT_EQUAL, left, comparison())
            } else if (c == '=') {
                fail("expr.syntax", "A single '=' is not an operator; write '==' to compare")
            } else {
                return left
            }
        }
    }

    private fun comparison(): Expr {
        val left = coalesce()
        ws()
        val c = peek()
        if (c != '<' && c != '>') return left
        val at = i
        i++
        val orEqual = peek() == '='
        if (orEqual) i++
        val op = when {
            c == '<' && orEqual -> Op.LESS_EQUAL
            c == '<' -> Op.LESS
            orEqual -> Op.GREATER_EQUAL
            else -> Op.GREATER
        }
        val result = Binary(base + at, op, left, coalesce())
        ws()
        if (peek() == '<' || peek() == '>') {
            fail("expr.syntax", "Comparisons cannot be chained; join two comparisons with '&&'")
        }
        return result
    }

    private fun coalesce(): Expr {
        var left = additive()
        while (true) {
            ws()
            if (peek() == '?' && peek2() == '?') {
                val at = i
                i += 2
                left = Binary(base + at, Op.COALESCE, left, additive())
            } else {
                return left
            }
        }
    }

    private fun additive(): Expr {
        var left = multiplicative()
        while (true) {
            ws()
            val c = peek()
            if (c == '+' || c == '-') {
                val at = i
                i++
                left = Binary(base + at, if (c == '+') Op.ADD else Op.SUBTRACT, left, multiplicative())
            } else {
                return left
            }
        }
    }

    private fun multiplicative(): Expr {
        var left = unary()
        while (true) {
            ws()
            val c = peek()
            if (c == '*' || c == '/') {
                val at = i
                i++
                left = Binary(base + at, if (c == '*') Op.MULTIPLY else Op.DIVIDE, left, unary())
            } else {
                return left
            }
        }
    }

    private fun unary(): Expr {
        ws()
        val c = peek()
        if (c == '!' && peek2() != '=') {
            val at = i
            i++
            enter()
            val operand = unary()
            depth--
            return Unary(base + at, Op.NOT, operand)
        }
        if (c == '-') {
            val at = i
            i++
            enter()
            val operand = unary()
            depth--
            // A minus in front of a written number is simply a negative number.
            return if (operand is NumberLit) NumberLit(base + at, -operand.value) else Unary(base + at, Op.NEGATE, operand)
        }
        return postfix()
    }

    private fun postfix(): Expr {
        var e = primary()
        while (true) {
            ws()
            if (peek() == '.' && e !is PathRef) {
                i++
                ws()
                val at = i
                val name = identifier() ?: fail("expr.syntax", "A field name was expected after '.'")
                e = Field(base + at, e, name)
            } else {
                return e
            }
        }
    }

    private fun primary(): Expr {
        ws()
        if (i >= s.length) fail("expr.syntax", "The expression ends where a value was expected")
        val c = s[i]
        val at = i
        if (c == '(') {
            i++
            val inner = ternary()
            ws()
            if (peek() != ')') fail("expr.syntax", "A ')' was expected to close the '(' at position ${at + 1}")
            i++
            return inner
        }
        if (c in '0'..'9' || (c == '.' && peek2() in '0'..'9')) return number()
        if (c == '\'' || c == '"') return TextLit(base + at, text(c))
        val first = identifier() ?: fail("expr.syntax", "Unexpected '$c'")
        ws()
        if (peek() == '(') return call(first, at)
        if (first == "true") return BoolLit(base + at, true)
        if (first == "false") return BoolLit(base + at, false)
        var segments: ArrayList<String>? = null
        while (peek() == '.') {
            val dot = i
            i++
            val next = identifier()
            if (next == null) {
                i = dot
                fail("expr.syntax", "A name was expected after '.'")
            }
            val list = segments ?: ArrayList<String>(4).also {
                it.add(first)
                segments = it
            }
            list.add(next)
        }
        return PathRef(base + at, segments ?: listOf(first))
    }

    private fun identifier(): String? {
        val start = i
        if (i < s.length && isNameStart(s[i])) {
            i++
            while (i < s.length && (isNameStart(s[i]) || s[i] in '0'..'9')) i++
        }
        return if (i == start) null else s.substring(start, i)
    }

    private fun isNameStart(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c == '_'

    private fun number(): Expr {
        val at = i
        var mantissa = 0.0
        var digits = 0
        var divisor = 1.0
        while (i < s.length && s[i] in '0'..'9') {
            mantissa = mantissa * 10.0 + (s[i] - '0')
            if (mantissa != 0.0) digits++
            i++
        }
        if (peek() == '.' && peek2() in '0'..'9') {
            i++
            while (i < s.length && s[i] in '0'..'9') {
                mantissa = mantissa * 10.0 + (s[i] - '0')
                if (mantissa != 0.0) digits++
                divisor *= 10.0
                i++
            }
        }
        // Up to 15 digits both numbers are exact and the division is rounded the same way everywhere.
        if (digits > 15 || divisor > 1e22) fail("expr.syntax", "A number may have at most 15 digits", at)
        if (i < s.length && isNameStart(s[i])) fail("expr.syntax", "Unexpected '${s[i]}' after a number")
        return NumberLit(base + at, mantissa / divisor)
    }

    private fun text(quote: Char): String {
        val at = i
        i++
        val sb = StringBuilder()
        while (true) {
            if (i >= s.length) fail("expr.syntax", "The text that starts here is not closed with $quote", at)
            val c = s[i++]
            when {
                c == quote -> return sb.toString()
                c == '\\' -> {
                    val e = peek()
                    if (e == quote || e == '\\') {
                        sb.append(e)
                        i++
                    } else {
                        fail("expr.syntax", "Unknown escape; only \\$quote and \\\\ are allowed in a text", i - 1)
                    }
                }

                else -> sb.append(c)
            }
        }
    }

    private fun call(name: String, at: Int): Expr {
        val function = Fn.byName(name)
        if (function < 0) {
            fail("expr.unknownFunction", "There is no function '$name'. Functions are: ${Fn.allNames.joinToString(", ")}", at)
        }
        enter()
        i++ // the opening bracket
        val args = ArrayList<Expr>(4)
        ws()
        if (peek() == ')') {
            i++
        } else {
            while (true) {
                args.add(ternary())
                ws()
                val c = peek()
                if (c == ',') {
                    i++
                    continue
                }
                if (c == ')') {
                    i++
                    break
                }
                fail("expr.syntax", "A ',' or ')' was expected in the arguments of $name()")
            }
        }
        depth--
        val min = Fn.minArgs(function)
        val max = Fn.maxArgs(function)
        if (args.size < min || (max >= 0 && args.size > max)) {
            val wanted = when {
                max < 0 -> "at least $min"
                min == max -> "$min"
                else -> "$min to $max"
            }
            fail("expr.arguments", "$name() takes $wanted argument${if (wanted == "1") "" else "s"}, not ${args.size}", at)
        }
        if (Fn.takesName(function) && args[0] !is PathRef) {
            fail("expr.arguments", "$name() asks about a name such as vehicle.speed, not about a computed value", at)
        }
        var style = -1
        if (function == Fn.FORMAT) {
            val styleArg = args[1]
            if (styleArg !is TextLit) {
                fail("expr.arguments", "The second argument of format() must be a style in quotes, for example 'time'", at)
            }
            style = Formats.styleByName(styleArg.value)
            if (style < 0) {
                fail(
                    "expr.unknownStyle",
                    "There is no format style '${styleArg.value}'. Styles are: ${Formats.styleNames.joinToString(", ")}",
                    styleArg.offset - base,
                )
            }
        }
        return Call(base + at, function, args, style)
    }
}
