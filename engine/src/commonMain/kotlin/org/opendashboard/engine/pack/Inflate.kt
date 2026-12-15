package org.opendashboard.engine.pack

/** Compressed data that cannot be unpacked. */
internal class InflateError(val problem: String) : Exception(problem)

/**
 * Unpacks "deflate" data, the usual compression inside ZIP files (RFC 1951).
 *
 * The engine brings its own so that a package is opened by the same code, with the same limits, on the head
 * unit and in the browser. The result's size is known from the package's directory beforehand; data that
 * would become longer is refused, so a small file cannot unpack into an endless one.
 */
internal class Inflate(private val input: ByteArray, private var pos: Int, private val end: Int, size: Int) {
    private val out = ByteArray(size)
    private var n = 0
    private var bits = 0
    private var count = 0

    fun run(): ByteArray {
        do {
            val last = take(1) == 1
            when (take(2)) {
                0 -> stored()
                1 -> codes(FIXED_LENGTHS, FIXED_DISTANCES)
                2 -> dynamic()
                else -> throw InflateError("The compressed data is damaged")
            }
        } while (!last)
        if (n != out.size) throw InflateError("The unpacked file is shorter than the package says")
        return out
    }

    private fun take(need: Int): Int {
        while (count < need) {
            if (pos >= end) throw InflateError("The compressed data ends too early")
            bits = bits or ((input[pos++].toInt() and 255) shl count)
            count += 8
        }
        val v = bits and ((1 shl need) - 1)
        bits = bits ushr need
        count -= need
        return v
    }

    private fun put(v: Int) {
        if (n == out.size) throw InflateError("The unpacked file is longer than the package says")
        out[n++] = v.toByte()
    }

    private fun stored() {
        bits = 0
        count = 0
        if (end - pos < 4) throw InflateError("The compressed data ends too early")
        val length = (input[pos].toInt() and 255) or ((input[pos + 1].toInt() and 255) shl 8)
        pos += 4
        if (end - pos < length) throw InflateError("The compressed data ends too early")
        if (out.size - n < length) throw InflateError("The unpacked file is longer than the package says")
        input.copyInto(out, n, pos, pos + length)
        pos += length
        n += length
    }

    /** A code table: how many codes there are of each length, and their symbols in order. */
    private class Huffman(lengths: IntArray, from: Int, size: Int) {
        val counts = IntArray(16)
        val symbols = IntArray(size)

        init {
            for (i in 0 until size) counts[lengths[from + i]]++
            var left = 1
            for (len in 1..15) {
                left = left * 2 - counts[len]
                if (left < 0) throw InflateError("The compressed data is damaged")
            }
            val offsets = IntArray(16)
            for (len in 1 until 15) offsets[len + 1] = offsets[len] + counts[len]
            for (i in 0 until size) if (lengths[from + i] != 0) symbols[offsets[lengths[from + i]]++] = i
            counts[0] = 0
        }
    }

    private fun symbol(h: Huffman): Int {
        var code = 0
        var first = 0
        var index = 0
        for (len in 1..15) {
            code = code or take(1)
            val c = h.counts[len]
            if (code - c < first) return h.symbols[index + (code - first)]
            index += c
            first = (first + c) shl 1
            code = code shl 1
        }
        throw InflateError("The compressed data is damaged")
    }

    private fun codes(lengths: Huffman, distances: Huffman) {
        while (true) {
            val s = symbol(lengths)
            if (s < 256) {
                put(s)
            } else if (s == 256) {
                return
            } else {
                if (s > 285) throw InflateError("The compressed data is damaged")
                val length = LENGTH_BASE[s - 257] + take(LENGTH_EXTRA[s - 257])
                val ds = symbol(distances)
                if (ds > 29) throw InflateError("The compressed data is damaged")
                val distance = DISTANCE_BASE[ds] + take(DISTANCE_EXTRA[ds])
                if (distance > n) throw InflateError("The compressed data is damaged")
                if (out.size - n < length) throw InflateError("The unpacked file is longer than the package says")
                for (i in 0 until length) {
                    out[n] = out[n - distance]
                    n++
                }
            }
        }
    }

    private fun dynamic() {
        val lengthCount = take(5) + 257
        val distanceCount = take(5) + 1
        val codeCount = take(4) + 4
        if (lengthCount > 286 || distanceCount > 30) throw InflateError("The compressed data is damaged")
        val lengths = IntArray(320)
        for (i in 0 until codeCount) lengths[ORDER[i]] = take(3)
        val meta = Huffman(lengths, 0, 19)
        lengths.fill(0)
        var i = 0
        while (i < lengthCount + distanceCount) {
            val s = symbol(meta)
            if (s < 16) {
                lengths[i++] = s
                continue
            }
            var value = 0
            val repeat = when (s) {
                16 -> {
                    if (i == 0) throw InflateError("The compressed data is damaged")
                    value = lengths[i - 1]
                    3 + take(2)
                }

                17 -> 3 + take(3)
                else -> 11 + take(7)
            }
            if (i + repeat > lengthCount + distanceCount) throw InflateError("The compressed data is damaged")
            for (k in 0 until repeat) lengths[i++] = value
        }
        if (lengths[256] == 0) throw InflateError("The compressed data is damaged")
        codes(Huffman(lengths, 0, lengthCount), Huffman(lengths, lengthCount, distanceCount))
    }

    private companion object {
        val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val LENGTH_BASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val LENGTH_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        val DISTANCE_BASE = intArrayOf(
            1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145,
            8193, 12289, 16385, 24577,
        )
        val DISTANCE_EXTRA = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
        val FIXED_LENGTHS = Huffman(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 }, 0, 288)
        val FIXED_DISTANCES = Huffman(IntArray(30) { 5 }, 0, 30)
    }
}
