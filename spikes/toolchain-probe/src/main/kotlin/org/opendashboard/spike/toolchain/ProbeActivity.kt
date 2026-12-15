package org.opendashboard.spike.toolchain

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

private const val TAG = "ODProbe"

class ProbeActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var out: TextView
    private val lines = ArrayList<String>()
    private var pass = 0
    private var fail = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        out = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            setPadding(24, 24, 24, 24)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(out)
        })
        scope.launch { runAll() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun say(line: String) {
        lines.add(line)
        Log.i(TAG, line)
        out.append(line + "\n")
    }

    private suspend fun check(name: String, block: suspend () -> String) {
        val t0 = System.nanoTime()
        val result = try {
            withTimeout(60_000) { block() }
        } catch (t: Throwable) {
            fail++
            say(String.format(Locale.US, "FAIL %-26s %s: %s", name, t.javaClass.name, t.message))
            return
        }
        pass++
        say(String.format(Locale.US, "PASS %-26s %s  [%.0f ms]", name, result, (System.nanoTime() - t0) / 1e6))
    }

    private suspend fun runAll() {
        say("OpenDashboard toolchain probe (spike 0.1)")
        val dm = resources.displayMetrics
        say(
            "device: api=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE} " +
                "model=${Build.MANUFACTURER} ${Build.MODEL} " +
                "vm=${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")} " +
                "heapMaxMb=${Runtime.getRuntime().maxMemory() / 1048576} " +
                "cores=${Runtime.getRuntime().availableProcessors()} " +
                "screen=${dm.widthPixels}x${dm.heightPixels}@${dm.densityDpi}dpi",
        )

        check("stdlib") { Checks.stdlib() }
        check("stdlib.clock") { Checks.stdlibClock() }
        check("coroutines.basic") { Checks.coroutinesBasic() }
        check("coroutines.channel") { Checks.coroutinesChannel() }
        check("coroutines.async") { Checks.coroutinesAsync() }
        check("coroutines.flow") { Checks.coroutinesFlow() }

        var json: Checks.JsonResults? = null
        check("json.generate") {
            val j = withContext(Dispatchers.Default) { Checks.jsonGenerate() }
            json = j
            "${j.text.length} characters, ${j.nodeCount} nodes"
        }
        val j = json
        if (j != null) {
            var treeCount = -1
            check("json.kotlinx.tree") {
                val (t, n) = withContext(Dispatchers.Default) { Checks.jsonKotlinxTree(j) }
                treeCount = n
                "$t, $n values"
            }
            check("json.kotlinx.typed") { withContext(Dispatchers.Default) { Checks.jsonKotlinxTyped(j) }.toString() }
            check("json.handwritten") {
                val (t, n) = withContext(Dispatchers.Default) { Checks.jsonHandWritten(j) }
                check(n == treeCount) { "hand-written reader saw $n values, library saw $treeCount" }
                "$t, $n values (same as library)"
            }
            check("json.platform") { withContext(Dispatchers.Default) { Checks.jsonPlatform(j) }.toString() }
        }
        check("json.errorOffset") { Checks.jsonErrorOffset() }

        check("newapi.sameClass") { Checks.newApiSameClass() }
        check("newapi.separateClass") { Checks.newApiSeparateClass(out) }
        check("newapi.badCatch") { Checks.newApiBadCatch() }

        say("RESULT pass=$pass fail=$fail")
        val written = withContext(Dispatchers.IO) { writeReport(this@ProbeActivity, "toolchain-probe.txt", lines.joinToString("\n") + "\n") }
        say("report written to: " + if (written.isEmpty()) "nowhere" else written.joinToString(", "))
        say("DONE")
    }
}

/**
 * Writes the report to the app's own external folder and to every mounted storage that accepts it,
 * so that a USB stick can carry it away from a head unit without a computer connection.
 */
fun writeReport(context: Context, name: String, text: String): List<String> {
    val roots = LinkedHashSet<File>()
    context.getExternalFilesDir(null)?.let { roots.add(it) }
    @Suppress("DEPRECATION")
    roots.add(File(Environment.getExternalStorageDirectory(), "OpenDashboard-probe"))
    try {
        val removable = setOf("vfat", "exfat", "texfat", "ntfs", "fuseblk", "fuse", "sdcardfs", "esdfs", "msdos")
        File("/proc/mounts").forEachLine { line ->
            val parts = line.split(' ')
            if (parts.size >= 3 && parts[2] in removable) {
                val mount = parts[1]
                if (mount.startsWith("/mnt") || mount.startsWith("/storage") || mount.startsWith("/udisk") || mount.startsWith("/Removable")) {
                    roots.add(File(mount, "OpenDashboard-probe"))
                }
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "could not read mounts: $t")
    }
    val written = ArrayList<String>()
    for (dir in roots) {
        try {
            if (!dir.isDirectory && !dir.mkdirs()) continue
            val f = File(dir, name)
            f.writeText(text)
            written.add(f.absolutePath)
        } catch (t: Throwable) {
            // Not writable; try the next one.
        }
    }
    return written
}
