package me.ri3d.opendashboard.platform

import android.content.Context
import me.ri3d.opendashboard.BuildConfig
import java.io.File

/**
 * Makes a theme fail on purpose while it is on the screen, to try out the way back to one that works. Only in
 * debug builds. The file `fault.txt` in the app's folder has one line for each theme that is to fail:
 *
 *     throw org.example.blue        an exception, which the launcher catches
 *     die org.example.blue          an error that ends the process, as running out of memory does
 */
object Fault {
    fun strike(context: Context, theme: String) {
        if (!BuildConfig.DEBUG) return
        val file = File(context.filesDir, "fault.txt")
        val kind = if (file.isFile) file.readLines().map { it.trim().split(' ') }.firstOrNull { it.getOrNull(1) == theme }?.get(0) else null
        when (kind) {
            "throw" -> throw IllegalStateException("Fault on purpose in $theme")
            "die" -> throw OutOfMemoryError("Fault on purpose in $theme")
        }
    }
}
