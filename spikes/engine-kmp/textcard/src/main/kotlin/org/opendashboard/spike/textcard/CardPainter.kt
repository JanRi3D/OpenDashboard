package org.opendashboard.spike.textcard

import android.content.res.AssetManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Draws the text test card from the JSON the engine wrote.
 *   A: Android places and draws whole strings.
 *   B: the engine places every glyph; Android draws each character at the given position.
 *   C: the engine places every glyph and supplies its outline; Android fills paths.
 *   S: as B, but every position is rounded to a whole device pixel first.
 */
class CardPainter(assets: AssetManager, cardJson: String) {
    class Glyph(val char: Int, val glyph: Int, val x: Int, val y: Int)

    class Sample(o: JSONObject) {
        val id: String = o.getString("id")
        val font: Int = o.getInt("font")
        val size: Int = o.getInt("size")
        val tracking: Int = o.getInt("tracking")
        val digits: String = o.getString("digits")
        val lanes: Boolean = o.getBoolean("lanes")
        val x: Int = o.getInt("x")
        val baseline: Int = o.getInt("baseline")
        val advance: Int = o.getInt("advance")
        val text: String
        val glyphs: List<Glyph>

        init {
            val codes = o.getJSONArray("text")
            text = String(CharArray(codes.length()) { codes.getInt(it).toChar() })
            val list = o.getJSONArray("glyphs")
            glyphs = List(list.length()) {
                val g = list.getJSONArray(it)
                Glyph(g.getInt(0), g.getInt(1), g.getInt(2), g.getInt(3))
            }
        }
    }

    class Font(o: JSONObject, assets: AssetManager) {
        val name: String = o.getString("name")
        val unitsPerEm: Int = o.getInt("unitsPerEm")
        val ascent: Int = o.getInt("ascent")
        val descent: Int = o.getInt("descent")
        val typeface: Typeface = Typeface.createFromAsset(assets, "$name.ttf")
        val paths = HashMap<Int, IntArray>()

        init {
            val glyphs = o.getJSONObject("glyphs")
            val keys = glyphs.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val path: JSONArray = glyphs.getJSONObject(key).getJSONArray("path")
                paths[key.toInt()] = IntArray(path.length()) { path.getInt(it) }
            }
        }
    }

    val width: Int
    val height: Int
    val samples: List<Sample>
    val fonts: List<Font>

    private val paint = Paint()
    private val path = Path()
    private val one = CharArray(1)

    init {
        val card = JSONObject(cardJson)
        width = card.getInt("width")
        height = card.getInt("height")
        val s = card.getJSONArray("samples")
        samples = List(s.length()) { Sample(s.getJSONObject(it)) }
        val f = card.getJSONArray("fonts")
        fonts = List(f.length()) { Font(f.getJSONObject(it), assets) }
    }

    /**
     * [plain] = true leaves the Paint as Android hands it out (hinting on, whole-pixel positions);
     * false asks for unhinted glyphs at fractional positions, which is what the engine's positions need.
     */
    fun textPaint(font: Font, sizePx: Float, plain: Boolean): Paint {
        paint.reset()
        paint.isAntiAlias = true
        paint.color = 0xFFFFFFFF.toInt()
        paint.typeface = font.typeface
        paint.textSize = sizePx
        if (!plain) {
            paint.isSubpixelText = true
            paint.isLinearText = true
            paint.hinting = Paint.HINTING_OFF
        }
        return paint
    }

    fun draw(canvas: Canvas, candidate: Char, scale: Float, shift: Boolean, plain: Boolean) {
        val w = Math.ceil((width * scale).toDouble()).toInt()
        val h = Math.ceil((height * scale).toDouble()).toInt()
        paint.reset()
        paint.color = 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.color = 0xFFFFFFFF.toInt()
        // Registration marks, so the analysis can check that a capture is aligned.
        canvas.drawRect(0f, 0f, 4f, 4f, paint)
        canvas.drawRect(w - 4f, 0f, w.toFloat(), 4f, paint)
        canvas.drawRect(0f, h - 4f, 4f, h.toFloat(), paint)

        val k = scale / 64f
        for (sample in samples) {
            val font = fonts[sample.font]
            val dx = if (shift && sample.id == SHIFTED) 1f else 0f
            when (candidate) {
                'A' -> {
                    if (sample.lanes) continue
                    val p = textPaint(font, sample.size * k, plain)
                    // Whatever the platform offers: letter spacing exists from Android 5, nothing for digits here.
                    if (Build.VERSION.SDK_INT >= 21) Api21.letterSpacing(p, sample.tracking.toFloat() / sample.size)
                    canvas.drawText(sample.text, sample.x * k + dx, sample.baseline * k, p)
                }

                'B', 'S' -> {
                    // The font's own fixed-width digits cannot be reached by character; B leaves those samples out.
                    if (sample.digits == "tnum") continue
                    val p = textPaint(font, sample.size * k, plain)
                    for (g in sample.glyphs) {
                        one[0] = g.char.toChar()
                        if (candidate == 'S') {
                            canvas.drawText(one, 0, 1, Math.floor(g.x * k + 0.5).toFloat() + dx, Math.floor(g.y * k + 0.5).toFloat(), p)
                        } else {
                            canvas.drawText(one, 0, 1, g.x * k + dx, g.y * k, p)
                        }
                    }
                }

                else -> {
                    paint.reset()
                    paint.isAntiAlias = true
                    paint.color = 0xFFFFFFFF.toInt()
                    paint.style = Paint.Style.FILL
                    val s = sample.size * k / font.unitsPerEm / 2f
                    for (g in sample.glyphs) {
                        val ops = font.paths[g.glyph] ?: continue
                        val ox = g.x * k + dx
                        val oy = g.y * k
                        path.rewind()
                        path.fillType = Path.FillType.WINDING
                        var i = 0
                        while (i < ops.size) {
                            when (ops[i]) {
                                0 -> {
                                    path.moveTo(ox + ops[i + 1] * s, oy - ops[i + 2] * s)
                                    i += 3
                                }

                                1 -> {
                                    path.lineTo(ox + ops[i + 1] * s, oy - ops[i + 2] * s)
                                    i += 3
                                }

                                2 -> {
                                    path.quadTo(ox + ops[i + 1] * s, oy - ops[i + 2] * s, ox + ops[i + 3] * s, oy - ops[i + 4] * s)
                                    i += 5
                                }

                                else -> {
                                    path.close()
                                    i += 1
                                }
                            }
                        }
                        canvas.drawPath(path, paint)
                    }
                }
            }
        }
    }

    companion object {
        const val SHIFTED = "reading-cell-104"
    }
}

/** Kept in its own class: the old runtime never loads it. */
@android.annotation.TargetApi(21)
private object Api21 {
    fun letterSpacing(paint: Paint, em: Float) {
        paint.letterSpacing = em
    }
}
