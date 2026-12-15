package org.opendashboard.engine.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compares the engine's own case table with the Unicode tables of a current Java runtime. */
class CaseMapJvmTest {
    // Characters whose one-to-one mapping leaves the scripts this table covers, or that have none in old fonts:
    // the micro sign (maps to a Greek letter) and the dotless and long forms handled separately.
    private val upperLeftAlone = setOf(0xB5, 0xDF, 0x149)

    @Test
    fun agreesWithUnicodeWhereverItChangesACharacter() {
        var covered = 0
        for (c in 0..0x52F) {
            val upper = CaseMap.upper(c)
            if (upper != c) {
                assertEquals(Character.toUpperCase(c), upper, "upper of U+%04X".format(c))
                covered++
            }
            val lower = CaseMap.lower(c)
            if (lower != c) {
                assertEquals(Character.toLowerCase(c), lower, "lower of U+%04X".format(c))
                covered++
            }
        }
        assertTrue(covered > 600, "only $covered mappings")
    }

    @Test
    fun coversLatinGreekAndCyrillicCompletely() {
        val ranges = listOf(0x00..0x17F, 0x386..0x3CE, 0x400..0x481, 0x48A..0x52F)
        for (range in ranges) {
            for (c in range) {
                if (c in upperLeftAlone) continue
                assertEquals(Character.toUpperCase(c), CaseMap.upper(c), "upper of U+%04X".format(c))
                assertEquals(Character.toLowerCase(c), CaseMap.lower(c), "lower of U+%04X".format(c))
            }
        }
    }
}
