package me.ri3d.opendashboard.platform

import android.annotation.TargetApi
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import java.io.File

/**
 * Files in and out. Android 4.4 and later have a file dialog that needs no permission. Older devices, and head
 * units whose maker removed the dialog, get a list of the files on storage and USB sticks instead.
 */
object Exchange {
    const val PICK = 41
    const val SAVE = 42
    private const val MOST = 300

    fun hasDialog(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 19 && Dialog.open("*/*").resolveActivity(context.packageManager) != null

    /** [type] is the kind of files the dialog offers. */
    fun pick(activity: Activity, type: String) {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 19) activity.startActivityForResult(Dialog.open(type), PICK)
    }

    /** Asks where to put a file of this name. The answer arrives in `onActivityResult`. */
    fun save(activity: Activity, name: String) {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 19) activity.startActivityForResult(Dialog.create(name), SAVE)
    }

    /** Without a dialog: writes to a folder the user can reach with a cable or a file manager. */
    @Suppress("DEPRECATION")
    fun saveDirectly(context: Context, name: String, bytes: ByteArray): File {
        val folder = if (Build.VERSION.SDK_INT <= 18) File(Environment.getExternalStorageDirectory(), "OpenDashboard") else context.getExternalFilesDir(null)!!
        folder.mkdirs()
        return File(folder, name).also { it.writeBytes(bytes) }
    }

    /** Files with one of these endings on every storage that can be read, at most two folders deep. Reads the disk. */
    @Suppress("DEPRECATION")
    fun find(context: Context, endings: List<String>): List<File> {
        val roots = LinkedHashSet<File>()
        context.getExternalFilesDir(null)?.let { roots.add(it) }
        roots.add(Environment.getExternalStorageDirectory())
        roots.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        // Head units mount cards and sticks wherever their maker liked.
        for (top in listOf("/mnt", "/storage", "/udisk")) File(top).listFiles()?.filterTo(roots) { it.isDirectory && it.canRead() }
        val out = ArrayList<File>()
        val seen = HashSet<String>()
        var left = 400
        fun look(folder: File, depth: Int) {
            if (left-- <= 0) return
            for (f in folder.listFiles().orEmpty()) {
                if (f.isDirectory) {
                    if (depth > 0 && !f.name.startsWith(".")) look(f, depth - 1)
                } else if (out.size < MOST && endings.any { f.name.endsWith(it, ignoreCase = true) } && seen.add(f.name + f.length())) {
                    out.add(f)
                }
            }
        }
        for (r in roots) look(r, 2)
        return out.sortedBy { it.name.lowercase() }
    }

    /** In a class of its own: the dialog does not exist on older Android. */
    @TargetApi(19)
    private object Dialog {
        fun open(type: String): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)

        fun create(name: String): Intent =
            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name)
    }
}
