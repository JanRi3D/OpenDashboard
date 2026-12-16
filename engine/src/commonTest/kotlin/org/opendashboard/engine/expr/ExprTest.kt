package org.opendashboard.engine.expr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A scope filled by hand. Names it does not know are "unsupported", like a key no provider offers. */
class TestScope : Scope {
    private val cells = HashMap<String, Cell>()
    private val quantities = HashMap<String, Int>()

    fun number(name: String, value: Double, status: Int = Status.OK, quantity: Int = Quantity.NONE): TestScope {
        cells[name] = Cell().also { it.setNumber(value, status) }
        quantities[name] = quantity
        return this
    }

    fun text(name: String, value: String): TestScope {
        cells[name] = Cell().also { it.setText(value) }
        return this
    }

    fun bool(name: String, value: Boolean): TestScope {
        cells[name] = Cell().also { it.setBoolean(value) }
        return this
    }

    fun instant(name: String, localMillis: Double): TestScope {
        cells[name] = Cell().also { it.setInstant(localMillis) }
        return this
    }

    fun none(name: String, status: Int): TestScope {
        cells[name] = Cell().also { it.setNone(status) }
        return this
    }

    fun list(name: String, vararg items: Map<String, String>): TestScope {
        val list = object : ListValue {
            override val size: Int get() = items.size

            override fun read(index: Int, into: Cell) {
                val item = items[index]
                into.setRecord(object : RecordValue {
                    override fun read(field: String, into: Cell) {
                        val v = item[field]
                        if (v == null) into.setNone(Status.UNSUPPORTED) else into.setText(v)
                    }
                })
            }
        }
        cells[name] = Cell().also { it.setList(list) }
        return this
    }

    override fun read(path: PathRef, into: Cell) {
        val cell = cells[path.text]
        if (cell == null) into.setNone(Status.UNSUPPORTED) else into.set(cell)
    }

    override fun quantity(path: PathRef): Int = quantities[path.text] ?: Quantity.NONE
}

class ExprTest {
    private val evaluator = Evaluator()
    private val result = Cell()

    private val scope = TestScope()
        .number("vehicle.speed", 25.0, quantity = Quantity.SPEED) // 90 km/h
        .number("vehicle.fuel.level", 0.1, quantity = Quantity.FRACTION)
        .number("vehicle.rpm", 2000.0, Status.STALE)
        .none("vehicle.range", Status.UNAVAILABLE)
        .text("media.title", "Señor Ångström")
        .bool("pressed", false)
        .bool("system.bluetooth.connected", true)
        .number("aspect", 1920.0 / 720.0)
        .instant("system.time", 1797338820000.0) // Tuesday 15 December 2026, 12:47 local time
        .list("vehicle.warnings", mapOf("text" to "Washer fluid low", "severity" to "info"), mapOf("text" to "Second"))
        .list("vehicle.none")

    private fun eval(text: String): Cell {
        evaluator.evaluate(ExprParser.parse(text), scope, result)
        return result
    }

    private fun number(text: String): Double {
        val r = eval(text)
        assertEquals(Kind.NUMBER, r.kind, text)
        return r.number
    }

    private fun bool(text: String): Boolean {
        val r = eval(text)
        assertEquals(Kind.BOOL, r.kind, text)
        return r.boolean
    }

    private fun text(text: String): String {
        val r = eval(text)
        assertEquals(Kind.TEXT, r.kind, text)
        return r.text
    }

    private fun noneStatus(text: String): Int {
        val r = eval(text)
        assertEquals(Kind.NONE, r.kind, text)
        return r.status
    }

    private fun syntaxError(text: String): ExprSyntaxError = assertFailsWith<ExprSyntaxError>(text) { ExprParser.parse(text) }

    @Test
    fun arithmeticFollowsTheUsualPrecedence() {
        assertEquals(7.0, number("1 + 2 * 3"))
        assertEquals(9.0, number("(1 + 2) * 3"))
        assertEquals(-5.0, number("-2 - 3"))
        assertEquals(2.5, number("10 / 4"))
        assertEquals(4.0, number("10 - 4 - 2"))
        assertEquals(0.5, number(".5"))
        assertEquals(0.30000000000000004, number("0.1 + 0.2"), "the same floating-point result on every runtime")
        assertEquals(-1.5, number("-vehicle.fuel.level * 15"))
    }

    @Test
    fun readsTheHandsOfAClock() {
        assertEquals(12.0, number("hour(system.time)"))
        assertEquals(47.0, number("minute(system.time)"))
        assertEquals(383.5, number("hour(system.time) * 30 + minute(system.time) / 2"))
        assertEquals(Status.ERROR, noneStatus("hour(vehicle.speed)"))
        assertEquals(Status.UNSUPPORTED, noneStatus("minute(system.unknown)"))
    }

    @Test
    fun comparesAndCombinesConditions() {
        assertTrue(bool("vehicle.fuel.level <= 0.12"))
        assertFalse(bool("vehicle.speed > 100"))
        assertTrue(bool("aspect >= 2.2"))
        assertTrue(bool("media.title == 'Señor Ångström'"))
        assertTrue(bool("media.title != \"x\""))
        assertTrue(bool("!pressed && system.bluetooth.connected"))
        assertTrue(bool("pressed || vehicle.speed == 25"))
        assertTrue(bool("1 < 2 == true"))
        assertEquals(1.0, number("pressed ? 0.97 : 1"))
        assertEquals("low", text("vehicle.fuel.level < 0.12 ? 'low' : vehicle.fuel.level < 0.5 ? 'half' : 'full'"))
    }

    @Test
    fun aMissingValueSpreadsAndCanBeReplaced() {
        assertEquals(Status.UNAVAILABLE, noneStatus("vehicle.range"))
        assertEquals(Status.UNAVAILABLE, noneStatus("vehicle.range / 1000 + 1"))
        assertEquals(Status.UNSUPPORTED, noneStatus("vehicle.tyre.pressure > 2"))
        assertEquals(0.0, number("vehicle.range ?? 0"))
        assertEquals(25.0, number("vehicle.speed ?? 0"))
        assertTrue(bool("vehicle.range ?? 0 < 50"), "?? binds tighter than a comparison")
        assertEquals(5.0, number("vehicle.range ?? vehicle.tyre.pressure ?? 5"))
        assertFalse(bool("available(vehicle.range)"))
        assertTrue(bool("available(vehicle.speed)"))
        assertEquals("unavailable", text("status(vehicle.range)"))
        assertEquals("unsupported", text("status(vehicle.tyre.pressure)"))
        assertEquals("ok", text("status(vehicle.speed)"))
        assertEquals("stale", text("status(vehicle.rpm)"))
    }

    @Test
    fun conditionsWithoutAValueCountAsFalse() {
        assertFalse(evaluator.evaluateCondition(ExprParser.parse("count(vehicle.unknown) > 0"), scope))
        assertFalse(evaluator.evaluateCondition(ExprParser.parse("vehicle.range < 50000"), scope))
        assertTrue(evaluator.evaluateCondition(ExprParser.parse("count(vehicle.warnings) > 0"), scope))
        assertFalse(evaluator.evaluateCondition(ExprParser.parse("vehicle.speed"), scope), "a number is not a condition")
    }

    @Test
    fun theLeftSideCanDecideAlone() {
        assertFalse(bool("pressed && vehicle.range > 1"))
        assertTrue(bool("system.bluetooth.connected || vehicle.range > 1"))
        assertEquals(Status.UNAVAILABLE, noneStatus("system.bluetooth.connected && vehicle.range > 1"))
    }

    @Test
    fun staleValuesMakeStaleResults() {
        assertEquals(2.0, number("vehicle.rpm / 1000"))
        assertEquals(Status.STALE, result.status)
        assertEquals("2", text("format(vehicle.rpm / 1000, '0')"))
        assertEquals(Status.STALE, result.status)
        assertTrue(bool("vehicle.rpm > 1000 && vehicle.speed > 1"))
        assertEquals(Status.STALE, result.status)
        assertEquals(25.0, number("vehicle.speed"))
        assertEquals(Status.OK, result.status)
    }

    @Test
    fun wrongKindsGiveNoValueInsteadOfAGuess() {
        assertEquals(Status.ERROR, noneStatus("media.title * 2"))
        assertEquals(Status.ERROR, noneStatus("!vehicle.speed"))
        assertEquals(Status.ERROR, noneStatus("vehicle.speed == 'fast'"))
        assertEquals(Status.ERROR, noneStatus("vehicle.speed ? 1 : 2"))
        assertEquals(Status.ERROR, noneStatus("count(vehicle.speed)"))
        assertEquals(Status.ERROR, noneStatus("format(media.title, 'speed')"))
        assertEquals(Status.ERROR, noneStatus("format(vehicle.speed, 'time')"))
        assertEquals(Status.ERROR, noneStatus("first(vehicle.warnings).text.more"))
    }

    @Test
    fun neverProducesInfinity() {
        assertEquals(Status.ERROR, noneStatus("1 / 0"))
        assertEquals(Status.ERROR, noneStatus("0 / 0"))
        assertEquals(Status.ERROR, noneStatus("-1 / (vehicle.speed - 25)"))
    }

    @Test
    fun numberFunctions() {
        assertEquals(3.0, number("round(2.5)"))
        assertEquals(-3.0, number("round(-2.5)"))
        assertEquals(2.0, number("round(2.4999)"))
        assertEquals(10.0, number("round(vehicle.fuel.level * 100)"))
        assertEquals(2.0, number("floor(2.9)"))
        assertEquals(-3.0, number("floor(-2.1)"))
        assertEquals(3.0, number("ceil(2.1)"))
        assertEquals(5.0, number("clamp(7, 0, 5)"))
        assertEquals(0.0, number("clamp(-1, 0, 5)"))
        assertEquals(3.0, number("clamp(3, 0, 5)"))
        assertEquals(1.0, number("min(3, 1, 2)"))
        assertEquals(25.0, number("max(3, vehicle.speed, 2)"))
        assertEquals(-60.0, number("mapRange(vehicle.rpm, 0, 8000, -120, 120)"))
        assertEquals(120.0, number("mapRange(9000, 0, 8000, -120, 120)"), "held at the end of the range")
        assertEquals(-120.0, number("mapRange(-5, 0, 8000, -120, 120)"))
        assertEquals(10.0, number("mapRange(3, 4, 4, 10, 20)"))
        assertEquals(Status.UNAVAILABLE, noneStatus("max(1, vehicle.range)"))
    }

    @Test
    fun textAndListFunctions() {
        assertEquals("SEÑOR ÅNGSTRÖM", text("upper(media.title)"))
        assertEquals("señor ångström", text("lower(media.title)"))
        assertEquals(2.0, number("count(vehicle.warnings)"))
        assertEquals(0.0, number("count(vehicle.none)"))
        assertEquals("Washer fluid low", text("first(vehicle.warnings).text"))
        assertEquals(Status.UNSUPPORTED, noneStatus("first(vehicle.warnings).colour"))
        assertEquals(Status.UNAVAILABLE, noneStatus("first(vehicle.none).text"))
        assertEquals("—", text("first(vehicle.none).text ?? '—'"))
    }

    @Test
    fun formatsTimesInTheUsersClock() {
        assertEquals("12:47", text("format(system.time, 'time')"))
        assertEquals("", text("format(system.time, 'period')"))
        assertEquals("Tuesday", text("format(system.time, 'weekday')"))
        assertEquals("Tue", text("format(system.time, 'weekday-short')"))
        assertEquals("15 December", text("format(system.time, 'day-month')"))
        assertEquals("15 December 2026", text("format(system.time, 'date')"))
        evaluator.formats.settings = FormatSettings(clock24 = false)
        assertEquals("12:47", text("format(system.time, 'time')"))
        assertEquals("PM", text("format(system.time, 'period')"))
        evaluator.formats.settings = FormatSettings()
    }

    @Test
    fun formatsEveryMinuteOfADayAndKnownDates() {
        val formats = Formats()
        val sb = StringBuilder()
        val cell = Cell()
        fun at(millis: Double, style: String): String {
            sb.clear()
            cell.setInstant(millis)
            assertTrue(formats.append(sb, Formats.styleByName(style), cell))
            return sb.toString()
        }
        assertEquals("00:00", at(0.0, "time"))
        assertEquals("23:59", at(86_399_999.0, "time"))
        assertEquals("07:05", at(7 * 3_600_000.0 + 5 * 60_000.0, "time"))
        assertEquals("Thursday", at(0.0, "weekday"))
        assertEquals("1 January 1970", at(0.0, "date"))
        assertEquals("31 December 1969", at(-1.0, "date"))
        assertEquals("Wednesday", at(-1.0, "weekday"))
        assertEquals("29 February 2024", at(1709164800000.0, "date"))
        assertEquals("1 March 2100", at(4107542400000.0, "date")) // 2100 is not a leap year
        assertEquals("31 December 9999", at(253402300799999.0, "date"))
        formats.settings = FormatSettings(clock24 = false)
        assertEquals("12:00", at(0.0, "time"))
        assertEquals("AM", at(0.0, "period"))
        assertEquals("1:05", at(13 * 3_600_000.0 + 5 * 60_000.0, "time"))
        assertEquals("PM", at(12 * 3_600_000.0, "period"))
        // Outside the years 1 to 9999 a clock value is a fault.
        sb.clear()
        cell.setInstant(253402300800000.0)
        assertFalse(formats.append(sb, Formats.DATE, cell))
        assertEquals("", sb.toString())
    }

    @Test
    fun formatsQuantitiesInTheUsersUnits() {
        assertEquals("90", text("format(vehicle.speed, 'speed')"))
        assertEquals("km/h", text("unit(vehicle.speed)"))
        assertEquals("%", text("unit(vehicle.fuel.level)"))
        assertEquals("", text("unit(media.title)"))
        assertEquals("10", text("format(vehicle.fuel.level, 'percent')"))
        assertEquals("420", text("format(420400, 'distance')"))
        assertEquals("-4", text("format(-3.5, 'temperature')"))
        assertEquals("3:07", text("format(187.9, 'duration')"))
        assertEquals("1:02:03", text("format(3723, 'duration')"))
        assertEquals("7.5", text("format(7.46, '0.0')"))
        assertEquals("7.460", text("format(7.46, '0.000')"))
        assertEquals("0", text("format(-0.4, '0')"), "no minus sign in front of zero")
        assertEquals("2.4", text("format(240, 'pressure')"))
        evaluator.formats.settings = FormatSettings(
            speedUnit = FormatSettings.MPH,
            distanceUnit = FormatSettings.MILES,
            temperatureUnit = FormatSettings.FAHRENHEIT,
        )
        assertEquals("56", text("format(vehicle.speed, 'speed')"))
        assertEquals("mph", text("unit(vehicle.speed)"))
        assertEquals("261", text("format(420400, 'distance')"))
        assertEquals("26", text("format(-3.5, 'temperature')"))
        assertEquals("35", text("format(240, 'pressure')"))
        evaluator.formats.settings = FormatSettings()
    }

    @Test
    fun templatesBuildTexts() {
        fun render(text: String): Cell {
            evaluator.evaluateText(Template.parse(text), scope, result)
            return result
        }
        assertEquals("Speed", render("Speed").text)
        assertEquals("90 km/h", render("{{ format(vehicle.speed, 'speed') }} {{ unit(vehicle.speed) }}").text)
        assertEquals("10 %", render("{{ round(vehicle.fuel.level * 100) }} %").text)
        assertEquals("2.667", render("{{ aspect }}").text, "a number without a format gets up to three decimals")
        assertEquals("on: true", render("on: {{ system.bluetooth.connected }}").text)
        assertEquals(Status.STALE, render("{{ vehicle.rpm }} rpm").status)
        assertEquals("2000 rpm", result.text)
        assertEquals(Kind.NONE, render("Range {{ format(vehicle.range, 'distance') }} km").kind, "a hole makes the whole text missing")
        assertEquals(Status.UNAVAILABLE, result.status)
        assertEquals(Kind.NONE, render("{{ system.time }}").kind, "a time needs a format")
        assertEquals(Status.ERROR, result.status)

        val single = Template.parse("{{ vehicle.fuel.level <= 0.12 }}")
        assertNotNull(single.single)
        assertTrue(single.hasBindings)
        assertNull(Template.parse("x {{ pressed }}").single)
        assertNull(Template.parse("plain").single)
        assertFalse(Template.parse("plain").hasBindings)
        assertEquals(3, assertFailsWith<ExprSyntaxError> { Template.parse("ab {{ 1 +") }.offset)
        assertEquals(10, assertFailsWith<ExprSyntaxError> { Template.parse("ab {{ 1 + }}") }.offset)
    }

    @Test
    fun refusesWhatIsNotAnExpression() {
        assertEquals("expr.empty", syntaxError("  ").code)
        assertEquals(4, syntaxError("1 + ").offset)
        assertEquals(2, syntaxError("1 1").offset)
        assertEquals("expr.unknownFunction", syntaxError("sqrt(2)").code)
        assertEquals("expr.arguments", syntaxError("round()").code)
        assertEquals("expr.arguments", syntaxError("round(1, 2)").code)
        assertEquals("expr.arguments", syntaxError("min(1)").code)
        assertEquals("expr.arguments", syntaxError("available(1 + 2)").code)
        assertEquals("expr.arguments", syntaxError("format(vehicle.speed, vehicle.style)").code)
        val style = syntaxError("format(vehicle.speed, 'furlongs')")
        assertEquals("expr.unknownStyle", style.code)
        assertEquals(22, style.offset)
        assertEquals("expr.syntax", syntaxError("a = 1").code)
        assertEquals("expr.syntax", syntaxError("1 < 2 < 3").code)
        assertEquals("expr.syntax", syntaxError("'open").code)
        assertEquals("expr.syntax", syntaxError("(1 + 2").code)
        assertEquals("expr.syntax", syntaxError("a ? 1").code)
        assertEquals("expr.syntax", syntaxError("vehicle.").code)
        assertEquals("expr.syntax", syntaxError("1234567890123456").code)
        assertEquals("expr.syntax", syntaxError("a; b").code)
        assertEquals("expr.syntax", syntaxError("12px").code)
        assertEquals("expr.tooLong", syntaxError("1" + " + 1".repeat(200)).code)
        assertEquals("expr.tooDeep", syntaxError("(".repeat(40) + "1" + ")".repeat(40)).code)
        assertEquals("expr.tooDeep", syntaxError("-".repeat(40) + "x").code)
        assertEquals("expr.tooDeep", syntaxError("round(".repeat(40) + "1" + ")".repeat(40)).code)
    }

    @Test
    fun reportsPositionsInsideALongerText() {
        val e = assertFailsWith<ExprSyntaxError> { ExprParser.parse("1 + ", baseOffset = 100) }
        assertEquals(104, e.offset)
        val parsed = ExprParser.parse("a.b + c", baseOffset = 10) as Binary
        assertEquals(14, parsed.offset)
        assertEquals(10, parsed.left.offset)
        assertEquals(16, parsed.right.offset)
        assertEquals("a.b", (parsed.left as PathRef).text)
    }

    @Test
    fun deepExpressionsGetTheStackTheyNeed() {
        // Right-nested additions need one cell more per level.
        var text = "1"
        repeat(30) { text = "1 + ($text)" }
        val expr = ExprParser.parse(text)
        assertEquals(31, expr.stackNeed)
        assertEquals(31.0, number(text))
        val wide = "max(" + (1..60).joinToString(",") + ")"
        assertEquals(60.0, number(wide))
    }

    @Test
    fun checksKindsBeforeAThemeRuns() {
        val kinds = PathKinds { path ->
            when (path.text) {
                "vehicle.speed", "vehicle.fuel.level" -> Kind.NUMBER
                "media.title" -> Kind.TEXT
                "pressed" -> Kind.BOOL
                "system.time" -> Kind.INSTANT
                "vehicle.warnings" -> Kind.LIST
                else -> ExprChecker.ANY
            }
        }
        val problems = ArrayList<String>()
        val checker = ExprChecker(kinds) { code, problem, offset -> problems.add("$code@$offset $problem") }
        fun check(text: String): Int {
            problems.clear()
            return checker.check(ExprParser.parse(text))
        }
        assertEquals(Kind.NUMBER, check("vehicle.speed * 3.6 + props.offset"))
        assertTrue(problems.isEmpty())
        assertEquals(Kind.BOOL, check("vehicle.fuel.level <= 0.12 && !pressed"))
        assertTrue(problems.isEmpty())
        assertEquals(Kind.TEXT, check("format(system.time, 'time')"))
        assertTrue(problems.isEmpty())
        assertEquals(ExprChecker.ANY, check("first(vehicle.warnings).text"))
        assertTrue(problems.isEmpty())
        assertEquals(Kind.NUMBER, check("props.level ?? 0"))
        assertTrue(problems.isEmpty())
        assertEquals(Kind.TEXT, check("pressed ? 'a' : props.label"))
        assertTrue(problems.isEmpty())

        check("media.title * 2")
        assertEquals(listOf("expr.kind@0 '*' needs a number, not a text"), problems)
        check("!vehicle.speed")
        assertEquals(1, problems.size)
        check("format(vehicle.speed, 'time')")
        assertEquals(listOf("expr.kind@7 The format style 'time' needs a time, not a number"), problems)
        check("count(vehicle.speed)")
        assertEquals(1, problems.size)
        check("vehicle.speed == media.title")
        assertEquals(1, problems.size)
        check("vehicle.warnings == vehicle.warnings")
        assertEquals(1, problems.size)
        check("media.title < 3")
        assertEquals(1, problems.size)
        check("pressed ? 1 : 'x'")
        assertEquals(1, problems.size)
        check("vehicle.speed ?? 'none'")
        assertEquals(1, problems.size)
        check("round(media.title)")
        assertEquals(1, problems.size)

        problems.clear()
        checker.require(ExprParser.parse("vehicle.speed"), Kind.BOOL, "A condition")
        assertEquals(listOf("expr.kind@0 A condition must be true or false, but this expression gives a number"), problems)
        problems.clear()
        checker.require(ExprParser.parse("props.warn"), Kind.BOOL, "A condition")
        assertTrue(problems.isEmpty())
    }
}
