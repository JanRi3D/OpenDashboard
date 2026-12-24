package me.ri3d.dashboard.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.IconView
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.rgb
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import kotlin.math.abs
import kotlin.math.roundToInt

/** A switch. It only shows; the row around it is what is tapped. */
class Toggle(
    private val kit: Kit, private val wide: Number = 84, private val high: Number = 46, private val knob: Number = 34, private val edge: Int = Shop.SWITCH_EDGE,
) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()

    var on = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(kit.px(wide), kit.px(high))

    override fun onDraw(canvas: Canvas) {
        val round = height / 2f
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        paint.style = Paint.Style.FILL
        if (on) {
            paint.color = kit.colors.text
            canvas.drawRoundRect(area, round, round, paint)
        } else {
            val line = kit.of(2)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = line
            paint.color = edge
            area.inset(line / 2, line / 2)
            canvas.drawRoundRect(area, round, round, paint)
            paint.style = Paint.Style.FILL
        }
        paint.color = if (on) kit.colors.ground else kit.colors.muted
        val radius = kit.of(knob) / 2
        canvas.drawCircle(if (on) width - round else round, round, radius, paint)
    }
}

/** The round mark of a choice in a list. */
class Dot(private val kit: Kit) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    var on = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(kit.px(38), kit.px(38))

    override fun onDraw(canvas: Canvas) {
        val middle = width / 2f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = kit.of(3)
        paint.color = if (on) kit.colors.text else Shop.SWITCH_EDGE
        canvas.drawCircle(middle, middle, middle - kit.of(1.5), paint)
        if (!on) return
        paint.style = Paint.Style.FILL
        canvas.drawCircle(middle, middle, kit.of(9), paint)
    }
}

/** A small square with a tick, for lists in which several things can be chosen. */
fun Host.tick(place: Place = Place()): Box = put(Box(kit), if (place.w.toInt() == -2) size(40, 40) else place) {
    ground(Plate(kit).round(12).apply { border = 3f })
    icon(Icon.CHECK, 24, 3, place = Place(align = Gravity.CENTER))
}

fun Box.tick(on: Boolean) {
    plate.fill = if (on) kit.colors.text else 0
    plate.edge = if (on) kit.colors.text else Shop.SWITCH_EDGE
    (getChildAt(0) as IconView).run {
        color = kit.colors.ground
        shown = on
    }
}

/** Several choices beside each other, of which one holds. */
class Segments(
    kit: Kit, names: List<String>, size: Number, inner: Number, private val least: Number, private val pad: Number, private val pick: (Int) -> Unit,
) : Stack(kit, false, 0) {
    private val labels = names.mapIndexed { i, name ->
        text(name, size, Weight.SEMI, place = size(h = FILL), side = Label.Side.CENTER).shrinks().apply {
            ground(Plate(kit).round(inner))
            tap(name) { pick(i) }
        }
    }

    /** The one that holds, or -1. */
    var at = -2
        set(value) {
            if (field == value) return
            field = value
            for ((i, label) in labels.withIndex()) {
                val on = i == value
                label.isSelected = on
                label.plate.fill = if (on) kit.colors.text else 0
                label.color = if (on) kit.colors.ground else kit.colors.text
            }
        }

    /** Room that is left over is shared evenly. If there is too little, first the gaps give way, then all words alike. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val wide = labels.map { it.wide() }
        var side = kit.px(pad)
        var least = kit.px(least)
        var tight = false
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && wide.sumOf { maxOf(it + 2 * side, least) } > room) {
            least = 0
            side = ((room - wide.sum()) / (2 * wide.size)).coerceIn(kit.px(5), side)
            tight = wide.sum() + 2 * side * wide.size > room
        }
        for ((i, label) in labels.withIndex()) {
            label.setPadding(side, 0, side, 0)
            label.minimumWidth = least
            (label.layoutParams as LayoutParams).weight = if (tight) wide[i].toFloat() else 1f
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

fun Host.segments(
    place: Place, names: List<String>, size: Number = 20, radius: Number = 18, inner: Number = 14, least: Number = 92, pad: Number = 15,
    fill: Int = 0, frame: Number = 4, pick: (Int) -> Unit,
): Segments = put(Segments(kit, names, size, inner, least, pad, pick), place) {
    plate(kit, fill, radius, kit.colors.edge)
    pad(kit, frame, frame)
}

/** Something that can be dragged from side to side. */
@SuppressLint("ClickableViewAccessibility")
abstract class Slider(protected val kit: Kit, private val changed: (Float, Boolean) -> Unit) : View(kit.context) {
    /** Where it stands, from 0 to 1. A drag moves it at once; what the car says comes later. */
    var part = 0f
        set(value) {
            if (field == value || held) return
            field = value
            invalidate()
        }
    private var held = false
    private var startX = 0f
    private val slop = ViewConfiguration.get(kit.context).scaledTouchSlop

    /** The steps it stops at, or 0. */
    var steps = 0
    var says: (Float) -> String = { "${(it * 100).roundToInt()}%" }

    init {
        isFocusable = true
    }

    protected fun set(x: Float, done: Boolean) {
        var to = (x / width).coerceIn(0f, 1f)
        if (steps > 0) to = (to * steps).roundToInt() / steps.toFloat()
        val moved = to != part
        val was = held
        held = false
        part = to
        held = was && !done
        if (moved || done) changed(to, done)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                isPressed = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!held && abs(event.x - startX) > slop) {
                    held = true
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (held) set(event.x, false)
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                set(event.x, true)
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                held = false
            }
        }
        return true
    }

    /** The knob or the arrow keys of the radio. */
    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        val by = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else return super.onKeyDown(code, event)
        step(by)
        return true
    }

    private fun step(by: Int) {
        val to = (part + by / (if (steps > 0) steps else 20).toFloat()).coerceIn(0f, 1f)
        part = to
        changed(to, true)
    }

    @Suppress("DEPRECATION")
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.text = says(part)
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val by = if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) 1 else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) -1 else 0
        if (by != 0) step(by)
        return by != 0 || super.performAccessibilityAction(action, arguments)
    }
}

/** A field that fills from the left, with its name on it: the fan, the seats, the brightness. */
class Level(kit: Kit, private val name: String, steps: Int, changed: (Float, Boolean) -> Unit) : Slider(kit, changed) {
    private val plate = Plate(kit).round(18).apply {
        fill = kit.colors.tile
        edge = kit.colors.edge
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = kit.fonts[Weight.SEMI]
        textSize = kit.of(25)
        color = kit.colors.text
    }
    private val area = RectF()
    private val filled = if (kit.colors.light) kit.colors.edge else Shop.SLIDER

    init {
        this.steps = steps
        contentDescription = name
    }

    override fun onDraw(canvas: Canvas) {
        val line = kit.of(2)
        val round = kit.of(18)
        plate.setBounds(0, 0, width, height)
        plate.draw(canvas)
        val to = (width - 2 * line) * part
        if (to > 0) {
            // The end of the filled part is straight, only the corners of the field are round.
            paint.color = filled
            canvas.save()
            canvas.clipRect(line, line, line + to, height - line)
            area.set(line, line, width - line, height - line)
            canvas.drawRoundRect(area, round - line, round - line, paint)
            canvas.restore()
        }
        val base = height / 2f + words.textSize * 0.35f
        words.textAlign = Paint.Align.LEFT
        val room = width - kit.of(60)
        val value = says(part)
        if (name.isEmpty()) return canvas.drawText(value, kit.of(30), base, words)
        val valueWide = words.measureText(value)
        words.textScaleX = 1f
        val nameWide = words.measureText(name)
        if (nameWide > room - valueWide - kit.of(12)) words.textScaleX = ((room - valueWide - kit.of(12)) / nameWide).coerceAtLeast(0.7f)
        canvas.drawText(name, kit.of(30), base, words)
        words.textScaleX = 1f
        words.textAlign = Paint.Align.RIGHT
        canvas.drawText(value, width - kit.of(30), base, words)
    }
}

/** A thin line with a knob: the place in a song. */
@SuppressLint("ClickableViewAccessibility")
class Seek(kit: Kit, changed: (Float, Boolean) -> Unit) : Slider(kit, changed) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()

    /** A song that cannot be moved shows no knob. */
    var knob = true
        set(value) {
            field = value
            isEnabled = value
            invalidate()
        }

    override fun onTouchEvent(event: MotionEvent) = knob && super.onTouchEvent(event)

    override fun onDraw(canvas: Canvas) {
        val middle = height / 2f
        val half = kit.of(3)
        fun line(to: Float, color: Int) {
            paint.color = color
            area.set(0f, middle - half, to, middle + half)
            canvas.drawRoundRect(area, half, half, paint)
        }
        line(width.toFloat(), kit.colors.text.fade(0.24f))
        line(width * part, kit.colors.text)
        if (!knob) return
        val radius = kit.of(12)
        canvas.drawCircle(width * part, middle, radius, paint)
    }
}

/** All colours beside each other, with a knob that shows the chosen one. */
class Rainbow(kit: Kit, changed: (Float, Boolean) -> Unit) : Slider(kit, changed) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, TRACK, floatArrayOf(0f, .17f, .33f, .5f, .67f, .83f, 1f), Shader.TileMode.CLAMP)
    }

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val middle = height / 2f
        val half = kit.of(10)
        area.set(0f, middle - half, width.toFloat(), middle + half)
        canvas.drawRoundRect(area, half, half, paint)
        val x = width * part
        ring.color = kit.colors.text
        canvas.drawCircle(x, middle, kit.of(22), ring)
        ring.color = color(part)
        canvas.drawCircle(x, middle, kit.of(18), ring)
    }

    companion object {
        private val TRACK = intArrayOf(0xFF5A4A, 0xFFD35A, 0x7BD977, 0x6FE3E3, 0x5B9DFF, 0xC07BFF, 0xFF5A4A).map { rgb(it) }.toIntArray()

        /** As in the design: hsl(h, 95%, 68%). */
        fun color(part: Float): Int {
            val light = 0.68f
            val chroma = (1 - abs(2 * light - 1)) * 0.95f
            val value = light + chroma / 2
            return Color.HSVToColor(floatArrayOf(part * 360 % 360, chroma / value, value))
        }

        fun part(color: Int): Float = FloatArray(3).also { Color.colorToHSV(color, it) }[0] / 360
    }
}

/** A field to write into, with the look of the design. */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
class Field(kit: Kit, size: Number, hint: String, start: String, most: Int = 40, private val done: () -> Unit = {}, typed: (String) -> Unit) : EditText(kit.context) {
    init {
        ground(null)
        setPadding(0, 0, 0, 0)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        typeface = kit.fonts[Weight.MEDIUM]
        setTextSize(TypedValue.COMPLEX_UNIT_PX, kit.of(size))
        setTextColor(kit.colors.text)
        setHintTextColor(kit.colors.muted)
        this.hint = hint
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        // In landscape, Android would otherwise cover the whole page with a field of its own.
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        filters = arrayOf(InputFilter.LengthFilter(most))
        setSingleLine()
        setText(start)
        setSelection(text.length)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable) = typed(text.toString())
        })
        setOnEditorActionListener { _, _, _ ->
            hideKeys()
            done()
            true
        }
    }

    fun hideKeys() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
        clearFocus()
    }

    /** Opens the keys at once, for a page that is there to write something. */
    fun showKeys() {
        requestFocus()
        postDelayed({ (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(this, 0) }, 150)
    }
}

/** The field with the magnifying glass. */
fun Host.search(place: Place, hint: String, start: String, size: Number = 25, fill: Int = kit.colors.tile, icon: Number = 28, stroke: Number = 1.8, typed: (String) -> Unit): Field {
    lateinit var field: Field
    row(place, 16) {
        plate(kit, fill, 18, kit.colors.edge)
        pad(kit, 26, 0, 20, 0)
        icon(Icon.SEARCH, icon, stroke)
        field = put(Field(kit, size, hint, start, typed = typed), size(h = FILL, grow = 1))
        tap(hint) { field.showKeys() }
    }
    return field
}
