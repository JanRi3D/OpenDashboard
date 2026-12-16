package org.opendashboard.engine.layout

/** A font file the engine cannot use. [problem] is a complete sentence without the final full stop. */
class FontError(val problem: String) : Exception(problem)

/**
 * Reads from a font file (TrueType or OpenType, one face per file) what the engine needs to place text itself:
 * which glyph stands for a character, how wide it is, how much two neighbours move together (pair kerning),
 * and the heights that define a line.
 *
 * The engine decides text positions from these numbers and from nothing else. That is why a text is as wide
 * in the Studio as on a head unit with Android 4.2, whose own text engine knows no kerning and no letter
 * spacing (decision records 0009 and 0018).
 *
 * A font file from a downloaded theme is untrusted. Every read is checked against the file's length, every
 * loop is bounded by a count from the file that is at most 65,535, and nothing here follows a pointer twice.
 * A broken file is refused in the constructor with a [FontError]; after that, no method throws.
 *
 * Not read: glyph outlines, ligatures, contextual positioning, mark positioning, variable-font axes.
 */
class FontFile(private val b: ByteArray) {
    val unitsPerEm: Int

    /** Height above the baseline, in font units. */
    val ascent: Int

    /** Depth below the baseline, in font units, as a positive number. */
    val descent: Int

    /** Extra space between two lines that the font asks for, in font units. */
    val lineGap: Int

    val capHeight: Int
    val xHeight: Int
    val glyphCount: Int
    val hasTrueTypeOutlines: Boolean
    val hasCffOutlines: Boolean

    /** A variable font is read as its default instance only; themes ship one static file per weight. */
    val isVariable: Boolean

    /** Where pair kerning comes from: "GPOS", "kern", or "" when the font has none. */
    val kerningSource: String

    private val tableOffsets = HashMap<String, Int>()
    private val tableLengths = HashMap<String, Int>()

    private val hmtx: Int
    private val hMetricCount: Int
    private val cmapOffset: Int
    private val cmapFormat: Int
    private val cmapSegments: Int
    private val glyphCache = IntArray(0x300) { -1 }

    // Pair kerning from GPOS: the pair-adjustment subtables of the `kern` feature, grouped by lookup.
    // Subtable k of lookup n is pairSubtables[lookupFirst[n] + k]; the values are offsets into the file.
    private val pairSubtables: IntArray
    private val lookupFirst: IntArray

    // Pair kerning from the older kern table: offsets of its usable format 0 subtables.
    private val kernSubtables: IntArray

    // A small direct-mapped cache of kerning answers, so that a repeated text costs one array read per pair.
    private val cacheKeys = IntArray(CACHE_SIZE)
    private val cacheValues = IntArray(CACHE_SIZE) { EMPTY }

    init {
        if (b.size < 12) throw FontError("The file is too short to be a font")
        val version = u32(0)
        when (version) {
            0x00010000, 0x74727565 -> {} // TrueType outlines ("true" on old Apple fonts)
            0x4F54544F -> {} // "OTTO": OpenType with CFF outlines
            0x74746366 -> throw FontError("Font collections (.ttc) are not supported; use one file per font")
            0x774F4646, 0x774F4632 -> throw FontError("Web fonts (.woff, .woff2) are not supported; use the .ttf or .otf file")
            else -> throw FontError("The file is not a TrueType or OpenType font")
        }
        val tableCount = u16(4)
        if (tableCount == 0 || tableCount > MAX_TABLES) throw FontError("The font's table directory is damaged")
        for (i in 0 until tableCount) {
            val p = 12 + 16 * i
            val tag = charArrayOf(u8(p).toChar(), u8(p + 1).toChar(), u8(p + 2).toChar(), u8(p + 3).toChar()).concatToString()
            val offset = u32(p + 8)
            val length = u32(p + 12)
            if (offset < 0 || length < 0 || offset > b.size || length > b.size - offset) {
                throw FontError("The font's table '$tag' lies outside the file")
            }
            tableOffsets[tag] = offset
            tableLengths[tag] = length
        }

        val head = table("head", 54)
        unitsPerEm = u16(head + 18)
        if (unitsPerEm < 16 || unitsPerEm > 16384) throw FontError("The font states an impossible size of its design grid")
        glyphCount = u16(table("maxp", 6) + 4)
        if (glyphCount == 0) throw FontError("The font contains no glyphs")

        val hhea = table("hhea", 36)
        hMetricCount = u16(hhea + 34)
        if (hMetricCount == 0 || hMetricCount > glyphCount) throw FontError("The font's width table is damaged")
        hmtx = table("hmtx", 4 * hMetricCount)

        // Line heights. A font states them up to three times and the platforms disagree about which set
        // counts (Phase 0 report, 5.6), so the engine fixes the choice: the hhea set, or the typographic
        // set when the font's own flag asks for it.
        var ascender = s16(hhea + 4)
        var descender = -s16(hhea + 6)
        var gap = s16(hhea + 8)
        var cap = 0
        var xh = 0
        val os2 = tableOffsets["OS/2"]
        val os2Length = tableLengths["OS/2"] ?: 0
        if (os2 != null && os2Length >= 78) {
            val useTypoMetrics = u16(os2 + 62) and 0x80 != 0
            if (useTypoMetrics) {
                ascender = s16(os2 + 68)
                descender = -s16(os2 + 70)
                gap = s16(os2 + 72)
            }
            if (u16(os2) >= 2 && os2Length >= 90) {
                xh = s16(os2 + 86)
                cap = s16(os2 + 88)
            }
        }
        if (ascender + descender <= 0) throw FontError("The font states no usable line height")
        ascent = ascender
        descent = descender
        lineGap = if (gap < 0) 0 else gap
        capHeight = cap
        xHeight = xh

        hasTrueTypeOutlines = tableOffsets.containsKey("glyf") && tableOffsets.containsKey("loca")
        hasCffOutlines = tableOffsets.containsKey("CFF ") || tableOffsets.containsKey("CFF2")
        if (!hasTrueTypeOutlines && !hasCffOutlines) throw FontError("The font contains no outlines")
        isVariable = tableOffsets.containsKey("fvar")

        // Character map: prefer the full Unicode table, then the basic one.
        val cmap = table("cmap", 4)
        val cmapEnd = cmap + (tableLengths["cmap"] ?: 0)
        var best = 0
        var bestRank = -1
        val encodingCount = u16(cmap + 2)
        for (i in 0 until encodingCount) {
            val p = cmap + 4 + 8 * i
            val platform = u16(p)
            val encoding = u16(p + 2)
            val relative = u32(p + 4)
            if (relative < 0 || relative > cmapEnd - cmap - 4) continue
            val sub = cmap + relative
            val format = u16(sub)
            val rank = when {
                format == 12 && (platform == 3 && encoding == 10 || platform == 0) -> 4
                format == 4 && platform == 3 && encoding == 1 -> 3
                format == 4 && platform == 0 -> 2
                else -> -1
            }
            if (rank > bestRank) {
                bestRank = rank
                best = sub
            }
        }
        if (bestRank < 0) throw FontError("The font has no Unicode character map")
        cmapOffset = best
        cmapFormat = u16(best)
        if (cmapFormat == 12) {
            val groups = u32(best + 12)
            if (groups < 0 || groups > (cmapEnd - best - 16) / 12) throw FontError("The font's character map is damaged")
            cmapSegments = groups
        } else {
            val segments = u16(best + 6) / 2
            // Four parallel arrays of segCount entries plus one padding entry must lie inside the table.
            if (segments == 0 || best + 16 + 8 * segments > cmapEnd) throw FontError("The font's character map is damaged")
            cmapSegments = segments
        }

        // Pair kerning (decision record 0018): the GPOS `kern` feature if the font has one, else the kern table.
        val positioning = findPairLookups()
        if (positioning != null) {
            pairSubtables = positioning.first
            lookupFirst = positioning.second
            kernSubtables = IntArray(0)
            kerningSource = "GPOS"
        } else {
            pairSubtables = IntArray(0)
            lookupFirst = IntArray(1)
            kernSubtables = findKernSubtables()
            kerningSource = if (kernSubtables.isEmpty()) "" else "kern"
        }
    }

    // ---- reading ----

    private fun u8(p: Int): Int {
        if (p < 0 || p >= b.size) throw FontError("The font file is damaged: a table points outside the file")
        return b[p].toInt() and 0xFF
    }

    private fun u16(p: Int): Int {
        if (p < 0 || p + 1 >= b.size) throw FontError("The font file is damaged: a table points outside the file")
        return ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF)
    }

    private fun s16(p: Int): Int = (u16(p) shl 16) shr 16

    /** A 32-bit number. Values above 2^31 come out negative, which every caller treats as out of range. */
    private fun u32(p: Int): Int = (u16(p) shl 16) or u16(p + 2)

    private fun table(tag: String, minLength: Int): Int {
        val offset = tableOffsets[tag] ?: throw FontError("The font has no '$tag' table")
        if ((tableLengths[tag] ?: 0) < minLength) throw FontError("The font's '$tag' table is too short")
        return offset
    }

    // ---- characters and widths ----

    /** The glyph for a character, or 0 (the font's "missing" glyph) when the font does not have it. */
    fun glyph(codePoint: Int): Int {
        if (codePoint < 0) return 0
        if (codePoint < glyphCache.size) {
            val cached = glyphCache[codePoint]
            if (cached >= 0) return cached
            val g = lookup(codePoint)
            glyphCache[codePoint] = g
            return g
        }
        return lookup(codePoint)
    }

    private fun lookup(c: Int): Int {
        val g = try {
            if (cmapFormat == 12) lookup12(c) else lookup4(c)
        } catch (e: FontError) {
            0
        }
        return if (g < glyphCount) g else 0
    }

    private fun lookup12(c: Int): Int {
        val t = cmapOffset
        var lo = 0
        var hi = cmapSegments - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val g = t + 16 + 12 * mid
            val start = u32(g)
            val end = u32(g + 4)
            when {
                c < start -> hi = mid - 1
                c > end -> lo = mid + 1
                else -> return (u32(g + 8) + (c - start)) and 0xFFFF
            }
        }
        return 0
    }

    private fun lookup4(c: Int): Int {
        if (c > 0xFFFF) return 0
        val t = cmapOffset
        val segments = cmapSegments
        val ends = t + 14
        val starts = ends + 2 * segments + 2
        val deltas = starts + 2 * segments
        val rangeOffsets = deltas + 2 * segments
        var lo = 0
        var hi = segments - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (u16(ends + 2 * mid) < c) lo = mid + 1 else hi = mid
        }
        if (u16(ends + 2 * lo) < c || u16(starts + 2 * lo) > c) return 0
        val rangeOffset = u16(rangeOffsets + 2 * lo)
        if (rangeOffset == 0) return (c + u16(deltas + 2 * lo)) and 0xFFFF
        val g = u16(rangeOffsets + 2 * lo + rangeOffset + 2 * (c - u16(starts + 2 * lo)))
        return if (g == 0) 0 else (g + u16(deltas + 2 * lo)) and 0xFFFF
    }

    /** Whether the font has a glyph of its own for this character. */
    fun hasGlyph(codePoint: Int): Boolean = glyph(codePoint) != 0

    /** The width a glyph occupies, in font units. */
    fun advance(glyph: Int): Int {
        if (glyph < 0 || glyph >= glyphCount) return 0
        // Glyphs past the last full entry share the width of that entry (the usual saving for fixed-width runs).
        val index = if (glyph < hMetricCount) glyph else hMetricCount - 1
        return ((b[hmtx + 4 * index].toInt() and 0xFF) shl 8) or (b[hmtx + 4 * index + 1].toInt() and 0xFF)
    }

    /**
     * How wide the platform draws a character this font lacks, as a share of the font size. Whoever paints sets it,
     * because the platform then takes another font of its own. Without it, the font's "missing" glyph counts.
     */
    var foreignWidth: ((Int) -> Double)? = null
        set(value) {
            field = value
            foreign.clear()
        }

    private val foreign = HashMap<Int, Int>()

    /** The width of a character this font lacks, in font units. */
    internal fun foreignAdvance(codePoint: Int): Int {
        val measure = foreignWidth ?: return advance(0)
        foreign[codePoint]?.let { return it }
        if (foreign.size >= MOST_FOREIGN) foreign.clear()
        val share = measure(codePoint)
        val width = if (share >= 0.0 && share < 8.0) (share * unitsPerEm + 0.5).toInt() else advance(0)
        foreign[codePoint] = width
        return width
    }

    /** The widest of the ten digits: the cell every digit gets under `digits: "tabular"`. */
    val digitAdvance: Int by lazy {
        var widest = 0
        for (c in 48..57) widest = maxOf(widest, advance(glyph(c)))
        widest
    }

    // ---- pair kerning ----

    /**
     * How far the glyph [right] moves towards (negative) or away from (positive) the glyph [left] in front of
     * it, in font units. 0 when the font has no rule for the pair.
     */
    fun kerning(left: Int, right: Int): Int {
        if (kerningSource.isEmpty()) return 0
        if (left < 0 || right < 0 || left > 0xFFFF || right > 0xFFFF) return 0
        val key = (left shl 16) or right
        val slot = (key * -1640531527) ushr (32 - CACHE_BITS)
        if (cacheKeys[slot] == key) {
            val cached = cacheValues[slot]
            if (cached != EMPTY) return cached
        }
        val value = try {
            if (kernSubtables.isEmpty()) positioningKerning(left, right) else tableKerning(left, right)
        } catch (e: FontError) {
            0
        }
        cacheKeys[slot] = key
        cacheValues[slot] = value
        return value
    }

    /**
     * Finds the pair-adjustment subtables the `kern` feature uses. Returns null when the font has no such
     * feature, in which case the older kern table is consulted instead.
     *
     * Which language system applies is a fixed rule, never a property of the device or the text: the default
     * language system of the script `DFLT`, else of `latn`, else of the first script the font lists.
     */
    private fun findPairLookups(): Pair<IntArray, IntArray>? {
        val gpos = tableOffsets["GPOS"] ?: return null
        if ((tableLengths["GPOS"] ?: 0) < 10) return null
        try {
            if (u16(gpos) != 1) return null
            val scripts = gpos + u16(gpos + 4)
            val features = gpos + u16(gpos + 6)
            val lookups = gpos + u16(gpos + 8)

            val scriptCount = u16(scripts)
            var languageSystem = 0
            for (wanted in 0 until 3) {
                for (i in 0 until scriptCount) {
                    val record = scripts + 2 + 6 * i
                    val matches = when (wanted) {
                        0 -> tagAt(record, "DFLT")
                        1 -> tagAt(record, "latn")
                        else -> i == 0
                    }
                    if (!matches) continue
                    val script = scripts + u16(record + 4)
                    val default = u16(script)
                    if (default != 0) languageSystem = script + default
                    break
                }
                if (languageSystem != 0) break
            }
            if (languageSystem == 0) return null

            // The lookups of every `kern` feature of that language system, in the order of the lookup list.
            val featureCount = u16(features)
            val lookupCount = u16(lookups)
            val used = BooleanArray(lookupCount)
            var found = false
            for (i in 0 until u16(languageSystem + 4)) {
                val featureIndex = u16(languageSystem + 6 + 2 * i)
                if (featureIndex >= featureCount) continue
                val record = features + 2 + 6 * featureIndex
                if (!tagAt(record, "kern")) continue
                found = true
                val feature = features + u16(record + 4)
                for (k in 0 until u16(feature + 2)) {
                    val lookupIndex = u16(feature + 4 + 2 * k)
                    if (lookupIndex < lookupCount) used[lookupIndex] = true
                }
            }
            if (!found) return null

            val subtables = ArrayList<Int>()
            val first = ArrayList<Int>()
            for (n in 0 until lookupCount) {
                if (!used[n]) continue
                val lookup = lookups + u16(lookups + 2 + 2 * n)
                val type = u16(lookup)
                if (type != PAIR_ADJUSTMENT && type != EXTENSION) continue
                first.add(subtables.size)
                for (s in 0 until u16(lookup + 4)) {
                    var subtable = lookup + u16(lookup + 6 + 2 * s)
                    if (type == EXTENSION) {
                        // An extension record only carries a wider offset to the real subtable.
                        if (u16(subtable) != 1 || u16(subtable + 2) != PAIR_ADJUSTMENT) continue
                        val far = u32(subtable + 4)
                        if (far < 0) continue
                        subtable += far
                    }
                    val format = u16(subtable)
                    if (format != 1 && format != 2) continue
                    if (subtables.size >= MAX_PAIR_SUBTABLES) throw FontError("The font has more kerning tables than the engine reads")
                    subtables.add(subtable)
                }
            }
            first.add(subtables.size)
            return Pair(subtables.toIntArray(), first.toIntArray())
        } catch (e: FontError) {
            throw FontError("The font's kerning (GPOS) is damaged")
        }
    }

    private fun tagAt(p: Int, tag: String): Boolean {
        for (k in 0 until 4) if (u8(p + k) != tag[k].code) return false
        return true
    }

    private fun positioningKerning(left: Int, right: Int): Int {
        var total = 0
        // Every lookup of the feature applies in turn. Within one lookup, the first subtable that has a rule
        // for the pair decides, which is how a font puts exceptions in front of its class-based rules.
        for (n in 0 until lookupFirst.size - 1) {
            for (k in lookupFirst[n] until lookupFirst[n + 1]) {
                val subtable = pairSubtables[k]
                val coverage = coverageIndex(subtable + u16(subtable + 2), left)
                if (coverage < 0) continue
                val format1 = u16(subtable + 4)
                val format2 = u16(subtable + 6)
                val recordSize = 2 * (bitCount(format1) + bitCount(format2))
                // The horizontal advance sits after the two placement values, if those are present.
                val advanceAt = if (format1 and 0x4 != 0) 2 * bitCount(format1 and 0x3) else -1
                if (u16(subtable) == 1) {
                    if (coverage >= u16(subtable + 8)) continue
                    val pairSet = subtable + u16(subtable + 10 + 2 * coverage)
                    val size = 2 + recordSize
                    var lo = 0
                    var hi = u16(pairSet) - 1
                    var hit = -1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val second = u16(pairSet + 2 + size * mid)
                        when {
                            second < right -> lo = mid + 1
                            second > right -> hi = mid - 1
                            else -> {
                                hit = pairSet + 2 + size * mid + 2
                                break
                            }
                        }
                    }
                    if (hit < 0) continue
                    if (advanceAt >= 0) total += s16(hit + advanceAt)
                    break
                } else {
                    val class1 = classOf(subtable + u16(subtable + 8), left)
                    val class2 = classOf(subtable + u16(subtable + 10), right)
                    val class2Count = u16(subtable + 14)
                    if (class1 >= u16(subtable + 12) || class2 >= class2Count) continue
                    if (advanceAt >= 0) total += s16(subtable + 16 + (class1 * class2Count + class2) * recordSize + advanceAt)
                    break
                }
            }
        }
        return total
    }

    private fun bitCount(value: Int): Int {
        var v = value and 0xFF
        var n = 0
        while (v != 0) {
            n += v and 1
            v = v ushr 1
        }
        return n
    }

    /** Position of [glyph] in a coverage table, or -1 when the table does not list it. */
    private fun coverageIndex(coverage: Int, glyph: Int): Int {
        val count = u16(coverage + 2)
        var lo = 0
        var hi = count - 1
        if (u16(coverage) == 1) {
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val g = u16(coverage + 4 + 2 * mid)
                when {
                    g < glyph -> lo = mid + 1
                    g > glyph -> hi = mid - 1
                    else -> return mid
                }
            }
            return -1
        }
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val r = coverage + 4 + 6 * mid
            when {
                u16(r + 2) < glyph -> lo = mid + 1
                u16(r) > glyph -> hi = mid - 1
                else -> return u16(r + 4) + glyph - u16(r)
            }
        }
        return -1
    }

    /** The class a class-definition table gives [glyph]; glyphs it does not mention are in class 0. */
    private fun classOf(classDef: Int, glyph: Int): Int {
        if (u16(classDef) == 1) {
            val start = u16(classDef + 2)
            val index = glyph - start
            return if (index >= 0 && index < u16(classDef + 4)) u16(classDef + 6 + 2 * index) else 0
        }
        var lo = 0
        var hi = u16(classDef + 2) - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val r = classDef + 4 + 6 * mid
            when {
                u16(r + 2) < glyph -> lo = mid + 1
                u16(r) > glyph -> hi = mid - 1
                else -> return u16(r + 4)
            }
        }
        return 0
    }

    /** The horizontal format 0 subtables of the older kern table. */
    private fun findKernSubtables(): IntArray {
        val kern = tableOffsets["kern"] ?: return IntArray(0)
        val length = tableLengths["kern"] ?: 0
        if (length < 4) return IntArray(0)
        val found = ArrayList<Int>()
        try {
            // Only the common layout with 16-bit headers. Apple's variant with 32-bit headers is not read.
            if (u16(kern) != 0) return IntArray(0)
            val end = kern + length
            var p = kern + 4
            for (i in 0 until minOf(u16(kern + 2), MAX_KERN_SUBTABLES)) {
                if (p + 6 > end) break
                val subLength = u16(p + 2)
                val coverage = u16(p + 4)
                val format = coverage ushr 8
                // Bit 0: horizontal. Bit 1: minimum values, bit 2: across the line; neither is pair kerning.
                val usable = format == 0 && coverage and 0x1 != 0 && coverage and 0x6 == 0
                var size = subLength
                if (format == 0) {
                    if (p + 14 > end) break
                    val pairs = u16(p + 6)
                    // A table too large for its 16-bit length field states a wrong length; the pair count is right.
                    size = 14 + 6 * pairs
                    if (p + size > end) break
                    if (usable && pairs > 0) found.add(p)
                }
                if (size < 6) break
                p += size
            }
        } catch (e: FontError) {
            throw FontError("The font's kerning (kern) is damaged")
        }
        return found.toIntArray()
    }

    private fun tableKerning(left: Int, right: Int): Int {
        var total = 0
        for (subtable in kernSubtables) {
            var lo = 0
            var hi = u16(subtable + 6) - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val pair = subtable + 14 + 6 * mid
                val l = u16(pair)
                val r = u16(pair + 2)
                when {
                    l < left || (l == left && r < right) -> lo = mid + 1
                    l > left || r > right -> hi = mid - 1
                    else -> {
                        val value = s16(pair + 4)
                        // Bit 3 of the coverage: this subtable replaces what earlier ones said.
                        if (u16(subtable + 4) and 0x8 != 0) total = value else total += value
                        break
                    }
                }
            }
        }
        return total
    }

    private companion object {
        const val MOST_FOREIGN = 2000
        const val MAX_TABLES = 128
        const val MAX_PAIR_SUBTABLES = 4096
        const val MAX_KERN_SUBTABLES = 64
        const val PAIR_ADJUSTMENT = 2
        const val EXTENSION = 9
        const val CACHE_BITS = 11
        const val CACHE_SIZE = 1 shl CACHE_BITS
        const val EMPTY = Int.MIN_VALUE
    }
}
