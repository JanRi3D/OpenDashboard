package me.ri3d.dashboard.look

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Text as the design draws it: lines of an exact height, tight spacing for large type, digits of equal width.
 * Android's TextView can do each of these only from some later version on.
 */
class Label(kit: Kit) : View(kit.context) {
    enum class Side { START, CENTER, END }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val fonts = kit.fonts
    private val unit = kit.unit
    private var size = 24f
    private var line = 0f
    private var spacing = 0f
    private var digits = false
    private var running = false
    private var most = 1
    private var shrinks = false
    private var widest = 0
    private var tailPaint: Paint? = null
    private var tailSize = 0f
    private var tailGap = 0f

    /** What is written, broken into the lines that fit the width [brokenFor]. */
    private var lines: List<String> = emptyList()
    private var brokenFor = NOT_YET

    var side = Side.START
        set(value) {
            field = value
            invalidate()
        }

    var color: Int
        get() = paint.color
        set(value) {
            if (paint.color == value) return
            paint.color = value
            invalidate()
        }

    var text: String = ""
        set(value) {
            if (field == value) return
            field = value
            brokenFor = NOT_YET
            // A line in a place of fixed size needs no new layout. That keeps the seconds of a song cheap.
            if (most == 1 && hasPlace() && layoutParams?.width != WRAP) breakFor(inner()) else requestLayout()
            invalidate()
        }

    /** A unit behind a number, smaller but on the same line. See [tail] for its look. */
    var unitText: String = ""
        set(value) {
            if (field == value) return
            field = value
            brokenFor = NOT_YET
            requestLayout()
            invalidate()
        }

    /** How [unitText] is written, and how far it stands from the number. */
    fun tail(size: Number, gap: Number, weight: Weight = Weight.MEDIUM): Label {
        tailSize = size.toFloat() * unit
        tailGap = gap.toFloat() * unit
        tailPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = fonts[weight]
            textSize = tailSize
        }
        return this
    }

    /** [size] and [line] in units of the design; a line of 0 is as high as the font wants it. */
    fun type(size: Number, weight: Weight, line: Number = 0, spacing: Number = 0) {
        this.size = size.toFloat() * unit
        this.line = line.toFloat() * unit
        this.spacing = spacing.toFloat()
        running = weight == Weight.REGULAR
        paint.typeface = fonts[weight]
        paint.textSize = this.size
        brokenFor = NOT_YET
        requestLayout()
        invalidate()
    }

    /** At most [count] lines, then three dots. */
    fun lines(count: Int): Label {
        most = count
        return this
    }

    /** Digits of equal width, so that a changing number does not make the text jump. */
    fun even(): Label {
        digits = true
        return this
    }

    /** Never wider than this many pixels, however much room there is. */
    fun widest(pixels: Int): Label {
        widest = pixels
        return this
    }

    /** Rather writes smaller than cutting off: for values in tiles and buttons. */
    fun shrinks(): Label {
        shrinks = true
        return this
    }

    /** How wide the text is at its full size, on one line. */
    fun wide(): Int {
        val now = paint.textSize
        paint.textSize = size
        return ceil(widthOf(shown(text))).toInt().also { paint.textSize = now }
    }

    /** What the padding leaves for the text, or less. */
    private fun inner() = (width - paddingLeft - paddingRight).let { if (widest in 1 until it) widest else it }

    private fun hasPlace() = width > 0 && !isLayoutRequested

    private fun ascent() = paint.textSize.roundToInt()

    private fun natural() = ascent() + (paint.textSize * 0.2f).roundToInt()

    private fun lineHeight() = if (line > 0) line * paint.textSize / size else natural().toFloat()

    private fun shown(text: String) = if (digits) even(text) else text

    private fun widthOf(text: String): Float =
        if (text.isEmpty()) 0f else paint.measureText(text) + text.length * spacing * paint.textSize

    private fun tailWidth(): Float {
        val paint = tailPaint ?: return 0f
        return if (unitText.isEmpty()) 0f else tailGap + paint.measureText(unitText)
    }

    private fun breakFor(width: Int) {
        if (brokenFor == width) return
        brokenFor = width
        paint.textSize = size
        tailPaint?.textSize = tailSize
        val text = shown(text)
        if (shrinks && width > 0) {
            // With several lines only a single word can be too wide.
            val parts = text.split(if (most > 1) ' ' else '\n', '\n')
            var part = 1f
            // Android rounds the width of each letter in its own way, so the first try may miss by a little.
            for (step in 1..5) {
                val wide = parts.maxOf { widthOf(it) } + tailWidth()
                if (wide <= width || part <= SMALLEST) break
                part = maxOf(part * width / wide * 0.995f, SMALLEST)
                paint.textSize = size * part
                tailPaint?.textSize = tailSize * part
            }
        }
        lines = LineBreaker(most, running) { widthOf(it) }.lines(text, if (width < 0) Float.MAX_VALUE else width.toFloat())
    }

    private fun isCentred(): Boolean = when (val params = layoutParams) {
        is FrameLayout.LayoutParams -> params.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.CENTER_VERTICAL
        is LinearLayout.LayoutParams -> params.gravity == -1 && (parent as? LinearLayout)?.orientation == LinearLayout.HORIZONTAL
        else -> false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val free = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
        val pad = paddingLeft + paddingRight
        val room = (if (free) -1 else (MeasureSpec.getSize(widthMeasureSpec) - pad).coerceAtLeast(0)).let { if (widest in 1 until it || it < 0 && widest > 0) widest else it }
        breakFor(room)
        val wide = maxOf(ceil((lines.maxOfOrNull { widthOf(it) } ?: 0f) + tailWidth()).toInt() + pad, suggestedMinimumWidth)
        // In the middle of an even place an odd height would stand half a pixel too high.
        val high = (lines.size.coerceAtLeast(1) * lineHeight()).roundToInt().let { if (it % 2 == 1 && isCentred()) it + 1 else it }
        setMeasuredDimension(
            when (MeasureSpec.getMode(widthMeasureSpec)) {
                MeasureSpec.EXACTLY -> MeasureSpec.getSize(widthMeasureSpec)
                MeasureSpec.AT_MOST -> min(MeasureSpec.getSize(widthMeasureSpec), wide)
                else -> wide
            },
            resolveSize(high, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        breakFor(inner())
        val room = width - paddingLeft - paddingRight
        val lineHeight = lineHeight()
        // Text in a place that is higher than its lines stands in the middle.
        var top = (height - lines.size * lineHeight) / 2
        for (text in lines) {
            val wide = widthOf(text) + tailWidth()
            val x = paddingLeft + when (side) {
                Side.START -> 0f
                Side.CENTER -> (room - wide) / 2
                Side.END -> room - wide
            }
            val baseline = (top + (lineHeight - natural()) / 2 + ascent()).roundToInt().toFloat()
            write(canvas, text, x, baseline)
            tailPaint?.let {
                it.color = paint.color
                canvas.drawText(unitText, x + widthOf(text) + tailGap, baseline, it)
            }
            top += lineHeight
        }
    }

    private fun write(canvas: Canvas, text: String, x: Float, baseline: Float) {
        val large = paint.textSize >= LARGE
        if (spacing == 0f && !large) {
            canvas.drawText(text, x, baseline, paint)
            return
        }
        val advances = FloatArray(text.length)
        paint.getTextWidths(text, advances)
        var at = x
        for (i in text.indices) {
            if (large) {
                canvas.translate(at, baseline)
                canvas.drawPath(outline(text[i]), paint)
                canvas.translate(-at, -baseline)
            } else {
                canvas.drawText(text, i, i + 1, at, baseline, paint)
            }
            at += advances[i] + spacing * paint.textSize
        }
    }

    /**
     * The graphics chip of older Androids has no room for letters this large and leaves them out. Drawn as shapes
     * they appear, and because each shape is kept, the chip has to prepare it only once.
     */
    private fun outline(char: Char): Path = outlines.getOrPut(Triple(char, paint.textSize, paint.typeface)) {
        Path().also { paint.getTextPath(char.toString(), 0, 1, 0f, 0f, it) }.sized()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.text = if (unitText.isEmpty()) text else "$text $unitText"
    }

    companion object {
        private const val WRAP = -2

        /** Not the same as -1, which stands for as much room as the text wants. */
        private const val NOT_YET = -2
        private const val LARGE = 120f
        private const val SMALLEST = 0.6f
        private val outlines = HashMap<Any, Path>()

        /** The fonts carry their digits of equal width at U+E030, see tools/fonts.py. */
        fun even(text: String): String {
            if (text.none { it in '0'..'9' }) return text
            return String(CharArray(text.length) { if (text[it] in '0'..'9') text[it] + 0xE000 else text[it] })
        }
    }
}

/** Breaks a text into lines, at most [most] of them. In [running] text no short word stands alone on the last line. */
class LineBreaker(private val most: Int, private val running: Boolean = false, private val width: (String) -> Float) {
    fun lines(text: String, room: Float): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (part in text.split('\n')) {
            if (width(part) <= room) out += part else out += wrap(part, room)
        }
        if (out.size <= most) return out
        val kept = out.subList(0, most - 1).toMutableList()
        kept += cut(out.subList(most - 1, out.size).joinToString(" "), room)
        return kept
    }

    private fun wrap(text: String, room: Float): List<String> {
        if (most == 1) return listOf(cut(text, room))
        val words = text.split(' ')
        val space = width(" ")
        val wide = FloatArray(words.size) { width(words[it]) }
        var ends = ArrayList<Int>()
        var line = -space
        for (i in words.indices) {
            line += space + wide[i]
            if (i > 0 && line > room) {
                ends.add(i)
                line = wide[i]
            }
        }
        ends.add(words.size)
        if (running && ends.size in 2..most) even(wide, space, room, ends.size)?.let { ends = it }
        return ends.mapIndexed { i, end -> words.subList(if (i == 0) 0 else ends[i - 1], end).joinToString(" ") }.map { if (width(it) > room) cut(it, room) else it }
    }

    /**
     * Where each of [count] lines ends: all but the last one as full as the others, and the last one with more than a
     * single short word. That is how the design's "text-wrap: pretty" breaks them. Null if a word is wider than the room.
     */
    private fun even(wide: FloatArray, space: Float, room: Float, count: Int): ArrayList<Int>? {
        val words = wide.size
        val ends = Array(count) { IntArray(words) { words } }
        // What it costs to break everything from a word on, first for the last line, then upwards.
        var below = FloatArray(words + 1) { i ->
            var line = -space
            for (j in i until words) line += space + wide[j]
            if (i == words || line > room) NEVER else if (i == words - 1 && line < room / 3) LONELY else 0f
        }
        for (at in count - 2 downTo 0) {
            val here = FloatArray(words + 1) { NEVER }
            for (i in 0 until words) {
                var line = -space
                for (j in i until words) {
                    line += space + wide[j]
                    if (line > room) break
                    val cost = below[j + 1] + (room - line) * (room - line)
                    if (cost < here[i]) {
                        here[i] = cost
                        ends[at][i] = j + 1
                    }
                }
            }
            below = here
        }
        if (below[0] >= NEVER) return null
        val out = ArrayList<Int>()
        for (at in 0 until count) out.add(ends[at][out.lastOrNull() ?: 0])
        return out
    }

    private fun cut(text: String, room: Float): String {
        if (width(text) <= room) return text
        var low = 0
        var high = text.length
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (width(text.substring(0, middle).trimEnd() + "…") <= room) low = middle else high = middle - 1
        }
        return text.substring(0, low).trimEnd() + "…"
    }

    private companion object {
        const val LONELY = 1e12f
        const val NEVER = 1e30f
    }
}
