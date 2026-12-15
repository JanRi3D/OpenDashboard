package org.opendashboard.spike.headunit

import android.content.Context
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val TAG = "ODHeadUnit"

/**
 * An append-only log of what happened to the probe: starts, broadcasts, heartbeats.
 * Each line carries three clocks, because their differences tell a reboot from a sleep:
 * wall time, time since boot including sleep (er), and time since boot without sleep (up).
 */
object EventLog {
    private val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)

    private fun file(context: Context) = File(context.filesDir, "events.log")

    @Synchronized
    fun add(context: Context, event: String, detail: String = "") {
        val line = format.format(Date()) +
            " | er=" + SystemClock.elapsedRealtime() +
            " | up=" + SystemClock.uptimeMillis() +
            " | " + event + (if (detail.isEmpty()) "" else " | $detail")
        Log.i(TAG, line)
        try {
            file(context).appendText(line + "\n")
        } catch (t: Throwable) {
            Log.w(TAG, "could not write event log: $t")
        }
    }

    @Synchronized
    fun read(context: Context): String = try {
        file(context).readText()
    } catch (t: Throwable) {
        ""
    }

    fun tail(context: Context, lines: Int): List<String> = read(context).trimEnd().split('\n').takeLast(lines)

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }
}

/** Where result files can go, and writing to all of those places at once. */
object Storage {
    class Mount(val device: String, val point: String, val type: String, val options: String)

    fun mounts(): List<Mount> = try {
        File("/proc/mounts").readLines().mapNotNull { line ->
            val p = line.split(' ')
            if (p.size >= 4) Mount(p[0], p[1], p[2], p[3]) else null
        }
    } catch (t: Throwable) {
        emptyList()
    }

    private val removableTypes = setOf("vfat", "exfat", "texfat", "ntfs", "fuseblk", "fuse", "sdcardfs", "esdfs", "msdos")

    /** Mount points that look like shared or removable storage. */
    fun candidateRoots(): List<String> = mounts()
        .filter { it.type in removableTypes }
        .map { it.point }
        .filter { p -> listOf("/mnt", "/storage", "/udisk", "/Removable", "/sdcard", "/extsd", "/usb").any { p.startsWith(it) } }
        .filter { p -> listOf("/mnt/secure", "/mnt/asec", "/mnt/obb", "/storage/emulated/obb").none { p.startsWith(it) } }
        .distinct()

    class WriteResult(val path: String, val ok: Boolean, val error: String?)

    fun writeAll(context: Context, name: String, text: String): List<WriteResult> {
        val dirs = LinkedHashSet<File>()
        dirs.add(File(context.filesDir, "report"))
        context.getExternalFilesDir(null)?.let { dirs.add(it) }
        @Suppress("DEPRECATION")
        dirs.add(File(Environment.getExternalStorageDirectory(), "OpenDashboard-probe"))
        for (root in candidateRoots()) dirs.add(File(root, "OpenDashboard-probe"))
        val results = ArrayList<WriteResult>()
        for (dir in dirs) {
            try {
                if (!dir.isDirectory && !dir.mkdirs()) {
                    results.add(WriteResult(dir.absolutePath, false, "cannot create folder"))
                    continue
                }
                val f = File(dir, name)
                f.writeText(text)
                results.add(WriteResult(f.absolutePath, true, null))
            } catch (t: Throwable) {
                results.add(WriteResult(dir.absolutePath, false, t.javaClass.simpleName))
            }
        }
        return results
    }
}
