package org.opendashboard.engine.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame

class TextBasicsTest {
    private val decimal = Decimal()

    private fun fixed(value: Double, decimals: Int): String {
        val sb = StringBuilder()
        return if (decimal.appendFixed(sb, value, decimals)) sb.toString() else "(none)"
    }

    private fun short(value: Double): String {
        val sb = StringBuilder()
        return if (decimal.appendShort(sb, value)) sb.toString() else "(none)"
    }

    @Test
    fun writesFixedDecimals() {
        assertEquals("0", fixed(0.0, 0))
        assertEquals("87", fixed(87.4, 0))
        assertEquals("88", fixed(87.5, 0))
        assertEquals("-88", fixed(-87.5, 0))
        assertEquals("0", fixed(-0.2, 0))
        assertEquals("0.0", fixed(-0.04, 1))
        assertEquals("-0.1", fixed(-0.05, 1))
        assertEquals("7.50", fixed(7.5, 2))
        assertEquals("0.007", fixed(0.0069, 3))
        assertEquals("1234567.000000000", fixed(1234567.0, 9))
        assertEquals("9007199254740991", fixed(9007199254740991.0, 0))
    }

    @Test
    fun refusesWhatCannotBeWrittenExactly() {
        assertEquals("(none)", fixed(Double.NaN, 0))
        assertEquals("(none)", fixed(Double.POSITIVE_INFINITY, 2))
        assertEquals("(none)", fixed(1e300, 0))
        assertEquals("(none)", fixed(1e15, 3))
        val sb = StringBuilder("x")
        assertFalse(decimal.appendShort(sb, Double.NEGATIVE_INFINITY))
        assertEquals("x", sb.toString())
    }

    @Test
    fun writesShortNumbers() {
        assertEquals("87", short(87.0))
        assertEquals("7.5", short(7.5))
        assertEquals("0.3", short(0.1 + 0.2))
        assertEquals("2.667", short(8.0 / 3.0))
        assertEquals("-0.25", short(-0.25))
        assertEquals("0", short(0.0004))
        assertEquals("100", short(100.0))
        assertEquals("1000000", short(1e6))
    }

    @Test
    fun roundsHalfAwayFromZero() {
        assertEquals(3.0, Decimal.round(2.5))
        assertEquals(-3.0, Decimal.round(-2.5))
        assertEquals(2.0, Decimal.round(2.4))
        assertEquals(0.0, Decimal.round(0.4))
    }

    @Test
    fun changesCaseOfTheSupportedScripts() {
        assertEquals("SPEED", CaseMap.upper("Speed"))
        assertEquals("range", CaseMap.lower("RANGE"))
        assertEquals("STRASSE", CaseMap.upper("Straße"))
        assertEquals("ÀÉÎÕÜ ÑÇØÞ", CaseMap.upper("àéîõü ñçøþ"))
        assertEquals("÷×", CaseMap.upper("÷×"))
        assertEquals("ŁÓDŹ ŽLUŤOUČKÝ ŐŰ", CaseMap.upper("łódź žluťoučký őű"))
        assertEquals("łódź žluťoučký őű", CaseMap.lower("ŁÓDŹ ŽLUŤOUČKÝ ŐŰ"))
        assertEquals("ΑΘΉΝΑ ΟΔΌΣ", CaseMap.upper("Αθήνα οδός"))
        assertEquals("αθήνα οδόσ", CaseMap.lower("ΑΘΉΝΑ ΟΔΌΣ"))
        assertEquals("МОСКВА ЁЛКА", CaseMap.upper("Москва ёлка"))
        assertEquals("київ їжак", CaseMap.lower("КИЇВ ЇЖАК"))
        assertEquals("東京 12:47 😀", CaseMap.upper("東京 12:47 😀"))
    }

    @Test
    fun returnsTheSameTextWhenNothingChanges() {
        val text = "RANGE 420"
        assertSame(text, CaseMap.upper(text))
    }
}
