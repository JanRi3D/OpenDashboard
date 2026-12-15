package org.opendashboard.engine.pack

/** SHA-256, as the manifest's `files` lists it for every file of a package. */
object Sha256 {
    private val K = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0xbf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e,
    )

    /** The hash of [data] as 64 small hexadecimal digits. */
    fun hex(data: ByteArray): String {
        val h = intArrayOf(0x6a09e667, -0x4498517b, 0x3c6ef372, -0x5ab00ac6, 0x510e527f, -0x64fa9774, 0x1f83d9ab, 0x5be0cd19)
        val w = IntArray(64)
        val blocks = (data.size + 8) / 64 + 1
        for (block in 0 until blocks) {
            for (i in 0 until 16) {
                var v = 0
                for (k in 0 until 4) v = (v shl 8) or byteAt(data, block * 64 + i * 4 + k, blocks * 64)
                w[i] = v
            }
            for (i in 16 until 64) {
                val a = w[i - 15]
                val b = w[i - 2]
                val s0 = ((a ushr 7) or (a shl 25)) xor ((a ushr 18) or (a shl 14)) xor (a ushr 3)
                val s1 = ((b ushr 17) or (b shl 15)) xor ((b ushr 19) or (b shl 13)) xor (b ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }
            var a = h[0]
            var b = h[1]
            var c = h[2]
            var d = h[3]
            var e = h[4]
            var f = h[5]
            var g = h[6]
            var hh = h[7]
            for (i in 0 until 64) {
                val s1 = ((e ushr 6) or (e shl 26)) xor ((e ushr 11) or (e shl 21)) xor ((e ushr 25) or (e shl 7))
                val t1 = hh + s1 + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
                val s0 = ((a ushr 2) or (a shl 30)) xor ((a ushr 13) or (a shl 19)) xor ((a ushr 22) or (a shl 10))
                val t2 = s0 + ((a and b) xor (a and c) xor (b and c))
                hh = g
                g = f
                f = e
                e = d + t1
                d = c
                c = b
                b = a
                a = t1 + t2
            }
            h[0] += a
            h[1] += b
            h[2] += c
            h[3] += d
            h[4] += e
            h[5] += f
            h[6] += g
            h[7] += hh
        }
        val sb = StringBuilder(64)
        for (v in h) for (k in 7 downTo 0) sb.append(DIGITS[(v ushr (k * 4)) and 15])
        return sb.toString()
    }

    /** The message followed by one set bit, zeros, and its length in bits in the last eight bytes. */
    private fun byteAt(data: ByteArray, i: Int, total: Int): Int {
        if (i < data.size) return data[i].toInt() and 255
        if (i == data.size) return 0x80
        return when (val fromEnd = total - 1 - i) {
            0 -> (data.size shl 3) and 255
            in 1..3 -> (data.size ushr (fromEnd * 8 - 3)) and 255
            4 -> data.size ushr 29
            else -> 0
        }
    }

    private const val DIGITS = "0123456789abcdef"
}

internal object Crc32 {
    private val TABLE = IntArray(256) {
        var c = it
        for (k in 0 until 8) c = if (c and 1 != 0) (c ushr 1) xor -0x12477ce0 else c ushr 1
        c
    }

    fun of(data: ByteArray): Int {
        var c = -1
        for (b in data) c = TABLE[(c xor b.toInt()) and 255] xor (c ushr 8)
        return c.inv()
    }
}
