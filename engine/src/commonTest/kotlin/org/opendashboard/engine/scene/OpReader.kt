package org.opendashboard.engine.scene

import kotlin.math.floor
import kotlin.test.assertEquals

/** Reads one layer's operations back into words. Lengths are in design units; the list holds 64 times as much. */
class OpReader(private val layer: Layer) {
    private var p = 0

    private fun int(): Int = layer.ops[p++]

    private fun number(v: Double) = if (v == floor(v)) v.toInt().toString() else v.toString()

    private fun len(): String = number(int() / 64.0)

    private fun factor(): String = number(int() / 65536.0)

    private fun lens(n: Int) = (0 until n).joinToString(" ") { len() }

    private fun color() = "#" + (int().toLong() and 0xFFFFFFFFL).toString(16).uppercase().padStart(8, '0')

    private fun glyphs(): String {
        val sb = StringBuilder("glyphs f${int()} size ${len()} ${color()} y ${len()}")
        val n = int()
        repeat(n) {
            int()
            sb.append(' ').append(int().toChar()).append('@').append(len())
        }
        return sb.toString()
    }

    private fun gradient(): String {
        val sb = StringBuilder("gradient ${int()} ${lens(4)}")
        val n = int()
        repeat(n) { sb.append(" | ").append(factor()).append(' ').append(color()) }
        return sb.toString()
    }

    fun all(): List<String> {
        val out = ArrayList<String>()
        while (p < layer.size) {
            val start = p
            val count = Ops.argumentCount(layer.ops, p)
            out.add(
                when (val op = int()) {
                    Ops.RECT -> "rect ${lens(4)} ${color()}"
                    Ops.ROUND_RECT -> "round ${lens(4)} r ${lens(4)} ${color()}"
                    Ops.ELLIPSE -> "ellipse ${lens(4)} ${color()}"
                    Ops.STROKE_RECT -> "outline ${lens(4)} r ${lens(4)} w ${len()} ${color()}"
                    Ops.STROKE_ELLIPSE -> "ring ${lens(4)} w ${len()} ${color()}"
                    Ops.LINE -> "line ${lens(4)} w ${len()} ${color()}"
                    Ops.CLIP -> "clip ${lens(4)} r ${lens(4)}"
                    Ops.CLIP_END -> "end"
                    Ops.GLYPHS -> glyphs()
                    Ops.PUSH -> "push ${lens(2)} x${factor()} turn ${len()} about ${lens(2)}"
                    Ops.POP -> "pop"
                    Ops.ARC -> "arc ${lens(4)} from ${len()} by ${len()} w ${len()} cap ${int()} ${color()}"
                    Ops.PATH -> "path ${int()} at ${lens(2)} x${factor()} x${factor()} rule ${int()} ${color()}"
                    Ops.STROKE_PATH -> "stroke-path ${int()} at ${lens(2)} x${factor()} x${factor()} w ${len()} cap ${int()} join ${int()} ${color()}"
                    Ops.IMAGE -> "image ${int()}:${int()} ${lens(4)} in ${lens(4)} r ${lens(4)} a ${int()}"
                    Ops.SHADOW -> "shadow ${lens(4)} r ${lens(4)} blur ${len()} ${color()}"
                    Ops.GRADIENT -> gradient()
                    else -> error("unknown operation $op at ${p - 1}")
                },
            )
            assertEquals(count, p - start - 1, out.last())
        }
        assertEquals(layer.size, p)
        return out
    }
}
