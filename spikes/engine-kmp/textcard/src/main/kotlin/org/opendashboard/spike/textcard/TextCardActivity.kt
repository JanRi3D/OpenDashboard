package org.opendashboard.spike.textcard

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import org.opendashboard.spike.engine.advanceSum
import org.opendashboard.spike.engine.clockJitter
import org.opendashboard.spike.engine.describeFont
import org.opendashboard.spike.engine.missingGlyphs
import org.opendashboard.spike.engine.textCardJson
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private const val TAG = "ODText"

/**
 * Spike 0.3 on Android.
 *
 * Without extras: draws every variant of the card into bitmaps, saves them as PNG, and records what the
 * platform reports about the fonts. Results go to the log (tag ODText), the screen and a file.
 *
 * With `--es mode show --es candidate B --es scale 1.5 [--ez shift true] [--ez plain true] [--es layer software]`:
 * shows one variant on screen through the normal (hardware) drawing path, for a screenshot.
 *
 * Without a computer: once the results are on screen, a tap shows the card; every further tap shows the next variant.
 */
class TextCardActivity : Activity() {
    private val lines = ArrayList<String>()
    private val main = Handler(Looper.getMainLooper())
    private var output: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cardJson = assets.open("textcard.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val painter = CardPainter(assets, cardJson)

        if (intent.getStringExtra("mode") == "show") {
            val candidate = (intent.getStringExtra("candidate") ?: "B")[0]
            val scale = (intent.getStringExtra("scale") ?: "1.0").toFloat()
            val shift = intent.getBooleanExtra("shift", false)
            val plain = intent.getBooleanExtra("plain", false)
            val layer = intent.getStringExtra("layer") ?: "default"
            val view = object : View(this) {
                private var logged = false

                override fun onDraw(canvas: Canvas) {
                    painter.draw(canvas, candidate, scale, shift, plain)
                    if (!logged) {
                        logged = true
                        Log.i(TAG, "shown: candidate=$candidate scale=$scale shift=$shift plain=$plain layer=$layer hardwareCanvas=${canvas.isHardwareAccelerated}")
                    }
                }
            }
            if (layer == "software") view.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            view.setBackgroundColor(0xFF202020.toInt())
            setContentView(view)
            return
        }

        val text = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFD0D0D0.toInt())
            typeface = Typeface.MONOSPACE
            setPadding(24, 16, 24, 16)
            text = "Drawing the test card…"
        }
        output = text
        text.setOnClickListener { setContentView(Viewer(painter)) }
        setContentView(ScrollView(this).apply { addView(text) })
        Thread({
            try {
                save(painter, cardJson)
            } catch (t: Throwable) {
                log("FAILED: $t")
                Log.e(TAG, "text card failed", t)
            }
            log("DONE")
        }, "textcard").start()
    }

    /** The card on screen, one variant per tap, for judging by eye and for photographs. */
    private inner class Viewer(private val painter: CardPainter) : View(this) {
        // candidate, scale, software layer
        private val variants = listOf(
            Triple('C', 1.5f, false), Triple('S', 1.5f, false), Triple('B', 1.5f, false), Triple('A', 1.5f, false),
            Triple('C', 1.5f, true), Triple('C', 1.0f, false), Triple('S', 1.0f, false), Triple('C', 0.8f, false), Triple('S', 0.8f, false),
        )
        private val names = mapOf(
            'A' to "A: Android places and draws whole texts",
            'B' to "B: engine places each character, Android draws it",
            'S' to "S: as B, positions rounded to whole pixels",
            'C' to "C: engine places each character and supplies its outline",
        )
        private var index = 0
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB0B0B0.toInt()
            textSize = 24f
        }

        init {
            setBackgroundColor(0xFF202020.toInt())
            setOnClickListener {
                index = (index + 1) % variants.size
                setLayerType(if (variants[index].third) LAYER_TYPE_SOFTWARE else LAYER_TYPE_NONE, null)
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            val (candidate, scale, software) = variants[index]
            painter.draw(canvas, candidate, scale, shift = false, plain = false)
            val y = Math.ceil((painter.height * scale).toDouble()).toFloat() + 40f
            canvas.drawText(
                "${index + 1}/${variants.size}   ${names[candidate]}   scale $scale   " +
                    "${if (canvas.isHardwareAccelerated) "hardware drawing" else "software drawing"}${if (software) " (software layer)" else ""}   tap for the next",
                16f, y, label,
            )
        }
    }

    private fun log(line: String) {
        Log.i(TAG, line)
        synchronized(lines) { lines.add(line) }
        main.post { output?.text = synchronized(lines) { lines.joinToString("\n") } }
    }

    private fun f(v: Double): String = String.format(Locale.ROOT, "%.3f", v)

    private fun asset(name: String): ByteArray = assets.open(name).use { it.readBytes() }

    private fun save(painter: CardPainter, cardJson: String) {
        log("platform: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.MANUFACTURER} ${Build.MODEL} vm=${System.getProperty("java.vm.version")}")

        // The engine's font reader on this runtime must write the same card as on the desktop JVM.
        val extraLight = asset("Outfit-ExtraLight.ttf")
        val here = textCardJson(extraLight, asset("Outfit-Regular.ttf"), asset("Outfit-Medium.ttf"))
        log("card identical to the JVM's: ${here == cardJson}")
        log("clock jitter (minutes that differ): normal ${clockJitter(extraLight, "normal")}, cell ${clockJitter(extraLight, "cell")}, tnum ${clockJitter(extraLight, "tnum")}")

        // Where the pictures go: the app's own folder, and any shared storage or stick that accepts files.
        val dirs = ArrayList<File>()
        getExternalFilesDir(null)?.let { dirs.add(File(it, "textcard")) }
        val roots = LinkedHashSet<File>()
        @Suppress("DEPRECATION")
        roots.add(Environment.getExternalStorageDirectory())
        for (base in listOf("/mnt", "/storage")) {
            File(base).listFiles()?.filter { it.isDirectory && it.canWrite() }?.let { roots.addAll(it) }
        }
        for (root in roots) dirs.add(File(File(root, "OpenDashboard-probe"), "textcard"))
        val writable = ArrayList(dirs.filter {
            try {
                it.mkdirs()
                File(it, ".probe").writeText("x")
                File(it, ".probe").delete()
                true
            } catch (e: Exception) {
                false
            }
        })
        if (writable.isEmpty()) writable.add(File(filesDir, "textcard").apply { mkdirs() })

        fun store(name: String, bitmap: Bitmap) {
            for (dir in writable) {
                FileOutputStream(File(dir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }

        val scales = listOf(0.8f, 1.0f, 1.5f)
        for (scale in scales) {
            val w = Math.ceil((painter.width * scale).toDouble()).toInt()
            val h = Math.ceil((painter.height * scale).toDouble()).toInt()
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val label = String.format(Locale.ROOT, "%03d", Math.round(scale * 100))
            for (candidate in "ABCS") {
                painter.draw(canvas, candidate, scale, shift = false, plain = false)
                store("$candidate-$label-sw.png", bitmap)
                if (candidate == 'A' || candidate == 'B') {
                    // The same with the Paint as Android hands it out: hinted glyphs at whole-pixel positions.
                    painter.draw(canvas, candidate, scale, shift = false, plain = true)
                    store("$candidate-$label-sw-plain.png", bitmap)
                }
                if (scale == 1.0f) {
                    painter.draw(canvas, candidate, scale, shift = true, plain = false)
                    store("$candidate-$label-shift-sw.png", bitmap)
                }
                if (scale == 1.5f) {
                    val times = LongArray(20)
                    for (i in 0 until 23) {
                        val t0 = System.nanoTime()
                        painter.draw(canvas, candidate, scale, shift = false, plain = false)
                        if (i >= 3) times[i - 3] = System.nanoTime() - t0
                    }
                    times.sort()
                    log("draw into a bitmap, candidate $candidate, scale 1.5: median ${f(times[10] / 1e6)} ms, slowest ${f(times[19] / 1e6)} ms")
                }
            }
            bitmap.recycle()
        }
        log("pictures saved to: ${writable.joinToString(", ") { it.path }}")

        // What the platform reports about the fonts.
        for (font in painter.fonts) {
            val p = painter.textPaint(font, 1000f, plain = false)
            val m = p.fontMetrics
            log("metrics ${font.name} at 1000 px: platform ascent ${f(-m.ascent.toDouble())} descent ${f(m.descent.toDouble())} top ${f(-m.top.toDouble())} " +
                "bottom ${f(m.bottom.toDouble())} leading ${f(m.leading.toDouble())}; file ascent ${font.ascent * 1000 / font.unitsPerEm} descent ${font.descent * 1000 / font.unitsPerEm}")
        }
        // Pen positions at scale 1: the platform's own against the engine's, in device pixels.
        for (plain in listOf(false, true)) {
            val sb = StringBuilder()
            for (sample in painter.samples) {
                if (sample.lanes || sample.digits != "normal") continue
                val p = painter.textPaint(painter.fonts[sample.font], sample.size / 64f, plain)
                var worst = 0.0
                for (i in 1..sample.text.length) {
                    val platform = p.measureText(sample.text, 0, i).toDouble()
                    val engine = if (i < sample.text.length) {
                        (sample.glyphs[i].x - sample.x - i * sample.tracking) / 64.0
                    } else {
                        (sample.advance - sample.text.length * sample.tracking) / 64.0
                    }
                    worst = maxOf(worst, Math.abs(platform - engine))
                }
                sb.append(" ${sample.id}=${f(worst)}")
            }
            log("pen deviation in px (${if (plain) "Paint as handed out" else "unhinted, fractional"}):$sb")
        }

        // Does this Android draw a font whose outlines are in the other format (OpenType with CFF outlines)?
        try {
            val otf = asset("SourceSans3-Regular.otf")
            log("engine on SourceSans3-Regular.otf: ${describeFont(otf)}")
            val probe = "Hnnon"
            val expected = advanceSum(otf, probe).toDouble() // 1000 units per em, so font units are pixels at 1000 px
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
            p.textSize = 1000f
            p.color = 0xFFFFFFFF.toInt()
            val fallback = p.measureText(probe).toDouble()
            p.typeface = Typeface.createFromAsset(assets, "SourceSans3-Regular.otf")
            val measured = p.measureText(probe).toDouble()
            p.textSize = 100f
            val bitmap = Bitmap.createBitmap(400, 140, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawText(probe, 10f, 110f, p)
            var ink = 0
            val pixels = IntArray(400 * 140)
            bitmap.getPixels(pixels, 0, 400, 0, 0, 400, 140)
            for (px in pixels) if (px ushr 24 > 127) ink++
            for (dir in writable) FileOutputStream(File(dir, "cff-probe.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val used = Math.abs(measured - expected) < 2.0
            log("CFF outlines: width of '$probe' at 1000 px: this font should give ${f(expected)}, Android gives ${f(measured)} " +
                "(its default font: ${f(fallback)}); ink pixels at 100 px: $ink => ${if (used && ink > 500) "DRAWN with the file's glyphs" else "NOT drawn with the file's glyphs"}")
        } catch (t: Throwable) {
            log("CFF outlines: loading failed: $t")
        }

        // Which of the three sets of vertical metrics in a font file does Android report?
        // The probes carry hhea 900/200/gap 50, typo 800/300/gap 100, win 1100/400; the second has the "use typo" flag set.
        for (name in listOf("MetricsProbe.ttf", "MetricsProbeTypo.ttf")) {
            try {
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.typeface = Typeface.createFromAsset(assets, name)
                p.textSize = 1000f
                val m = p.fontMetrics
                log("vertical metrics of $name at 1000 px: Android reports ascent ${f(-m.ascent.toDouble())} descent ${f(m.descent.toDouble())} " +
                    "leading ${f(m.leading.toDouble())} top ${f(-m.top.toDouble())} bottom ${f(m.bottom.toDouble())}; the engine reads ${describeFont(asset(name)).substringBefore(" glyphs")}")
            } catch (t: Throwable) {
                log("vertical metrics of $name: failed: $t")
            }
        }

        // Text the theme's font has no glyphs for. Recorded only: what does Android do?
        try {
            val regular = asset("Outfit-Regular.ttf")
            val samples = listOf(
                "chinese" to "\u5BFC\u822A \u97F3\u4E50 \u8BBE\u7F6E",
                "arabic" to "\u0627\u0644\u0645\u0644\u0627\u062D\u0629 \u0648\u0627\u0644\u0645\u0648\u0633\u064A\u0642\u0649",
            )
            val bitmap = Bitmap.createBitmap(900, 70 * samples.size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xFF000000.toInt())
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFFFFFFFF.toInt()
            p.textSize = 40f
            p.typeface = Typeface.createFromAsset(assets, "Outfit-Regular.ttf")
            for ((i, sample) in samples.withIndex()) {
                val (name, text) = sample
                canvas.drawText(text, 10f, 50f + 70f * i, p)
                val pixels = IntArray(900 * 70)
                bitmap.getPixels(pixels, 0, 900, 0, 70 * i, 900, 70)
                var ink = 0
                for (px in pixels) if (px and 0xFF > 127) ink++
                log("fallback $name: the theme font lacks ${missingGlyphs(regular, text)} of ${text.count { it != ' ' }} characters; " +
                    "Android draws a text ${f(p.measureText(text).toDouble())} px wide with $ink ink pixels at 40 px")
            }
            for (dir in writable) FileOutputStream(File(dir, "fallback.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (t: Throwable) {
            log("fallback: failed: $t")
        }

        log("Tap this text to look at the card on screen; each further tap shows the next variant.")
        val result = synchronized(lines) { lines.joinToString("\n") } + "\n"
        for (dir in writable) File(dir, "textcard-results.txt").writeText(result)
    }
}
