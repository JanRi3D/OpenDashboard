package me.ri3d.opendashboard.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import me.ri3d.opendashboard.BuildConfig
import me.ri3d.opendashboard.platform.Fault
import org.opendashboard.engine.scene.Action
import org.opendashboard.engine.scene.ActionHost
import org.opendashboard.engine.scene.Layer
import org.opendashboard.engine.scene.Scene
import org.opendashboard.engine.scene.SceneNode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/**
 * Shows a [Scene]: one View for each of its layers, at most one update per screen refresh, and touch.
 *
 * What the theme draws cannot reach two things: a long press with three fingers, which always opens the
 * launcher's own menu, and the badge that marks invented data.
 */
@SuppressLint("ViewConstructor")
class SceneView(context: Context, private val host: Host) : FrameLayout(context) {
    interface Host : ActionHost {
        /** The scene has to be built anew: the size changed, or a size token did. */
        fun onSceneOutdated(width: Int, height: Int)

        /** A sideways swipe leads to [page], the next one with [step] 1, the one before with -1. */
        fun onPageSwiped(page: String, step: Int)

        /** The user has seen the warning at the bottom and wants what is under it. */
        fun onAlarmTapped()

        /** The reserved gesture. */
        fun onReservedGesture()

        /** Evaluating or drawing the theme failed. */
        fun onSceneFailure(error: Throwable)
    }

    private var scene: Scene? = null
    private var painter: Painter? = null
    private val layers = ArrayList<LayerView>()

    /** Where the layout area starts: not at 0 when the theme has bars around it. */
    private var originX = 0f
    private var originY = 0f

    /** Set to mark invented data. */
    var badge: String? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** A warning of the car that the theme does not show. Nothing a theme draws can cover it. */
    var alarm: String? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    /** Frames drawn and the longest update so far, for the diagnostics screen. */
    var frames = 0
        private set
    var longestUpdateMillis = 0.0
        private set
    var lastUpdateMillis = 0.0
        private set

    private var scheduled = false
    private val onFrame = Choreographer.FrameCallback { nanos ->
        scheduled = false
        update(nanos / 1_000_000.0)
    }

    fun show(next: Scene, with: Painter) {
        stopFling()
        release()
        scene = next
        painter = with
        with.scale = next.match.scale.toFloat()
        originX = floor((width - next.match.width * next.match.scale) / 2.0 + 0.5).toFloat()
        originY = floor((height - next.match.height * next.match.scale) / 2.0 + 0.5).toFloat()
        for (l in layers) l.layer = null
        requestFrame()
    }

    val shownScene: Scene? get() = scene

    /** Something the scene shows may have changed. Cheap; call it as often as needed. */
    fun requestFrame() {
        if (scheduled || scene == null) return
        scheduled = true
        Choreographer.getInstance().postFrameCallback(onFrame)
    }

    /** Pictures arrived: the drawing is the same, but what it names looks different now. */
    fun redraw() {
        for (l in layers) l.invalidate()
    }

    private fun update(millis: Double) {
        val s = scene ?: return
        val start = System.nanoTime()
        try {
            if (s.needsRebuild) {
                host.onSceneOutdated(width, height)
                return
            }
            fling(millis)
            if (BuildConfig.DEBUG) Fault.strike(context, s.theme.id)
            val frame = s.update(millis)
            val count = frame.layers.size
            for (i in 0 until count) {
                val view = if (i < layers.size) layers[i] else LayerView(context).also {
                    layers.add(it)
                    addView(it, i, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                }
                val layer = frame.layers[i]
                if (view.layer !== layer) {
                    view.layer = layer
                    view.invalidate()
                } else if (layer.changed) {
                    view.invalidate()
                }
                val visibility = if (layer.size == 0) GONE else VISIBLE
                if (view.visibility != visibility) view.visibility = visibility
            }
            while (layers.size > count) removeView(layers.removeAt(layers.size - 1))
            if (s.isMoving || flinging != null) requestFrame()
        } catch (e: Exception) {
            fail(e)
        } catch (e: StackOverflowError) {
            fail(e)
        }
        lastUpdateMillis = (System.nanoTime() - start) / 1e6
        if (frames > 2 && lastUpdateMillis > longestUpdateMillis) longestUpdateMillis = lastUpdateMillis
        frames++
    }

    private fun fail(e: Throwable) {
        Log.e("OpenDashboard", "The theme failed", e)
        scene = null
        post { host.onSceneFailure(e) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) post { host.onSceneOutdated(w, h) }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val unit = min(width, height) / 720f
        alarm?.let { warn(canvas, it, unit) }
        val label = badge ?: return
        badgePaint.textSize = 20f * unit
        val w = badgePaint.measureText(label) + 28f * unit
        val left = (width - w) / 2f
        badgePaint.color = Color.rgb(255, 178, 36)
        canvas.drawRect(left, 0f, left + w, 30f * unit, badgePaint)
        badgePaint.color = Color.BLACK
        canvas.drawText(label, width / 2f, 22f * unit, badgePaint)
    }

    private fun warn(canvas: Canvas, text: String, unit: Float) {
        val high = 64f * unit
        badgePaint.color = Color.rgb(176, 0, 32)
        canvas.drawRect(0f, height - high, width.toFloat(), height.toFloat(), badgePaint)
        badgePaint.color = Color.WHITE
        badgePaint.textSize = 28f * unit
        val room = width - 2 * high
        val fitting = badgePaint.breakText(text, true, room, null)
        val shown = if (fitting < text.length) text.take(maxOf(fitting - 1, 0)) + "…" else text
        canvas.drawText(shown, width / 2f, height - 22f * unit, badgePaint)
        // A cross: one touch puts it away.
        badgePaint.strokeWidth = 3f * unit
        val (x, y, r) = Triple(width - high / 2, height - high / 2, 9f * unit)
        canvas.drawLine(x - r, y - r, x + r, y + r, badgePaint)
        canvas.drawLine(x - r, y + r, x + r, y - r, badgePaint)
    }

    private var alarmPressed = false

    private fun onAlarm(y: Float): Boolean = alarm != null && y > height - 64f * min(width, height) / 720f

    private inner class LayerView(context: Context) : View(context) {
        var layer: Layer? = null

        override fun onDraw(canvas: Canvas) {
            val l = layer ?: return
            val p = painter ?: return
            val saved = canvas.save()
            canvas.translate(originX, originY)
            try {
                p.draw(canvas, l.ops, l.size)
            } catch (e: Exception) {
                fail(e)
            }
            canvas.restoreToCount(saved)
        }

        override fun hasOverlappingRendering(): Boolean = false
    }

    // ---------------------------------------------------------------- touch

    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 1.5f
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var pressed: SceneNode? = null
    private var scrolling: SceneNode? = null

    /** The finger moves the whole page sideways. */
    private var swiping = false

    /** Where the content would be if it could stand between two pixels. */
    private var scrollExact = 0.0
    private var decided = false
    private var velocity: VelocityTracker? = null

    private val longPress = Runnable {
        val node = pressed ?: return@Runnable
        val s = scene ?: return@Runnable
        if (!node.hasLongPress) return@Runnable
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        release()
        decided = true
        guarded { s.longPress(node, host) }
        requestFrame()
    }

    private val reserved = Runnable {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        host.onReservedGesture()
    }

    private fun sceneX(x: Float): Double = (x - originX) / scene!!.match.scale

    private fun sceneY(y: Float): Double = (y - originY) / scene!!.match.scale

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val s = scene
        if (event.actionMasked == MotionEvent.ACTION_DOWN) alarmPressed = onAlarm(event.y)
        if (alarmPressed) {
            if (event.actionMasked == MotionEvent.ACTION_UP && onAlarm(event.y)) host.onAlarmTapped()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = downX
                lastY = downY
                decided = false
                // A finger on moving content stops it and does nothing else.
                if (flinging != null) {
                    stopFling()
                    decided = true
                }
                scrolling = null
                swiping = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
                velocity?.addMovement(event)
                if (s != null && !decided) {
                    closeInput(s.hitTest(sceneX(downX), sceneY(downY), REACH))
                    pressed = s.hitTest(sceneX(downX), sceneY(downY), REACH)
                    if (pressed != null) {
                        s.setPressed(pressed)
                        postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                        requestFrame()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                release()
                stopSwipe()
                decided = true
                removeCallbacks(reserved)
                if (event.pointerCount == 3) postDelayed(reserved, RESERVED_MILLIS)
            }

            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                if (s != null) move(s, event.x, event.y)
            }

            MotionEvent.ACTION_POINTER_UP -> removeCallbacks(reserved)
            MotionEvent.ACTION_UP -> {
                removeCallbacks(reserved)
                val node = pressed
                val content = scrolling
                release()
                if (s != null && node != null) {
                    playSoundEffect(SoundEffectConstants.CLICK)
                    guarded { s.tap(node, host) }
                    requestFrame()
                } else if (s != null && swiping) {
                    swiping = false
                    velocity?.computeCurrentVelocity(1000)
                    val by = (event.x - downX) / s.match.scale
                    guarded {
                        val page = s.endSwipe(by, (velocity?.xVelocity ?: 0f) / s.match.scale)
                        if (page != null) host.onPageSwiped(page, if (by < 0) 1 else -1)
                    }
                    requestFrame()
                } else if (s != null && content != null) {
                    velocity?.computeCurrentVelocity(1000)
                    val v = -((if (content.scrollsSideways) velocity?.xVelocity else velocity?.yVelocity) ?: 0f) / s.match.scale
                    if (abs(v) > 120.0) {
                        flinging = content
                        flingSpeed = v
                        flingTime = Double.NaN
                        requestFrame()
                    }
                }
                scrolling = null
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(reserved)
                release()
                stopSwipe()
                scrolling = null
            }
        }
        return true
    }

    private fun move(s: Scene, x: Float, y: Float) {
        if (!decided && (abs(x - downX) > slop || abs(y - downY) > slop)) {
            val sideways = abs(x - downX) > abs(y - downY)
            val target = s.scrollTarget(sceneX(downX), sceneY(downY), sideways)
            if (target != null) {
                decided = true
                release()
                scrolling = target
                scrollExact = target.scrollOffset
                lastX = x
                lastY = y
            } else if (sideways && s.canSwipe) {
                decided = true
                release()
                swiping = true
            } else if (s.hitTest(sceneX(x), sceneY(y), REACH) !== pressed) {
                decided = true
                release()
            }
        }
        if (swiping) {
            s.dragPage((x - downX) / s.match.scale)
            requestFrame()
        }
        val content = scrolling ?: return
        scrollExact += (if (content.scrollsSideways) lastX - x else lastY - y) / s.match.scale
        scrollExact = scrollExact.coerceIn(0.0, content.scrollRange)
        lastX = x
        lastY = y
        if (s.scrollTo(content, onPixel(s, scrollExact))) requestFrame()
    }

    /** Content moves by whole device pixels, so letters and edges keep their distances. */
    private fun onPixel(s: Scene, offset: Double): Double = floor(offset * s.match.scale + 0.5) / s.match.scale

    /** A second finger or the system took over: the page goes back to its place. */
    private fun stopSwipe() {
        if (!swiping) return
        swiping = false
        scene?.endSwipe(0.0, 0.0)
        requestFrame()
    }

    private fun release() {
        removeCallbacks(longPress)
        if (pressed != null) {
            pressed = null
            scene?.setPressed(null)
            requestFrame()
        }
    }

    private inline fun guarded(action: () -> Unit) {
        try {
            action()
        } catch (e: RuntimeException) {
            fail(e)
        }
    }

    private var flinging: SceneNode? = null
    private var flingSpeed = 0.0
    private var flingTime = Double.NaN

    private fun stopFling() {
        flinging = null
    }

    private fun fling(now: Double) {
        val node = flinging ?: return
        val s = scene ?: return
        if (flingTime.isNaN()) {
            flingTime = now
            return
        }
        val seconds = min(0.05, (now - flingTime) / 1000.0)
        flingTime = now
        scrollExact += flingSpeed * seconds
        // Friction: the speed halves about every quarter of a second.
        flingSpeed *= 1.0 - min(1.0, seconds * 2.8)
        val end = scrollExact <= 0.0 || scrollExact >= node.scrollRange
        scrollExact = scrollExact.coerceIn(0.0, node.scrollRange)
        s.scrollTo(node, onPixel(s, scrollExact))
        if (end || abs(flingSpeed) < 30.0) flinging = null
    }

    // ---------------------------------------------------------------- typing

    private var input: EditText? = null
    private var inputState: String? = null

    /**
     * Opens the keyboard for a text of the theme. The text itself is drawn by the theme; an invisible field of the
     * platform takes the keys, because every keyboard app knows how to talk to one.
     */
    fun edit(state: String, node: String) {
        val s = scene ?: return
        val field = input ?: EditText(context).also {
            it.setBackgroundColor(Color.TRANSPARENT)
            it.setTextColor(Color.TRANSPARENT)
            // Names of apps and people are not in any dictionary, and keyboards like to correct them.
            it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            it.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            it.isCursorVisible = false
            it.setOnEditorActionListener { _, _, _ ->
                val writing = inputNode.takeIf { inputState != null }
                closeInput(null)
                val on = scene
                val node = writing?.let { id -> on?.find(id) }
                if (on != null && node != null) guarded { on.submit(node, host) }
                requestFrame()
                true
            }
            it.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(t: Editable) {
                    val name = inputState ?: return
                    scene?.state?.setText(name, t.toString())
                    requestFrame()
                }
            })
            addView(it, LayoutParams(2, 2, Gravity.TOP or Gravity.START))
            input = it
        }
        inputState = null
        field.setText(s.state.text(state) ?: "")
        field.setSelection(field.text.length)
        inputState = state
        inputNode = node
        field.requestFocus()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
    }

    private var inputNode = ""

    /** Puts the keyboard away unless [next] is the field being written into. */
    fun closeInput(next: SceneNode?) {
        val field = input ?: return
        if (inputState == null || next?.id == inputNode) return
        inputState = null
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(field.windowToken, 0)
        field.clearFocus()
    }

    private companion object {
        /** A target smaller than this many design units also answers beside its box. */
        const val REACH = 72.0
        const val RESERVED_MILLIS = 700L
    }
}
