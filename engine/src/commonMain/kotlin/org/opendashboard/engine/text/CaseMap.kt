package org.opendashboard.engine.text

/**
 * Upper and lower case, decided by the engine.
 *
 * The platforms' own case conversion depends on the Unicode tables each runtime ships, and Android 4.x ships
 * old ones. A text changed by `case: "upper"` is measured and placed by the engine, so it has to be the same
 * text everywhere. This table covers the scripts version 1 lays out itself and that have case: basic Latin,
 * Latin-1, Latin Extended-A, Greek and Cyrillic. Characters outside it are left unchanged.
 *
 * Rules are context-free and independent of language: the Greek final sigma is not chosen by position, and
 * the Turkish dotted and dotless i follow the general rule. The sharp s becomes "SS" in upper case.
 */
object CaseMap {
    fun upper(codePoint: Int): Int {
        val c = codePoint
        return when {
            c < 0x80 -> if (c in 0x61..0x7A) c - 0x20 else c
            c < 0x100 -> when {
                c in 0xE0..0xFE && c != 0xF7 -> c - 0x20
                c == 0xFF -> 0x178
                else -> c
            }

            c < 0x180 -> when {
                c == 0x131 -> 0x49
                c == 0x17F -> 0x53
                c in 0x100..0x137 || c in 0x14A..0x177 -> if (c and 1 == 1) c - 1 else c
                c in 0x139..0x148 || c in 0x179..0x17E -> if (c and 1 == 0) c - 1 else c
                else -> c
            }

            c in 0x370..0x3FF -> when {
                c in 0x3B1..0x3C1 || c in 0x3C3..0x3CB -> c - 0x20
                c == 0x3C2 -> 0x3A3
                c == 0x3AC -> 0x386
                c in 0x3AD..0x3AF -> c - 0x25
                c == 0x3CC -> 0x38C
                c == 0x3CD || c == 0x3CE -> c - 0x3F
                else -> c
            }

            c in 0x400..0x52F -> when {
                c in 0x430..0x44F -> c - 0x20
                c in 0x450..0x45F -> c - 0x50
                c in 0x460..0x481 || c in 0x48A..0x4BF || c in 0x4D0..0x52F -> if (c and 1 == 1) c - 1 else c
                c in 0x4C1..0x4CE -> if (c and 1 == 0) c - 1 else c
                c == 0x4CF -> 0x4C0
                else -> c
            }

            else -> c
        }
    }

    fun lower(codePoint: Int): Int {
        val c = codePoint
        return when {
            c < 0x80 -> if (c in 0x41..0x5A) c + 0x20 else c
            c < 0x100 -> if (c in 0xC0..0xDE && c != 0xD7) c + 0x20 else c
            c < 0x180 -> when {
                c == 0x130 -> 0x69
                c == 0x178 -> 0xFF
                c in 0x100..0x137 || c in 0x14A..0x177 -> if (c and 1 == 0) c + 1 else c
                c in 0x139..0x148 || c in 0x179..0x17E -> if (c and 1 == 1) c + 1 else c
                else -> c
            }

            c in 0x370..0x3FF -> when {
                c in 0x391..0x3A1 || c in 0x3A3..0x3AB -> c + 0x20
                c == 0x386 -> 0x3AC
                c in 0x388..0x38A -> c + 0x25
                c == 0x38C -> 0x3CC
                c == 0x38E || c == 0x38F -> c + 0x3F
                else -> c
            }

            c in 0x400..0x52F -> when {
                c in 0x410..0x42F -> c + 0x20
                c in 0x400..0x40F -> c + 0x50
                c in 0x460..0x481 || c in 0x48A..0x4BF || c in 0x4D0..0x52F -> if (c and 1 == 0) c + 1 else c
                c in 0x4C1..0x4CE -> if (c and 1 == 1) c + 1 else c
                c == 0x4C0 -> 0x4CF
                else -> c
            }

            else -> c
        }
    }

    fun upper(text: String): String = convert(text, true)

    fun lower(text: String): String = convert(text, false)

    private fun convert(text: String, toUpper: Boolean): String {
        // Most texts are already in the wanted case or have none: find the first character that changes.
        var i = 0
        while (i < text.length) {
            val c = text[i].code
            if (c == 0xDF && toUpper) break
            if ((if (toUpper) upper(c) else lower(c)) != c) break
            i++
        }
        if (i == text.length) return text
        val sb = StringBuilder(text.length + 2)
        sb.append(text, 0, i)
        while (i < text.length) {
            // Every character with a case lies in the basic plane, so surrogate pairs pass through unchanged.
            val c = text[i].code
            if (c == 0xDF && toUpper) {
                sb.append("SS")
            } else {
                sb.append((if (toUpper) upper(c) else lower(c)).toChar())
            }
            i++
        }
        return sb.toString()
    }
}
