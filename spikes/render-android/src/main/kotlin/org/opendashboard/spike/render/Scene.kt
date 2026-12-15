package org.opendashboard.spike.render

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import org.json.JSONArray
import org.json.JSONObject

/** One layer of the scene: its box in sixty-fourths of a design unit, and its drawing operations per frame. */
class Layer(val x: Int, val y: Int, val w: Int, val h: Int, val frames: Array<IntArray>)

class SceneFont(val typeface: Typeface, val unitsPerEm: Int, val outlines: HashMap<Int, IntArray>)

/** The scene as written by the generator. Nothing is laid out here: every position is already in the file. */
class Scene(assets: AssetManager) {
    val width: Int
    val height: Int
    val nodes: String
    val fonts: List<SceneFont>
    val icons: List<IntArray>
    val layers = HashMap<String, Layer>()

    init {
        val json = JSONObject(assets.open("scene.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        width = json.getInt("width")
        height = json.getInt("height")
        val n = json.getJSONObject("nodes")
        nodes = "${n.getInt("texts")} texts, ${n.getInt("shapes")} rectangles and lines, ${n.getInt("icons")} icons"
        val f = json.getJSONArray("fonts")
        fonts = List(f.length()) {
            val o = f.getJSONObject(it)
            val outlines = HashMap<Int, IntArray>()
            val glyphs = o.getJSONObject("glyphs")
            val keys = glyphs.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                outlines[key.toInt()] = ints(glyphs.getJSONArray(key))
            }
            SceneFont(Typeface.createFromAsset(assets, o.getString("name") + ".ttf"), o.getInt("unitsPerEm"), outlines)
        }
        val i = json.getJSONArray("icons")
        icons = List(i.length()) { ints(i.getJSONArray(it)) }
        val l = json.getJSONObject("layers")
        val names = l.keys()
        while (names.hasNext()) {
            val name = names.next()
            val o = l.getJSONObject(name)
            val box = o.getJSONArray("box")
            val frames = o.getJSONArray("frames")
            layers[name] = Layer(box.getInt(0), box.getInt(1), box.getInt(2), box.getInt(3), Array(frames.length()) { flatten(frames.getJSONArray(it)) })
        }
    }

    private fun ints(a: JSONArray): IntArray = IntArray(a.length()) { a.getInt(it) }

    /** All operations of a frame in one array, one after the other. */
    private fun flatten(ops: JSONArray): IntArray {
        var size = 0
        for (i in 0 until ops.length()) size += ops.getJSONArray(i).length()
        val out = IntArray(size)
        var at = 0
        for (i in 0 until ops.length()) {
            val op = ops.getJSONArray(i)
            for (k in 0 until op.length()) out[at++] = op.getInt(k)
        }
        return out
    }
}

/** How text is drawn. The letters are those of the text spike (0.3). */
enum class TextMode(val label: String) {
    STRINGS("A, whole texts placed by Android"),
    CHARS("S, single characters at whole pixels"),
    PATHS("C, outlines built on every draw"),
    PATHS_KEPT("C, outlines kept between draws"),
}

/** Draws operations onto a Canvas. Allocates nothing while drawing, apart from outlines it keeps. */
class Painter(private val scene: Scene) {
    /** Device pixels per sixty-fourth of a design unit. Set by the root once its size is known. */
    var k = 1f / 64f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val buffer = CharArray(64)
    private val keptGlyphs = HashMap<Long, Path>()
    private val keptIcons = HashMap<Long, Path>()

    fun forget() {
        keptGlyphs.clear()
        keptIcons.clear()
    }

    fun draw(canvas: Canvas, ops: IntArray, mode: TextMode) {
        val k = k
        var i = 0
        while (i < ops.size) {
            when (ops[i]) {
                1 -> {
                    fill.color = ops[i + 5]
                    canvas.drawRect(ops[i + 1] * k, ops[i + 2] * k, (ops[i + 1] + ops[i + 3]) * k, (ops[i + 2] + ops[i + 4]) * k, fill)
                    i += 6
                }

                2 -> {
                    fill.color = ops[i + 6]
                    rect.set(ops[i + 1] * k, ops[i + 2] * k, (ops[i + 1] + ops[i + 3]) * k, (ops[i + 2] + ops[i + 4]) * k)
                    canvas.drawRoundRect(rect, ops[i + 5] * k, ops[i + 5] * k, fill)
                    i += 7
                }

                3 -> {
                    stroke.color = ops[i + 6]
                    stroke.strokeWidth = Math.max(1f, ops[i + 5] * k)
                    canvas.drawLine(ops[i + 1] * k, ops[i + 2] * k, ops[i + 3] * k, ops[i + 4] * k, stroke)
                    i += 7
                }

                4 -> {
                    drawText(canvas, ops, i, mode)
                    i += 6 + 3 * ops[i + 5]
                }

                else -> {
                    drawIcon(canvas, ops[i + 1], ops[i + 2], ops[i + 3], ops[i + 4], ops[i + 5])
                    i += 6
                }
            }
        }
    }

    private fun whole(v: Float): Float = Math.floor(v + 0.5).toFloat()

    private fun drawText(canvas: Canvas, ops: IntArray, at: Int, mode: TextMode) {
        val font = scene.fonts[ops[at + 1]]
        val size = ops[at + 2] * k
        val baseline = ops[at + 4] * k
        val count = ops[at + 5]
        val glyphs = at + 6
        when (mode) {
            TextMode.STRINGS -> {
                text.typeface = font.typeface
                text.textSize = size
                text.color = ops[at + 3]
                val n = Math.min(count, buffer.size)
                for (g in 0 until n) buffer[g] = ops[glyphs + 3 * g].toChar()
                canvas.drawText(buffer, 0, n, ops[glyphs + 2] * k, baseline, text)
            }

            TextMode.CHARS -> {
                text.typeface = font.typeface
                text.textSize = size
                text.color = ops[at + 3]
                val y = whole(baseline)
                for (g in 0 until count) {
                    buffer[0] = ops[glyphs + 3 * g].toChar()
                    canvas.drawText(buffer, 0, 1, whole(ops[glyphs + 3 * g + 2] * k), y, text)
                }
            }

            TextMode.PATHS -> {
                fill.color = ops[at + 3]
                val s = size / font.unitsPerEm / 2f
                for (g in 0 until count) {
                    val outline = font.outlines[ops[glyphs + 3 * g + 1]] ?: continue
                    path.rewind()
                    build(path, outline, ops[glyphs + 3 * g + 2] * k, baseline, s, -s)
                    canvas.drawPath(path, fill)
                }
            }

            TextMode.PATHS_KEPT -> {
                fill.color = ops[at + 3]
                val y = whole(baseline)
                for (g in 0 until count) {
                    val glyph = ops[glyphs + 3 * g + 1]
                    val key = (ops[at + 1].toLong() shl 56) or (glyph.toLong() shl 32) or ops[at + 2].toLong()
                    var kept = keptGlyphs[key]
                    if (kept == null) {
                        val outline = font.outlines[glyph] ?: continue
                        val s = size / font.unitsPerEm / 2f
                        kept = Path()
                        build(kept, outline, 0f, 0f, s, -s)
                        keptGlyphs[key] = kept
                    }
                    val x = whole(ops[glyphs + 3 * g + 2] * k)
                    canvas.translate(x, y)
                    canvas.drawPath(kept, fill)
                    canvas.translate(-x, -y)
                }
            }
        }
    }

    private fun drawIcon(canvas: Canvas, icon: Int, x: Int, y: Int, size: Int, colour: Int) {
        val key = (icon.toLong() shl 32) or size.toLong()
        var kept = keptIcons[key]
        if (kept == null) {
            // Icon outlines are in sixty-fourths of a unit inside a box of 24 units.
            val s = size * k / (24f * 64f)
            kept = Path()
            build(kept, scene.icons[icon], 0f, 0f, s, s)
            keptIcons[key] = kept
        }
        fill.color = colour
        val px = whole(x * k)
        val py = whole(y * k)
        canvas.translate(px, py)
        canvas.drawPath(kept, fill)
        canvas.translate(-px, -py)
    }

    private fun build(into: Path, ops: IntArray, ox: Float, oy: Float, sx: Float, sy: Float) {
        into.fillType = Path.FillType.WINDING
        var i = 0
        while (i < ops.size) {
            when (ops[i]) {
                0 -> {
                    into.moveTo(ox + ops[i + 1] * sx, oy + ops[i + 2] * sy)
                    i += 3
                }

                1 -> {
                    into.lineTo(ox + ops[i + 1] * sx, oy + ops[i + 2] * sy)
                    i += 3
                }

                2 -> {
                    into.quadTo(ox + ops[i + 1] * sx, oy + ops[i + 2] * sy, ox + ops[i + 3] * sx, oy + ops[i + 4] * sy)
                    i += 5
                }

                else -> {
                    into.close()
                    i += 1
                }
            }
        }
    }
}

/** One View per layer. It draws its layer's current frame and notes how long that took. */
class LayerView(context: Context, private val painter: Painter, val layer: Layer) : View(context) {
    var frame = 0
    var mode = TextMode.PATHS_KEPT

    /** Operations of another layer drawn into this one: the "value inside a large shared layer" experiment. */
    var guest: Layer? = null
    var guestFrame = 0

    var drawNanos = 0L
    var draws = 0
    var hardwareCanvas = false
    var largestBitmap = ""

    /** Where this View's top-left corner is, in device pixels. Set by the root. */
    var originX = 0
    var originY = 0

    override fun onDraw(canvas: Canvas) {
        val t0 = System.nanoTime()
        canvas.translate(-originX.toFloat(), -originY.toFloat())
        painter.draw(canvas, layer.frames[frame % layer.frames.size], mode)
        val g = guest
        if (g != null) painter.draw(canvas, g.frames[guestFrame % g.frames.size], mode)
        drawNanos = System.nanoTime() - t0
        draws++
        if (draws == 1) {
            hardwareCanvas = canvas.isHardwareAccelerated
            largestBitmap = "${canvas.maximumBitmapWidth} x ${canvas.maximumBitmapHeight}"
        }
    }
}
