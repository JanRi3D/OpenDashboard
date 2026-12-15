package org.opendashboard.spike.enginebench

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.opendashboard.spike.engine.Bench
import org.opendashboard.spike.engine.Engine
import org.opendashboard.spike.engine.Frame
import org.opendashboard.spike.engine.OP_GLYPHS
import org.opendashboard.spike.engine.OP_LINE
import org.opendashboard.spike.engine.OP_RECT
import org.opendashboard.spike.engine.OP_RRECT
import org.opendashboard.spike.engine.applySampleData
import java.io.File

private const val TAG = "ODEngine"

/**
 * Runs the measurement once, right after start, and shows fixture F20 drawn from its display list.
 * Results go to the log (tag ODEngine), to the screen and to a file, so no computer is needed.
 * Start with `--ez quick true` for a short run.
 */
class BenchActivity : Activity() {
    private val lines = ArrayList<String>()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var output: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val fixtures = LinkedHashMap<String, String>()
        for (name in listOf("F20", "F500", "F2000")) {
            fixtures[name] = assets.open("$name.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }

        val preview = FrameView(this, fixtures.getValue("F20"))
        output = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFD0D0D0.toInt())
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(24, 16, 24, 16)
            text = "Measuring. This takes up to a minute on a slow device…"
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(ScrollView(context).apply { addView(output) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(column)

        val quick = intent.getBooleanExtra("quick", false)
        Thread({
            log("platform: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.MANUFACTURER} ${Build.MODEL} " +
                "vm=${System.getProperty("java.vm.version")} abi=${@Suppress("DEPRECATION") Build.CPU_ABI} cores=${Runtime.getRuntime().availableProcessors()}")
            try {
                Bench.run(fixtures, quick) { log(it) }
            } catch (t: Throwable) {
                log("FAILED: $t")
                Log.e(TAG, "bench failed", t)
            }
            log("saved to: " + save(lines.joinToString("\n") + "\n"))
            log("DONE")
        }, "bench").start()
    }

    private fun log(line: String) {
        Log.i(TAG, line)
        synchronized(lines) { lines.add(line) }
        main.post { output.text = synchronized(lines) { lines.joinToString("\n") } }
    }

    /** Writes the result wherever the app may write: its own folders, shared storage, and any mounted stick. */
    private fun save(text: String): String {
        val targets = ArrayList<File>()
        targets.add(File(filesDir, "engine-bench.txt"))
        getExternalFilesDir(null)?.let { targets.add(File(it, "engine-bench.txt")) }
        val roots = LinkedHashSet<File>()
        @Suppress("DEPRECATION")
        roots.add(Environment.getExternalStorageDirectory())
        for (base in listOf("/mnt", "/storage")) {
            File(base).listFiles()?.filter { it.isDirectory && it.canWrite() }?.let { roots.addAll(it) }
        }
        for (root in roots) targets.add(File(File(root, "OpenDashboard-probe"), "engine-bench.txt"))
        val ok = ArrayList<String>()
        for (target in targets) {
            try {
                target.parentFile?.mkdirs()
                target.writeText(text)
                ok.add(target.path)
            } catch (e: Exception) {
                // Not writable here; the next place may be.
            }
        }
        return if (ok.isEmpty()) "nowhere" else ok.joinToString(", ")
    }
}

/** The thin painter: draws a display list with android.graphics.Canvas. */
private class FrameView(context: Context, themeJson: String) : View(context) {
    private val engine = Engine()
    private var frame: Frame? = null
    private var scale = 1f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val one = CharArray(1)

    init {
        val error = engine.loadTheme(themeJson)
        if (error.isNotEmpty()) Log.e(TAG, "theme refused: $error")
        applySampleData(engine, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // The design is 720 units high; the width follows the view.
        scale = h / 720f
        engine.setViewport(w / scale.toDouble(), 720.0)
        frame = engine.frame()
    }

    override fun onDraw(canvas: Canvas) {
        val f = frame ?: return
        val k = scale / 64f
        for (layer in 0 until f.layerCount) {
            val o = f.layerOps(layer)
            var p = 0
            while (p < o.size) {
                when (o[p]) {
                    OP_RECT -> {
                        paint.style = Paint.Style.FILL
                        paint.color = o[p + 5]
                        canvas.drawRect(o[p + 1] * k, o[p + 2] * k, (o[p + 1] + o[p + 3]) * k, (o[p + 2] + o[p + 4]) * k, paint)
                        p += 6
                    }

                    OP_RRECT -> {
                        paint.style = Paint.Style.FILL
                        paint.color = o[p + 6]
                        rect.set(o[p + 1] * k, o[p + 2] * k, (o[p + 1] + o[p + 3]) * k, (o[p + 2] + o[p + 4]) * k)
                        canvas.drawRoundRect(rect, o[p + 5] * k, o[p + 5] * k, paint)
                        p += 7
                    }

                    OP_LINE -> {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = o[p + 5] * k
                        paint.color = o[p + 6]
                        canvas.drawLine(o[p + 1] * k, o[p + 2] * k, o[p + 3] * k, o[p + 4] * k, paint)
                        p += 7
                    }

                    OP_GLYPHS -> {
                        // Spike 0.2 has no real font: each glyph is the character itself, in the system typeface,
                        // at the position the engine decided. Spacing therefore looks uneven; spike 0.3 fixes that.
                        paint.style = Paint.Style.FILL
                        paint.textSize = o[p + 2] * k
                        paint.color = o[p + 3]
                        val baseline = o[p + 4] * k
                        val count = o[p + 5]
                        p += 6
                        for (i in 0 until count) {
                            one[0] = o[p].toChar()
                            canvas.drawText(one, 0, 1, o[p + 1] * k, baseline, paint)
                            p += 2
                        }
                    }

                    else -> return
                }
            }
        }
    }
}
