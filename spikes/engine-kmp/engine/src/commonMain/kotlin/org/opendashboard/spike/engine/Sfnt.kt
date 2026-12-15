package org.opendashboard.spike.engine

import kotlin.math.floor

// Path commands of a glyph outline. Coordinates are in HALF font units, y pointing up,
// because the implied points of TrueType curves fall on half units.
const val PATH_MOVE = 0 // x y
const val PATH_LINE = 1 // x y
const val PATH_QUAD = 2 // cx cy x y
const val PATH_CLOSE = 3

/**
 * Spike 0.3: reads from a font file what the engine needs to place text itself.
 * Character map (formats 4 and 12), advances, vertical metrics, TrueType outlines with composites,
 * and single substitutions of one feature (for the font's own fixed-width digits).
 * No kerning, no CFF outlines, no variable fonts.
 */
internal class Sfnt(private val b: ByteArray) : FontMetrics {
    private val offsets = HashMap<String, Int>()

    override val unitsPerEm: Int
    override val ascent: Int
    override val descent: Int
    val lineGap: Int
    val typoAscent: Int
    val typoDescent: Int
    val typoLineGap: Int
    val winAscent: Int
    val winDescent: Int
    val useTypoMetrics: Boolean
    val capHeight: Int
    val xHeight: Int
    val glyphCount: Int
    val hasTrueTypeOutlines: Boolean
    val hasCffOutlines: Boolean

    private val hMetricCount: Int
    private val longLoca: Boolean
    private val cmapOffset: Int
    private val cmapFormat: Int
    private val glyphCache = IntArray(0x300) { -1 }

    init {
        val tableCount = u16(4)
        for (i in 0 until tableCount) {
            val p = 12 + 16 * i
            val tag = charArrayOf(u8(p).toChar(), u8(p + 1).toChar(), u8(p + 2).toChar(), u8(p + 3).toChar()).concatToString()
            offsets[tag] = u32(p + 8)
        }
        val head = table("head")
        unitsPerEm = u16(head + 18)
        longLoca = s16(head + 50) != 0
        val hhea = table("hhea")
        ascent = s16(hhea + 4)
        descent = -s16(hhea + 6)
        lineGap = s16(hhea + 8)
        hMetricCount = u16(hhea + 34)
        glyphCount = u16(table("maxp") + 4)
        val os2 = offsets["OS/2"]
        if (os2 != null) {
            useTypoMetrics = u16(os2 + 62) and 0x80 != 0
            typoAscent = s16(os2 + 68)
            typoDescent = -s16(os2 + 70)
            typoLineGap = s16(os2 + 72)
            winAscent = u16(os2 + 74)
            winDescent = u16(os2 + 76)
            val version = u16(os2)
            xHeight = if (version >= 2) s16(os2 + 86) else 0
            capHeight = if (version >= 2) s16(os2 + 88) else 0
        } else {
            useTypoMetrics = false
            typoAscent = ascent
            typoDescent = descent
            typoLineGap = lineGap
            winAscent = ascent
            winDescent = descent
            xHeight = 0
            capHeight = 0
        }
        hasTrueTypeOutlines = offsets.containsKey("glyf") && offsets.containsKey("loca")
        hasCffOutlines = offsets.containsKey("CFF ") || offsets.containsKey("CFF2")

        // Character map: prefer the full Unicode table, then the basic one.
        val cmap = table("cmap")
        var best = 0
        var bestRank = -1
        for (i in 0 until u16(cmap + 2)) {
            val p = cmap + 4 + 8 * i
            val platform = u16(p)
            val encoding = u16(p + 2)
            val sub = cmap + u32(p + 4)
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
        if (bestRank < 0) throw ThemeError("the font has no usable character map")
        cmapOffset = best
        cmapFormat = u16(best)
    }

    private fun u8(p: Int): Int = b[p].toInt() and 0xFF
    private fun s8(p: Int): Int = b[p].toInt()
    private fun u16(p: Int): Int = (u8(p) shl 8) or u8(p + 1)
    private fun s16(p: Int): Int = (u16(p) shl 16) shr 16
    private fun u32(p: Int): Int = (u16(p) shl 16) or u16(p + 2)
    private fun table(tag: String): Int = offsets[tag] ?: throw ThemeError("the font has no '$tag' table")

    // ---- characters and advances ----

    override fun glyph(codePoint: Int): Int {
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
        val t = cmapOffset
        if (cmapFormat == 12) {
            var lo = 0
            var hi = u32(t + 12) - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val g = t + 16 + 12 * mid
                when {
                    c < u32(g) -> hi = mid - 1
                    c > u32(g + 4) -> lo = mid + 1
                    else -> return u32(g + 8) + (c - u32(g))
                }
            }
            return 0
        }
        if (c > 0xFFFF) return 0
        val segCount = u16(t + 6) / 2
        val ends = t + 14
        val starts = ends + 2 * segCount + 2
        val deltas = starts + 2 * segCount
        val rangeOffsets = deltas + 2 * segCount
        var lo = 0
        var hi = segCount - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (u16(ends + 2 * mid) < c) lo = mid + 1 else hi = mid
        }
        if (u16(starts + 2 * lo) > c) return 0
        val rangeOffset = u16(rangeOffsets + 2 * lo)
        if (rangeOffset == 0) return (c + u16(deltas + 2 * lo)) and 0xFFFF
        val g = u16(rangeOffsets + 2 * lo + rangeOffset + 2 * (c - u16(starts + 2 * lo)))
        return if (g == 0) 0 else (g + u16(deltas + 2 * lo)) and 0xFFFF
    }

    fun advanceOfGlyph(glyph: Int): Int {
        val hmtx = table("hmtx")
        return u16(hmtx + 4 * (if (glyph < hMetricCount) glyph else hMetricCount - 1))
    }

    override fun advance(codePoint: Int): Int = advanceOfGlyph(glyph(codePoint))

    /** The widest of the ten digits: the cell every digit gets when the normal digits are spaced evenly. */
    override val digitAdvance: Int by lazy {
        var widest = 0
        for (c in 48..57) widest = maxOf(widest, advance(c))
        widest
    }

    // ---- outlines ----

    private fun glyphData(glyph: Int): Int {
        if (glyph < 0 || glyph >= glyphCount) return -1
        val loca = table("loca")
        val from = if (longLoca) u32(loca + 4 * glyph) else u16(loca + 2 * glyph) * 2
        val to = if (longLoca) u32(loca + 4 * glyph + 4) else u16(loca + 2 * glyph + 2) * 2
        return if (to <= from) -1 else table("glyf") + from
    }

    /** xMin, yMin, xMax, yMax in font units, or null for a glyph without ink (the space). */
    fun bounds(glyph: Int): IntArray? {
        val p = glyphData(glyph)
        if (p < 0) return null
        return intArrayOf(s16(p + 2), s16(p + 4), s16(p + 6), s16(p + 8))
    }

    /** The outline as path commands in half font units. Empty for a glyph without ink. */
    fun outline(glyph: Int): IntArray {
        val out = OpBuffer()
        appendOutline(glyph, 1.0, 0.0, 0.0, 1.0, 0, 0, out, 0)
        return out.toArray()
    }

    private fun appendOutline(glyph: Int, xx: Double, xy: Double, yx: Double, yy: Double, dx: Int, dy: Int, out: OpBuffer, depth: Int) {
        val p = glyphData(glyph)
        if (p < 0 || depth > 8) return
        val contours = s16(p)
        if (contours >= 0) {
            appendSimple(p, contours, xx, xy, yx, yy, dx, dy, out)
            return
        }
        var q = p + 10
        while (true) {
            val flags = u16(q)
            val component = u16(q + 2)
            q += 4
            val a1: Int
            val a2: Int
            if (flags and 0x0001 != 0) {
                a1 = s16(q)
                a2 = s16(q + 2)
                q += 4
            } else {
                a1 = s8(q)
                a2 = s8(q + 1)
                q += 2
            }
            var cxx = 1.0
            var cxy = 0.0
            var cyx = 0.0
            var cyy = 1.0
            when {
                flags and 0x0008 != 0 -> {
                    cxx = s16(q) / 16384.0
                    cyy = cxx
                    q += 2
                }

                flags and 0x0040 != 0 -> {
                    cxx = s16(q) / 16384.0
                    cyy = s16(q + 2) / 16384.0
                    q += 4
                }

                flags and 0x0080 != 0 -> {
                    cxx = s16(q) / 16384.0
                    cxy = s16(q + 2) / 16384.0
                    cyx = s16(q + 4) / 16384.0
                    cyy = s16(q + 6) / 16384.0
                    q += 8
                }
            }
            // Offsets given as point numbers (flag 0x0002 not set) are rare and not handled: treated as zero.
            val ox = if (flags and 0x0002 != 0) a1 else 0
            val oy = if (flags and 0x0002 != 0) a2 else 0
            // This spike supports nested transforms only where the outer one is the identity, which is the usual case.
            appendOutline(component, cxx, cxy, cyx, cyy, dx + ox, dy + oy, out, depth + 1)
            if (flags and 0x0020 == 0) break
        }
    }

    private fun appendSimple(p: Int, contours: Int, xx: Double, xy: Double, yx: Double, yy: Double, dx: Int, dy: Int, out: OpBuffer) {
        if (contours == 0) return
        val endPoints = p + 10
        val pointCount = u16(endPoints + 2 * (contours - 1)) + 1
        var q = endPoints + 2 * contours
        q += 2 + u16(q) // skip the hinting instructions
        val flags = IntArray(pointCount)
        var i = 0
        while (i < pointCount) {
            val f = u8(q++)
            flags[i++] = f
            if (f and 0x08 != 0) {
                var repeat = u8(q++)
                while (repeat-- > 0 && i < pointCount) flags[i++] = f
            }
        }
        val xs = IntArray(pointCount)
        val ys = IntArray(pointCount)
        var v = 0
        for (k in 0 until pointCount) {
            val f = flags[k]
            if (f and 0x02 != 0) {
                val d = u8(q++)
                v += if (f and 0x10 != 0) d else -d
            } else if (f and 0x10 == 0) {
                v += s16(q)
                q += 2
            }
            xs[k] = v
        }
        v = 0
        for (k in 0 until pointCount) {
            val f = flags[k]
            if (f and 0x04 != 0) {
                val d = u8(q++)
                v += if (f and 0x20 != 0) d else -d
            } else if (f and 0x20 == 0) {
                v += s16(q)
                q += 2
            }
            ys[k] = v
        }
        // To half units, with the component's transform. Without a scale this is exact integer arithmetic.
        val identity = xx == 1.0 && xy == 0.0 && yx == 0.0 && yy == 1.0
        for (k in 0 until pointCount) {
            val x = xs[k]
            val y = ys[k]
            if (identity) {
                xs[k] = 2 * (x + dx)
                ys[k] = 2 * (y + dy)
            } else {
                xs[k] = floor((xx * x + yx * y + dx) * 2.0 + 0.5).toInt()
                ys[k] = floor((xy * x + yy * y + dy) * 2.0 + 0.5).toInt()
            }
        }

        var start = 0
        for (c in 0 until contours) {
            val end = u16(endPoints + 2 * c)
            val n = end - start + 1
            if (n > 0) {
                var first = -1
                for (k in start..end) {
                    if (flags[k] and 0x01 != 0) {
                        first = k
                        break
                    }
                }
                val sx: Int
                val sy: Int
                val anchor: Int
                if (first >= 0) {
                    sx = xs[first]
                    sy = ys[first]
                    anchor = first
                } else {
                    // No point on the curve at all: start halfway between the last and the first control point.
                    sx = (xs[start] + xs[end]) / 2
                    sy = (ys[start] + ys[end]) / 2
                    anchor = end
                }
                out.add(PATH_MOVE)
                out.add(sx)
                out.add(sy)
                var pending = false
                var cx = 0
                var cy = 0
                for (k in 1..n) {
                    val idx = start + (anchor - start + k) % n
                    val px = xs[idx]
                    val py = ys[idx]
                    if (flags[idx] and 0x01 != 0) {
                        if (pending) {
                            out.add(PATH_QUAD)
                            out.add(cx)
                            out.add(cy)
                        } else {
                            out.add(PATH_LINE)
                        }
                        out.add(px)
                        out.add(py)
                        pending = false
                    } else {
                        if (pending) {
                            // Two control points in a row: the curve passes through their midpoint.
                            out.add(PATH_QUAD)
                            out.add(cx)
                            out.add(cy)
                            out.add((cx + px) / 2)
                            out.add((cy + py) / 2)
                        }
                        cx = px
                        cy = py
                        pending = true
                    }
                }
                if (pending) {
                    out.add(PATH_QUAD)
                    out.add(cx)
                    out.add(cy)
                    out.add(sx)
                    out.add(sy)
                }
                out.add(PATH_CLOSE)
            }
            start = end + 1
        }
    }

    // ---- one substitution feature ----

    /**
     * The glyph that [feature] (for example "tnum", the font's own fixed-width digits) puts in place of [glyph],
     * or [glyph] itself. Only one-to-one substitutions are read; scripts and languages are not distinguished.
     */
    fun substitute(feature: String, glyph: Int): Int {
        val gsub = offsets["GSUB"] ?: return glyph
        val features = gsub + u16(gsub + 6)
        val lookups = gsub + u16(gsub + 8)
        for (i in 0 until u16(features)) {
            val record = features + 2 + 6 * i
            var same = true
            for (k in 0 until 4) if (u8(record + k) != feature[k].code) same = false
            if (!same) continue
            val table = features + u16(record + 4)
            for (j in 0 until u16(table + 2)) {
                val lookup = lookups + u16(lookups + 2 + 2 * u16(table + 4 + 2 * j))
                val type = u16(lookup)
                for (s in 0 until u16(lookup + 4)) {
                    var sub = lookup + u16(lookup + 6 + 2 * s)
                    var subType = type
                    if (subType == 7) { // an extension record pointing to the real table
                        subType = u16(sub + 2)
                        sub += u32(sub + 4)
                    }
                    if (subType != 1) continue
                    val index = coverageIndex(sub + u16(sub + 2), glyph)
                    if (index < 0) continue
                    return if (u16(sub) == 1) (glyph + s16(sub + 4)) and 0xFFFF else u16(sub + 6 + 2 * index)
                }
            }
        }
        return glyph
    }

    private fun coverageIndex(coverage: Int, glyph: Int): Int {
        val count = u16(coverage + 2)
        if (u16(coverage) == 1) {
            for (i in 0 until count) if (u16(coverage + 4 + 2 * i) == glyph) return i
            return -1
        }
        for (i in 0 until count) {
            val r = coverage + 4 + 6 * i
            if (glyph >= u16(r) && glyph <= u16(r + 2)) return u16(r + 4) + glyph - u16(r)
        }
        return -1
    }
}
