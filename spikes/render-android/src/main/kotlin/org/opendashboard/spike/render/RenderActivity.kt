package org.opendashboard.spike.render

import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.opengl.GLES20
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.startCoroutine
import kotlin.coroutines.suspendCoroutine

private const val TAG = "ODRender"
private const val RESULT_FILE = "render-results.txt"

/** Result lines go to the log and are appended to a file in every place that accepts one, a USB stick included. */
object Results {
    private var places: List<File>? = null

    fun places(context: Context): List<File> {
        places?.let { return it }
        val candidates = ArrayList<File>()
        context.getExternalFilesDir(null)?.let { candidates.add(it) }
        val roots = LinkedHashSet<File>()
        @Suppress("DEPRECATION")
        roots.add(Environment.getExternalStorageDirectory())
        for (base in listOf("/mnt", "/storage")) {
            File(base).listFiles()?.filter { it.isDirectory && it.canWrite() }?.let { roots.addAll(it) }
        }
        for (root in roots) candidates.add(File(root, "OpenDashboard-probe"))
        val usable = ArrayList<File>()
        for (dir in candidates) {
            try {
                dir.mkdirs()
                val probe = File(dir, ".probe")
                probe.writeText("x")
                probe.delete()
                usable.add(dir)
            } catch (e: Exception) {
                // not writable: skip
            }
        }
        if (usable.isEmpty()) usable.add(context.filesDir)
        places = usable
        return usable
    }

    fun line(context: Context, text: String) {
        Log.i(TAG, text)
        for (dir in places(context)) {
            try {
                FileWriter(File(dir, RESULT_FILE), true).use { it.write(text + "\n") }
            } catch (e: Exception) {
                // a stick that was pulled out: the other copies remain
            }
        }
    }

    fun all(context: Context): String = try {
        File(places(context)[0], RESULT_FILE).readText()
    } catch (e: Exception) {
        ""
    }
}

/** Places one View per layer at the layer's box, scaled so that the 1920 x 720 scene fits the window. */
class SceneRoot(context: Context, private val scene: Scene, private val painter: Painter) : ViewGroup(context) {
    var scale = 1f

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(w, h)
        val s = Math.min(w / scene.width.toFloat(), h / scene.height.toFloat())
        if (s != scale) painter.forget()
        scale = s
        painter.k = s / 64f
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c is LayerView) {
                val k = painter.k
                val left = Math.floor((c.layer.x * k).toDouble()).toInt()
                val top = Math.floor((c.layer.y * k).toDouble()).toInt()
                val right = Math.ceil(((c.layer.x + c.layer.w) * k).toDouble()).toInt()
                val bottom = Math.ceil(((c.layer.y + c.layer.h) * k).toDouble()).toInt()
                c.originX = left
                c.originY = top
                c.measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY))
            } else {
                c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
            }
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c is LayerView) c.layout(c.originX, c.originY, c.originX + c.measuredWidth, c.originY + c.measuredHeight) else c.layout(0, 0, r - l, b - t)
        }
    }
}

/**
 * Spike 0.4. One button runs every experiment and writes the results to a file.
 * This Activity draws with hardware acceleration; [SoftwareActivity] repeats the experiments without.
 *
 *   adb shell am start -n org.opendashboard.spike.render/.RenderActivity --ez auto true [--ez quick true]
 */
open class RenderActivity : Activity() {
    protected open val software = false

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var scene: Scene
    private lateinit var painter: Painter
    private lateinit var root: SceneRoot
    private lateinit var background: LayerView
    private lateinit var page1: LayerView
    private lateinit var page2: LayerView
    private lateinit var tile: LayerView
    private lateinit var clock: LayerView
    private lateinit var value: LayerView
    private lateinit var layerViews: List<LayerView>
    private lateinit var panel: LinearLayout
    private lateinit var status: TextView
    private lateinit var button: Button
    private var createdAt = 0L
    private var quick = false
    private var refreshRate = 60f

    // ---- timing of whole frames ----

    private var traversals = 0
    private var waiter: Continuation<Long>? = null
    private val recorded = LongArray(8192)
    private var recordedCount = 0
    private var recording = false
    private var firstFrameSeen = false

    /**
     * Called just before Android draws the window. The message posted to the front of the queue runs right
     * after that frame's work on the main thread is over, so the difference is the main thread's cost of the frame:
     * recording or drawing every View that changed and, up to Android 4.4, sending it to the graphics chip.
     */
    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        val t0 = System.nanoTime()
        handler.postAtFrontOfQueue {
            val d = System.nanoTime() - t0
            traversals++
            if (recording && recordedCount < recorded.size) recorded[recordedCount++] = d
            val w = waiter
            if (w != null) {
                waiter = null
                w.resume(d)
            }
            if (!firstFrameSeen) {
                firstFrameSeen = true
                firstFrame()
            }
        }
        true
    }

    private suspend fun frame(): Long = suspendCoroutine { c -> Choreographer.getInstance().postFrameCallback { t -> c.resume(t) } }

    private suspend fun pause(ms: Long): Unit = suspendCoroutine { c -> handler.postDelayed({ c.resume(Unit) }, ms) }

    /** Waits for the next frame to be finished and returns its cost in nanoseconds, or -1 if none came. */
    private suspend fun frameWork(): Long = suspendCoroutine { c ->
        waiter = c
        handler.postDelayed({
            if (waiter === c) {
                waiter = null
                c.resume(-1L)
            }
        }, 2000)
    }

    private fun launch(block: suspend () -> Unit) {
        block.startCoroutine(object : Continuation<Unit> {
            override val context: CoroutineContext = EmptyCoroutineContext

            override fun resumeWith(result: Result<Unit>) {
                val failure = result.exceptionOrNull() ?: return
                Log.e(TAG, "run failed", failure)
                line("FAILED: $failure")
                show("The run failed: $failure", "Run again")
            }
        })
    }

    private fun line(text: String) = Results.line(this, text)

    // ---- set-up ----

    override fun onCreate(savedInstanceState: Bundle?) {
        createdAt = SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("render", MODE_PRIVATE)
        quick = intent.getBooleanExtra("quick", false) || prefs.getBoolean("quick", false)
        @Suppress("DEPRECATION")
        refreshRate = windowManager.defaultDisplay.refreshRate.let { if (it < 10f) 60f else it }

        scene = Scene(assets)
        painter = Painter(scene)
        root = SceneRoot(this, scene, painter)
        fun add(name: String): LayerView = LayerView(this, painter, scene.layers.getValue(name)).also { root.addView(it) }
        background = add("background")
        page1 = add("page1")
        page2 = add("page2").apply { visibility = View.INVISIBLE }
        tile = add("tile")
        clock = add("clock")
        value = add("value")
        layerViews = listOf(background, page1, page2, tile, clock, value)

        status = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFFE0E0E0.toInt())
            typeface = Typeface.MONOSPACE
        }
        button = Button(this).apply {
            setOnClickListener {
                panel.visibility = View.GONE
                launch { runHardware() }
            }
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE6101010.toInt())
            setPadding(32, 24, 32, 24)
            addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(ScrollView(this@RenderActivity).apply { addView(status) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        root.addView(panel)
        val automatic = software || intent.getBooleanExtra("auto", false) || prefs.getInt("coldLeft", 0) > 0
        if (automatic) {
            panel.visibility = View.GONE
        } else if (prefs.getBoolean("finished", false)) {
            prefs.edit().putBoolean("finished", false).commit()
            showResults()
        } else {
            show(
                "OpenDashboard rendering test (spike 0.4)\n\nWith the vehicle parked. One run takes about three minutes. The picture changes, " +
                    "stays still for a minute, and the app closes and reopens itself several times.\nDo not touch the screen until the results appear.",
                "Run all experiments",
            )
        }
        setContentView(root)
        root.viewTreeObserver.addOnPreDrawListener(beforeDraw)
    }

    private fun show(text: String, action: String) {
        status.text = text
        button.text = action
        panel.visibility = View.VISIBLE
    }

    private fun showResults() {
        show("Finished. Results are in:\n" + Results.places(this).joinToString("\n") { "  " + File(it, RESULT_FILE).path } + "\n\n" + Results.all(this), "Run again")
    }

    /** Milliseconds since boot at which this process was started, or -1. */
    private fun processStart(): Long {
        if (Build.VERSION.SDK_INT >= 24) return Api24.processStart()
        return try {
            val stat = File("/proc/self/stat").readText()
            // After the name in brackets: state is field 3, the start time field 22, in ticks of 10 ms since boot.
            stat.substring(stat.lastIndexOf(')') + 2).split(' ')[19].toLong() * 10
        } catch (e: Exception) {
            -1
        }
    }

    private fun firstFrame() {
        val now = SystemClock.elapsedRealtime()
        if (software) {
            launch { runSoftware() }
            return
        }
        if (!alreadyStarted) {
            alreadyStarted = true
            val start = processStart()
            val n = prefs.getInt("starts", 0) + 1
            prefs.edit().putInt("starts", n).commit()
            val asleep = now - SystemClock.uptimeMillis()
            line(
                "E1 start $n: process start to first frame ${if (start < 0) "unknown" else "${now - start} ms"}; " +
                    "Activity created to first frame ${now - createdAt} ms; device up for ${now / 1000} s" +
                    (if (asleep > 50) " (of which asleep ${asleep / 1000} s: the first figure may be too large by that)" else ""),
            )
        }
        val left = prefs.getInt("coldLeft", 0)
        when {
            left > 1 -> {
                prefs.edit().putInt("coldLeft", left - 1).commit()
                handler.postDelayed({ restartSoon() }, 400)
            }

            left == 1 -> {
                prefs.edit().putInt("coldLeft", 0).putBoolean("quick", false).commit()
                line("==== run finished ====")
                showResults()
            }

            intent.getBooleanExtra("auto", false) && !prefs.getBoolean("finished", false) -> launch { runHardware() }
        }
    }

    private fun restartSoon() {
        val intent = Intent(this, RenderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) 0x04000000 else 0)
        val pending = PendingIntent.getActivity(this, 1, intent, flags)
        (getSystemService(ALARM_SERVICE) as AlarmManager).set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 1500, pending)
        finish()
        handler.postDelayed({ Process.killProcess(Process.myPid()) }, 300)
    }

    // ---- reporting helpers ----

    private fun stats(values: LongArray, count: Int = values.size): String {
        if (count == 0) return "no samples"
        val v = values.copyOf(count)
        v.sort()
        fun ms(n: Long) = String.format(Locale.ROOT, "%.2f", n / 1e6)
        return "median ${ms(v[count / 2])} / 95th percentile ${ms(v[Math.min(count - 1, Math.ceil(count * 0.95).toInt() - 1)])} / slowest ${ms(v[count - 1])} ms"
    }

    private fun graphicsChip(): String {
        var result = "not available"
        val t = Thread {
            result = try {
                val egl = EGLContext.getEGL() as EGL10
                val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
                egl.eglInitialize(display, IntArray(2))
                val configs = arrayOfNulls<EGLConfig>(1)
                egl.eglChooseConfig(display, intArrayOf(EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT, EGL10.EGL_NONE), configs, 1, IntArray(1))
                val context = egl.eglCreateContext(display, configs[0], EGL10.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, EGL10.EGL_NONE))
                val surface = egl.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE))
                egl.eglMakeCurrent(display, surface, surface, context)
                val max = IntArray(1)
                GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0)
                val s = "${GLES20.glGetString(GLES20.GL_VENDOR)}, ${GLES20.glGetString(GLES20.GL_RENDERER)}, ${GLES20.glGetString(GLES20.GL_VERSION)}; largest texture ${max[0]} px"
                egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                egl.eglDestroySurface(display, surface)
                egl.eglDestroyContext(display, context)
                s
            } catch (e: Throwable) {
                "not available ($e)"
            }
        }
        t.start()
        t.join(3000)
        return result
    }

    private fun header() {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        line("==== OpenDashboard rendering test, run started ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())} ====")
        line("device: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, board ${Build.BOARD}, hardware ${Build.HARDWARE}")
        line("window: ${root.width} x ${root.height} px, $refreshRate refreshes per second; scene 1920 x 720 units at scale ${root.scale}; ${scene.nodes}")
        line("memory per app: ${am.memoryClass} MB (large: ${am.largeMemoryClass} MB); runtime limit ${Runtime.getRuntime().maxMemory() / 1048576} MB")
        line("graphics chip: ${graphicsChip()}")
        line("drawing to the screen in this window: ${if (page1.hardwareCanvas) "hardware" else "SOFTWARE (hardware drawing is not active)"}; largest picture a View may draw: ${page1.largestBitmap} px")
        line("figures: \"frame work\" is the main thread's time for one frame, from just before Android draws the window until it is done.")
        if (Build.VERSION.SDK_INT >= 21) line("note: from Android 5 part of the drawing happens on a second thread that these figures do not see.")
    }

    /** The scene as the painter draws it in software, one picture per way of drawing text. */
    private fun pictures() {
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for ((mode, letter) in listOf(TextMode.STRINGS to "A", TextMode.CHARS to "S", TextMode.PATHS to "C")) {
            for (name in listOf("background", "page1", "tile", "clock", "value")) painter.draw(canvas, scene.layers.getValue(name).frames[0], mode)
            for (dir in Results.places(this)) {
                try {
                    FileOutputStream(File(dir, "render-scene-$letter.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } catch (e: Exception) {
                    // skip this place
                }
            }
        }
        bitmap.recycle()
        line("pictures of the scene (drawn in software) saved as render-scene-A.png, -S.png, -C.png")
    }

    // ---- experiments ----

    private suspend fun configure(layerType: Int, mode: TextMode) {
        for (v in layerViews) {
            v.mode = mode
            v.setLayerType(layerType, null)
            v.invalidate()
        }
        repeat(6) { frame() }
    }

    private suspend fun redraws(what: String, view: LayerView, n: Int, change: (Int) -> Unit) {
        val total = LongArray(n)
        val own = LongArray(n)
        var missed = 0
        for (i in -3 until n) { // three unmeasured rounds first
            frame()
            change(i + 3)
            view.invalidate()
            val t = frameWork()
            if (i >= 0) {
                if (t < 0) missed++
                total[i] = Math.max(t, 0)
                own[i] = view.drawNanos
            }
            frame()
        }
        line("  $what: frame work ${stats(total)}; the layer's own drawing code ${stats(own)}" + (if (missed > 0) "; $missed of $n redraws did not happen" else ""))
    }

    /** E2 and E3 for one combination of layer type and text drawing. */
    private suspend fun valueChanges(layers: String, layerType: Int, mode: TextMode, n: Int) {
        configure(layerType, mode)
        line("layers: $layers; text: ${mode.label}")
        redraws("E2 clock changes, in a small layer of its own", clock, n) { clock.frame = it }
        redraws("E3 value changes, in a small layer of its own", value, n) { value.frame = it }
        value.visibility = View.INVISIBLE
        page1.guest = value.layer
        repeat(3) { frame() }
        redraws("E3 value changes, inside the large page layer", page1, n) { page1.guestFrame = it }
        page1.guest = null
        value.visibility = View.VISIBLE
        page1.invalidate()
    }

    private suspend fun animation(what: String, reps: Int, durationMs: Int, layerWhileMoving: List<View>?, apply: (Int, Float) -> Unit) {
        val period = 1e9 / refreshRate
        val intervals = LongArray(4096)
        var count = 0
        recordedCount = 0
        recording = true
        for (r in 0 until reps) {
            layerWhileMoving?.forEach { it.setLayerType(View.LAYER_TYPE_HARDWARE, null) }
            val start = frame()
            var last = start
            while (true) {
                val t = frame()
                if (count < intervals.size) intervals[count++] = t - last
                last = t
                val p = Math.min(1f, (t - start) / 1e6f / durationMs)
                apply(r, p)
                if (p >= 1f) break
            }
            frame()
            layerWhileMoving?.forEach { it.setLayerType(View.LAYER_TYPE_NONE, null) }
            pause(120)
        }
        recording = false
        var long = 0
        for (i in 0 until count) if (intervals[i] > period * 1.5) long++
        line("  $what: $count frames, $long of them late (more than one and a half refreshes apart); time between frames ${stats(intervals, count)}; frame work ${stats(recorded, recordedCount)}")
    }

    /** E4 and E5 for one layer set-up. */
    private suspend fun animations(layers: String, layerType: Int, whileMoving: Boolean, mode: TextMode) {
        configure(layerType, mode)
        line("layers: $layers; text: ${mode.label}")
        val reps = if (quick) 2 else 8
        animation("E4 press feedback, 160 ms, one tile shrinks and fades", reps, 160, if (whileMoving) listOf<View>(tile) else null) { _, p ->
            val s = Math.sin(Math.PI * p).toFloat()
            tile.scaleX = 1f - 0.06f * s
            tile.scaleY = 1f - 0.06f * s
            tile.alpha = 1f - 0.3f * s
        }
        tile.scaleX = 1f
        tile.scaleY = 1f
        tile.alpha = 1f
        page2.alpha = 0f
        page2.visibility = View.VISIBLE
        repeat(3) { frame() }
        val w = root.width.toFloat()
        animation("E5 page change, 300 ms, two full-screen layers move and fade", if (quick) 2 else 6, 300, if (whileMoving) listOf<View>(page1, page2) else null) { r, p ->
            val q = if (r % 2 == 0) p else 1f - p
            page1.translationX = -w * 0.25f * q
            page1.alpha = 1f - q
            page2.translationX = w * 0.25f * (1f - q)
            page2.alpha = q
        }
        page1.translationX = 0f
        page1.alpha = 1f
        page2.visibility = View.INVISIBLE
        repeat(3) { frame() }
    }

    private suspend fun memory(layerType: Int, typeName: String) {
        line("E7 memory with extra $typeName layers, each ${clock.width} x ${clock.height} px (the size of the clock)")
        for (n in intArrayOf(0, 5, 20, 50)) {
            val extra = ArrayList<LayerView>()
            for (i in 0 until n) {
                val v = LayerView(this, painter, clock.layer)
                v.frame = i
                v.setLayerType(layerType, null)
                root.addView(v, root.childCount - 1) // below the panel with the button
                extra.add(v)
            }
            repeat(12) { frame() }
            pause(300)
            Runtime.getRuntime().gc()
            pause(200)
            val mi = Debug.MemoryInfo()
            Debug.getMemoryInfo(mi)
            val rt = Runtime.getRuntime()
            line(
                "  $n extra layers: total ${mi.totalPss} kB (runtime heap ${mi.dalvikPss}, native ${mi.nativePss}, other ${mi.otherPss}); " +
                    "objects in use ${(rt.totalMemory() - rt.freeMemory()) / 1024} kB; native allocations ${Debug.getNativeHeapAllocatedSize() / 1024} kB",
            )
            for (v in extra) root.removeView(v)
            repeat(4) { frame() }
        }
    }

    private suspend fun idle(seconds: Int) {
        configure(View.LAYER_TYPE_NONE, TextMode.PATHS_KEPT)
        pause(500)
        val cpu0 = Process.getElapsedCpuTime()
        val frames0 = traversals
        val t0 = SystemClock.elapsedRealtime()
        pause(seconds * 1000L)
        val cpu = Process.getElapsedCpuTime() - cpu0
        val wall = SystemClock.elapsedRealtime() - t0
        line(
            "E6 nothing changes for $seconds s: the app used $cpu ms of processor time " +
                "(${String.format(Locale.ROOT, "%.2f", cpu * 100.0 / wall)} % of one core); frames drawn meanwhile: ${traversals - frames0}",
        )
    }

    private suspend fun runHardware() {
        panel.visibility = View.GONE
        repeat(5) { frame() }
        header()
        pictures()
        val n = if (quick) 8 else 40
        line("---- window with hardware drawing ----")
        for (mode in TextMode.values()) valueChanges("none", View.LAYER_TYPE_NONE, mode, n)
        for (mode in listOf(TextMode.CHARS, TextMode.PATHS_KEPT)) valueChanges("a hardware layer for every View", View.LAYER_TYPE_HARDWARE, mode, n)
        for (mode in listOf(TextMode.CHARS, TextMode.PATHS)) valueChanges("a software layer (a picture Android keeps) for every View", View.LAYER_TYPE_SOFTWARE, mode, n)
        animations("none", View.LAYER_TYPE_NONE, false, TextMode.PATHS_KEPT)
        animations("none", View.LAYER_TYPE_NONE, false, TextMode.CHARS)
        animations("hardware layers always", View.LAYER_TYPE_HARDWARE, false, TextMode.PATHS_KEPT)
        animations("hardware layers only while moving", View.LAYER_TYPE_NONE, true, TextMode.PATHS_KEPT)
        memory(View.LAYER_TYPE_HARDWARE, "hardware")
        idle(if (quick) 3 else 60)
        startActivity(Intent(this, SoftwareActivity::class.java).putExtra("quick", quick))
        finish()
    }

    private suspend fun runSoftware() {
        repeat(5) { frame() }
        val n = if (quick) 8 else 40
        line("---- window with hardware drawing switched off ----")
        line("drawing to the screen in this window: ${if (page1.hardwareCanvas) "HARDWARE (switching it off had no effect)" else "software"}")
        for (mode in listOf(TextMode.STRINGS, TextMode.CHARS, TextMode.PATHS)) valueChanges("none", View.LAYER_TYPE_NONE, mode, n)
        for (mode in listOf(TextMode.CHARS, TextMode.PATHS)) valueChanges("a software layer (a picture Android keeps) for every View", View.LAYER_TYPE_SOFTWARE, mode, n)
        animations("none", View.LAYER_TYPE_NONE, false, TextMode.PATHS)
        animations("software layers always", View.LAYER_TYPE_SOFTWARE, false, TextMode.PATHS)
        memory(View.LAYER_TYPE_SOFTWARE, "software")
        if (Build.VERSION.SDK_INT < 29) {
            val starts = if (quick) 2 else 5
            line("E1 cold starts: the app now closes and starts itself $starts times")
            prefs.edit().putInt("coldLeft", starts).putBoolean("quick", quick).commit()
            restartSoon()
        } else {
            line("E1 cold starts: this Android version does not let an app restart itself; close the app and open it again to add a start to this file")
            line("==== run finished ====")
            prefs.edit().putBoolean("finished", true).commit()
            startActivity(Intent(this, RenderActivity::class.java))
            finish()
        }
    }

    private companion object {
        /** True once this process has reported a start: only the first Activity of a process is a cold start. */
        var alreadyStarted = false
    }
}

class SoftwareActivity : RenderActivity() {
    override val software = true
}

/** Kept in its own class: the old runtime never loads it. */
@android.annotation.TargetApi(24)
private object Api24 {
    fun processStart(): Long = Process.getStartElapsedRealtime()
}
