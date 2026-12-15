package org.opendashboard.spike.toolchain

import android.annotation.TargetApi
import android.graphics.Paint
import android.os.Build
import android.os.Looper
import android.view.View
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject
import java.util.Locale
import kotlin.time.ExperimentalTime
import kotlin.time.measureTime

@JvmInline
value class Millis(val v: Int) {
    operator fun plus(o: Millis) = Millis(v + o.v)
}

class Timing(val coldMs: Double, val medianMs: Double) {
    override fun toString(): String = String.format(Locale.US, "cold %.1f ms, median %.1f ms", coldMs, medianMs)
}

inline fun time(runs: Int, block: () -> Unit): Timing {
    val t0 = System.nanoTime()
    block()
    val cold = (System.nanoTime() - t0) / 1e6
    val xs = DoubleArray(runs)
    for (k in 0 until runs) {
        val a = System.nanoTime()
        block()
        xs[k] = (System.nanoTime() - a) / 1e6
    }
    xs.sort()
    return Timing(cold, xs[runs / 2])
}

object Checks {
    const val JSON_RUNS = 15

    fun stdlib(): String {
        val list = (1..1000).map { it * 3 }.filter { it % 2 == 0 }.sortedDescending()
        val grouped = list.groupBy { it % 7 }.mapValues { it.value.size }
        val seq = generateSequence(1) { it * 2 }.takeWhile { it < 100000 }.toList()
        val text = buildString { for (x in seq) append(x).append(',') }
        val lazyValue by lazy { text.length }
        val matches = Regex("""(\d+),""").findAll(text).count()
        val formatted = String.format(Locale.US, "%.2f", 3.14159)
        val duration = measureTime { list.sum() }
        val sum = Millis(5) + Millis(7)
        check(list.first() == 3000) { "sort" }
        check(grouped.size == 7) { "groupBy" }
        check(seq.size == 17) { "sequence" }
        check(lazyValue == text.length) { "lazy" }
        check(matches == 17) { "regex" }
        check(formatted == "3.14") { "format" }
        check(sum.v == 12) { "value class" }
        return "collections, sequences, lazy, regex, format, measureTime ($duration), value class"
    }

    @OptIn(ExperimentalTime::class)
    fun stdlibClock(): String {
        // kotlin.time.Clock is backed by java.time on the JVM, which Android has only from API 26.
        val now = kotlin.time.Clock.System.now()
        return "kotlin.time.Clock works: epochSeconds=${now.epochSeconds}"
    }

    suspend fun coroutinesBasic(): String {
        val main = Looper.getMainLooper().thread
        check(Thread.currentThread() === main) { "not on the main thread at start" }
        val background = withContext(Dispatchers.Default) {
            delay(20)
            Thread.currentThread()
        }
        check(background !== main) { "Default dispatcher ran on the main thread" }
        check(Thread.currentThread() === main) { "did not return to the main thread" }
        val io = withContext(Dispatchers.IO) { Thread.currentThread().name }
        return "main -> ${background.name} -> main; io on $io"
    }

    suspend fun coroutinesChannel(): String = withContext(Dispatchers.Default) {
        val channel = Channel<Int>(capacity = 64)
        val producer = launch {
            for (x in 1..10000) channel.send(x)
            channel.close()
        }
        var sum = 0L
        for (x in channel) sum += x
        producer.join()
        check(sum == 50005000L) { "sum was $sum" }
        "10000 items through a channel"
    }

    suspend fun coroutinesAsync(): String = coroutineScope {
        val parts = (0 until 8).map { k ->
            async(Dispatchers.Default) {
                var s = 0L
                for (x in 0 until 200000) s += (x xor k)
                s
            }
        }
        "8 parallel jobs, total ${parts.awaitAll().sum()}"
    }

    suspend fun coroutinesFlow(): String = coroutineScope {
        val state = MutableStateFlow(0)
        val waiter = async { state.first { it == 3 } }
        for (v in 1..3) {
            delay(10)
            state.value = v
        }
        check(waiter.await() == 3) { "StateFlow" }
        val mapped = flow { for (i in 1..5) emit(i) }.map { it * it }.flowOn(Dispatchers.Default).toList()
        check(mapped == listOf(1, 4, 9, 16, 25)) { "flowOn" }
        "StateFlow and flowOn"
    }

    class JsonResults(val text: String, val nodeCount: Int)

    fun jsonGenerate(): JsonResults {
        val doc = buildSampleDoc(600)
        val text = Json.encodeToString(Doc.serializer(), doc)
        return JsonResults(text, countNodes(doc))
    }

    private fun countElements(e: JsonElement): Int = when (e) {
        is JsonObject -> 1 + e.values.sumOf { countElements(it) }
        is JsonArray -> 1 + e.sumOf { countElements(it) }
        else -> 1
    }

    fun jsonKotlinxTree(j: JsonResults): Pair<Timing, Int> {
        var n = 0
        val t = time(JSON_RUNS) { n = countElements(Json.parseToJsonElement(j.text)) }
        return t to n
    }

    fun jsonKotlinxTyped(j: JsonResults): Timing {
        var n = 0
        val t = time(JSON_RUNS) { n = countNodes(Json.decodeFromString(Doc.serializer(), j.text)) }
        check(n == j.nodeCount) { "typed decode saw $n nodes, expected ${j.nodeCount}" }
        return t
    }

    fun jsonHandWritten(j: JsonResults): Pair<Timing, Int> {
        var n = 0
        val t = time(JSON_RUNS) { n = countJsonValues(MiniJson.parse(j.text)) }
        return t to n
    }

    fun jsonPlatform(j: JsonResults): Timing {
        var keys = 0
        val t = time(JSON_RUNS) { keys = JSONObject(j.text).length() }
        check(keys == 4) { "platform reader saw $keys top-level keys" }
        return t
    }

    fun jsonErrorOffset(): String {
        val broken = "{\"a\": [1, 2, }"
        try {
            MiniJson.parse(broken)
        } catch (e: MiniJson.ParseError) {
            check(e.offset == 13) { "offset was ${e.offset}" }
            return "hand-written reader reports the error position: ${e.message}"
        }
        error("broken input was accepted")
    }

    /** A call to a newer platform method, guarded by a version check, inside a class that old Android also uses. */
    @TargetApi(21)
    fun newApiSameClass(): String {
        val p = Paint()
        return if (Build.VERSION.SDK_INT >= 21) {
            p.letterSpacing = 0.1f
            "applied on API ${Build.VERSION.SDK_INT}"
        } else {
            "skipped below API 21; this class still loaded and ran"
        }
    }

    /** A class that implements an interface old Android does not have, touched only behind a version check. */
    fun newApiSeparateClass(view: View): String =
        if (Build.VERSION.SDK_INT >= 23) {
            Api23Listener.attach(view)
            "attached on API ${Build.VERSION.SDK_INT}"
        } else {
            "skipped below API 23; the holder class was never loaded"
        }

    /** What happens when a class catches an exception type the runtime does not know. Observation, not a requirement. */
    fun newApiBadCatch(): String = try {
        "the runtime accepted it: " + BadCatch.run()
    } catch (t: Throwable) {
        "the runtime rejected the class: ${t.javaClass.simpleName}"
    }
}

@TargetApi(23)
class Api23Listener : View.OnScrollChangeListener {
    override fun onScrollChange(v: View?, scrollX: Int, scrollY: Int, oldScrollX: Int, oldScrollY: Int) = Unit

    companion object {
        fun attach(view: View) = view.setOnScrollChangeListener(Api23Listener())
    }
}

object BadCatch {
    @TargetApi(21)
    fun run(): String = try {
        java.io.File("/nonexistent-for-probe").length().toString()
    } catch (e: android.system.ErrnoException) {
        "caught"
    }
}
