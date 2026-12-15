package org.opendashboard.spike.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * The measurement run for the JVM and for Android (which uses this class from the same jar).
 * The browser harness in web/src/bench.ts does the same steps.
 */
object Bench {
    const val WARMUP = 200
    const val RUNS = 1000

    /** SHA-256 over every frame of the conformance run: the integers little-endian, then the strings as UTF-8. */
    fun conformanceHash(json: String): String {
        val engine = Engine()
        val error = engine.loadTheme(json)
        require(error.isEmpty()) { error }
        val md = MessageDigest.getInstance("SHA-256")
        for (step in 0 until conformanceSteps()) {
            conformanceApply(engine, step)
            val frame = engine.frame()
            val flat = frame.flat()
            val bytes = ByteBuffer.allocate(flat.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            bytes.asIntBuffer().put(flat)
            md.update(bytes.array())
            md.update(frame.strings().toByteArray(Charsets.UTF_8))
        }
        val sb = StringBuilder()
        for (b in md.digest()) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v shr 4]).append("0123456789abcdef"[v and 15])
        }
        return sb.toString()
    }

    class Stats(samples: LongArray) {
        private val sorted = samples.sortedArray()
        val median = sorted[sorted.size / 2] / 1e6
        val p95 = sorted[(sorted.size * 95) / 100] / 1e6
        val min = sorted[0] / 1e6
        val max = sorted[sorted.size - 1] / 1e6

        override fun toString(): String = "median ${f(median)} ms, p95 ${f(p95)} ms, min ${f(min)} ms, max ${f(max)} ms"
    }

    fun f(v: Double): String = String.format(java.util.Locale.ROOT, "%.3f", v)

    /** The first key in [keys] whose change between [a] and [b] does, or does not, make the layout run again. */
    private fun pickKey(engine: Engine, keys: IntRange, a: Double, b: Double, wantLayout: Boolean): String {
        for (i in keys) {
            val key = "k$i"
            engine.setNumber(key, a)
            engine.frame()
            val layouts = engine.layoutRuns
            val emits = engine.layerEmits
            engine.setNumber(key, b)
            engine.frame()
            val laidOut = engine.layoutRuns > layouts
            if (engine.layerEmits > emits && laidOut == wantLayout) return key
        }
        return "k${keys.first}"
    }

    /**
     * [fixtures] maps a name (F20, F500, F2000) to the theme text. Call it first thing in the process:
     * the first measurements are the cold ones.
     */
    fun run(fixtures: Map<String, String>, quick: Boolean, log: (String) -> Unit) {
        val warmup = if (quick) 20 else WARMUP
        val runs = if (quick) 100 else RUNS
        var sink = 0

        // Cold: the very first load and frame in this process.
        fixtures["F500"]?.let { json ->
            val t0 = System.nanoTime()
            val engine = Engine()
            val error = engine.loadTheme(json)
            val t1 = System.nanoTime()
            engine.setViewport(1920.0, 720.0)
            applySampleData(engine, 0)
            val frame = engine.frame()
            val t2 = System.nanoTime()
            sink += frame.layerCount
            log("cold.F500.load: ${f((t1 - t0) / 1e6)} ms${if (error.isEmpty()) "" else " ERROR $error"}")
            log("cold.F500.firstFrame: ${f((t2 - t1) / 1e6)} ms")
        }

        for ((name, json) in fixtures) {
            log("hash.$name: ${conformanceHash(json)}")
        }

        for ((name, json) in fixtures) {
            val engine = Engine()
            engine.loadTheme(json)
            applySampleData(engine, 0)
            engine.setViewport(1920.0, 720.0)
            var frame = engine.frame()
            var ops = 0
            for (i in 0 until frame.layerCount) ops += frame.layerOps(i).size
            log("info.$name: ${engine.nodeCount} nodes, ${frame.layerCount} layers, ${frame.flat().size} integers in the display list")

            // Full layout and emission: every run changes the viewport, so nothing can be reused.
            val full = LongArray(runs)
            for (i in 0 until warmup + runs) {
                engine.setViewport(if (i % 2 == 0) 1919.0 else 1920.0, 720.0)
                val t0 = System.nanoTime()
                frame = engine.frame()
                val t1 = System.nanoTime()
                if (i >= warmup) full[i - warmup] = t1 - t0
                sink += frame.layerOps(frame.layerCount - 1).size
            }
            log("full.$name: ${Stats(full)}")

            if (name == "F20") continue

            // One value changes and its text keeps its width: only that text's layers are emitted again.
            engine.setViewport(1920.0, 720.0)
            engine.frame()
            // Which keys behave as needed depends on the fixture, so they are found by trying.
            val sameKey = pickKey(engine, 0 until 10, 123.0, 456.0, wantLayout = false)
            val widthKey = pickKey(engine, 10 until 20, 111.1, 888.8, wantLayout = true)
            log("update.keys.$name: $sameKey keeps its width, $widthKey changes it")
            val layoutsBefore = engine.layoutRuns
            val emitsBefore = engine.layerEmits
            val same = LongArray(runs)
            for (i in 0 until warmup + runs) {
                val t0 = System.nanoTime()
                engine.setNumber(sameKey, if (i % 2 == 0) 123.0 else 456.0)
                frame = engine.frame()
                val t1 = System.nanoTime()
                if (i >= warmup) same[i - warmup] = t1 - t0
                sink += frame.layerCount
            }
            val n = (warmup + runs).toDouble()
            log(
                "update.sameWidth.$name: ${Stats(same)}; per update ${f((engine.layoutRuns - layoutsBefore) / n)} layouts, " +
                    "${f((engine.layerEmits - emitsBefore) / n)} layers emitted",
            )

            // One value changes and its text changes width: layout runs again.
            val layoutsBefore2 = engine.layoutRuns
            val emitsBefore2 = engine.layerEmits
            val wider = LongArray(runs)
            for (i in 0 until warmup + runs) {
                val t0 = System.nanoTime()
                engine.setNumber(widthKey, if (i % 2 == 0) 111.1 else 888.8)
                frame = engine.frame()
                val t1 = System.nanoTime()
                if (i >= warmup) wider[i - warmup] = t1 - t0
                sink += frame.layerCount
            }
            log(
                "update.newWidth.$name: ${Stats(wider)}; per update ${f((engine.layoutRuns - layoutsBefore2) / n)} layouts, " +
                    "${f((engine.layerEmits - emitsBefore2) / n)} layers emitted",
            )

            // Reading the document.
            val parse = LongArray(50)
            for (i in 0 until 60) {
                val t0 = System.nanoTime()
                sink += jsonValueCount(json)
                val t1 = System.nanoTime()
                if (i >= 10) parse[i - 10] = t1 - t0
            }
            log("json.handwritten.$name: ${Stats(parse)} (${json.length} characters)")
            val load = LongArray(50)
            for (i in 0 until 60) {
                val t0 = System.nanoTime()
                val e = Engine()
                e.loadTheme(json)
                val t1 = System.nanoTime()
                if (i >= 10) load[i - 10] = t1 - t0
                sink += e.nodeCount
            }
            log("load.$name: ${Stats(load)}")
        }

        // 64-bit integers against 64-bit floating point, same arithmetic.
        val longs = LongArray(20)
        val doubles = LongArray(20)
        var a = 0
        var b = 0
        for (i in 0 until 25) {
            val t0 = System.nanoTime()
            a = workWithLong(200_000)
            val t1 = System.nanoTime()
            b = workWithDouble(200_000)
            val t2 = System.nanoTime()
            if (i >= 5) {
                longs[i - 5] = t1 - t0
                doubles[i - 5] = t2 - t1
            }
        }
        log("arith.long: ${Stats(longs)} (result $a)")
        log("arith.double: ${Stats(doubles)} (result $b)")
        log("sink: $sink")
    }
}
