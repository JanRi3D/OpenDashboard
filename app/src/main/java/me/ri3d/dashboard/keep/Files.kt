package me.ri3d.dashboard.keep

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.page.FilesPage
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Opens and saves files. Android has a window of its own for this since 4.4, but many radios are older or came without
 * it. There the app shows a list of what lies on the device and on USB sticks.
 */
object Files {
    /** A file that can be read. [usb] says whether it lies on a stick or card. */
    class Found(val name: String, val at: Long, val usb: Boolean, val path: File?, private val stream: () -> InputStream) {
        fun <T> read(use: (InputStream) -> T): T = stream().use(use)

        /** Text of a reasonable size. */
        fun text(): String = read { input ->
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(part)
                if (count < 0) break
                out.write(part, 0, count)
                require(out.size() <= MOST) { "Too large" }
            }
            out.toString("UTF-8")
        }
    }

    private const val MOST = 32 * 1024 * 1024
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun file(file: File, usb: Boolean) = Found(file.name, file.lastModified(), usb, file) { file.inputStream() }

    /** Lets the user choose a file. */
    fun open(home: HomeActivity, types: List<String>, extensions: List<String>, then: (Found) -> Unit) {
        if (Build.VERSION.SDK_INT >= 19) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types.singleOrNull() ?: "*/*")
            if (types.size > 1) intent.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
            if (answers(home, intent) && home.ask(intent) { answer -> answer?.data?.let { then(of(home, it)) } }) return
        }
        reading(home) { home.open(FilesPage(home, extensions, then)) }
    }

    /** Whether something real opens it. On some radios an empty stub answers and closes at once. */
    private fun answers(home: HomeActivity, intent: Intent): Boolean {
        val found = home.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return false
        return "stub" !in found.name.lowercase() && "stub" !in found.packageName
    }

    private fun of(context: Context, uri: Uri): Found {
        var name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.let { real -> name = real } }
        } catch (e: RuntimeException) {
            Log.write("Files", "No name for $uri", e)
        }
        // The first part of a document's number is the volume; everything but "primary" can be pulled out.
        val volume = Uri.decode(uri.encodedPath.orEmpty()).substringAfterLast("document/").substringBefore(':')
        val usb = uri.authority == "com.android.externalstorage.documents" && volume != "primary" && volume != "home"
        return Found(name, 0, usb, null) { context.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException(uri.toString()) }
    }

    /** Saves a new file where the user wants it, and then tells [done]. */
    fun save(home: HomeActivity, name: String, type: String, done: () -> Unit = {}, content: () -> String) {
        if (Build.VERSION.SDK_INT >= 19) {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE, name)
            if (answers(home, intent) && home.ask(intent) { answer ->
                    val uri = answer?.data ?: return@ask
                    write(home, name, content, R.string.saved_as, done) { text ->
                        home.contentResolver.openOutputStream(uri, "w")!!.use { it.write(text.toByteArray()) }
                        // Android or the user may have given it another name.
                        of(home, uri).name
                    }
                }
            ) return
        }
        writing(home) {
            val places = roots(home)
            val stick = places.firstOrNull { it.usb && it.path.canWrite() }
            val own = File(Environment.getExternalStorageDirectory(), FOLDER)
            // A stick that is plugged in is there for a reason.
            val folder = if (stick != null) File(stick.path, FOLDER) else if (own.isDirectory || own.mkdirs()) own else home.getExternalFilesDir(null) ?: home.filesDir
            val said = if (stick != null) R.string.saved_on_the_stick else if (folder == own) R.string.saved_in_folder else R.string.saved_as
            write(home, name, content, said, done) { text ->
                folder.mkdirs()
                folder.writeNew(name, text)
            }
        }
    }

    private fun write(home: HomeActivity, name: String, content: () -> String, said: Int, done: () -> Unit, to: (String) -> String) {
        val text = content()
        worker.execute {
            val saved = try {
                to(text)
            } catch (e: Exception) {
                Log.write("Files", "Could not write $name", e)
                null
            }
            main.post {
                if (saved == null) return@post home.hint(R.string.could_not_be_saved)
                home.hint(said, saved)
                done()
            }
        }
    }

    // ---- The list of our own

    class Root(val path: File, val usb: Boolean)

    /** The memory of the device and everything that is plugged in. */
    fun roots(context: Context): List<Root> {
        val own = Environment.getExternalStorageDirectory()
        val found = ArrayList<Root>()
        fun add(file: File, usb: Boolean) {
            val real = try {
                file.canonicalFile
            } catch (e: java.io.IOException) {
                return
            }
            if (found.none { it.path == real } && real.isDirectory && real.canRead()) found += Root(real, usb)
        }
        add(own, false)
        if (Build.VERSION.SDK_INT >= 19) for (dir in context.getExternalFilesDirs(null).filterNotNull()) add(File(dir.path.substringBefore("/Android/")), true)
        // Before that there was no way to ask. The names differ from maker to maker, the list of what is mounted does not lie.
        try {
            for (line in File("/proc/mounts").readLines()) {
                val parts = line.split(' ')
                if (parts.size < 3 || parts[2] !in FILE_SYSTEMS) continue
                val path = parts[1].replace("\\040", " ")
                if (path.startsWith("/storage/") || path.startsWith("/mnt/") || path.startsWith("/udisk")) add(File(path), true)
            }
        } catch (e: java.io.IOException) {
            Log.write("Files", "Could not see what is mounted", e)
        }
        return found
    }

    /** Files with one of the [extensions], the newest first. Goes three folders deep. */
    fun find(context: Context, extensions: List<String>, then: (List<Found>) -> Unit) {
        worker.execute {
            val found = ArrayList<Found>()
            fun look(folder: File, usb: Boolean, depth: Int) {
                if (found.size >= 300) return
                for (file in folder.listFiles().orEmpty().take(2000)) when {
                    file.name.startsWith(".") -> Unit
                    file.isDirectory -> if (depth > 0 && file.name != "Android") look(file, usb, depth - 1)
                    file.extension.lowercase() in extensions -> found += file(file, usb)
                }
            }
            for (root in roots(context)) look(root.path, root.usb, 3)
            context.getExternalFilesDir(null)?.let { look(it, false, 1) }
            val sorted = found.distinctBy { it.path }.sortedByDescending { it.at }
            main.post { then(sorted) }
        }
    }

    /** Runs [then] as soon as files may be read. From Android 13 on nothing is left to ask for. */
    fun reading(home: HomeActivity, then: () -> Unit) =
        if (Build.VERSION.SDK_INT < 33) home.permit(Manifest.permission.READ_EXTERNAL_STORAGE) { then() } else then()

    private fun writing(home: HomeActivity, then: () -> Unit) =
        if (Build.VERSION.SDK_INT < 29) home.permit(Manifest.permission.WRITE_EXTERNAL_STORAGE) { then() } else then()

    fun mayRead(context: Context) = Build.VERSION.SDK_INT < 23 || Build.VERSION.SDK_INT > 32 ||
        context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    // ---- Pictures

    /** The middle of a picture as a square of [side] pixels, or null when it is none. */
    fun picture(file: Found, side: Int): Bitmap? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file.read { BitmapFactory.decodeStream(it, null, size) }
        // A photo of twelve megapixels does not fit into the memory of a radio.
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (max(1, minOf(size.outWidth, size.outHeight) / (inSampleSize * 2)) >= side) inSampleSize *= 2
        }
        file.read { BitmapFactory.decodeStream(it, null, options) }?.let { whole ->
            val edge = minOf(whole.width, whole.height)
            val square = Bitmap.createBitmap(whole, (whole.width - edge) / 2, (whole.height - edge) / 2, edge, edge)
            if (edge <= side) square else Bitmap.createScaledBitmap(square, side, side, true)
        }
    } catch (e: Exception) {
        Log.write("Files", "No picture in ${file.name}", e)
        null
    }

    private const val FOLDER = "OpenDashboard"
    private val FILE_SYSTEMS = setOf("vfat", "fuseblk", "ntfs", "exfat", "texfat", "tntfs", "ufsd", "ext4", "fuse", "sdfat", "sdcardfs")
}

/**
 * Writes a new file into this folder and gives back its name. What has this name already stays as it is, and the new one
 * gets a number, as in the window of Android.
 */
internal fun File.writeNew(name: String, text: String): String {
    var file = File(this, name)
    var number = 0
    while (file.exists()) file = File(this, "${name.substringBeforeLast('.')} (${++number}).${name.substringAfterLast('.')}")
    try {
        file.writeText(text)
    } catch (e: IOException) {
        // Half a file helps nobody.
        file.delete()
        throw e
    }
    return file.name
}
