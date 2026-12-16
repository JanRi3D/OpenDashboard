package me.ri3d.opendashboard.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import me.ri3d.opendashboard.platform.PictureDecoder
import me.ri3d.opendashboard.platform.decodePicture
import me.ri3d.opendashboard.platform.readUpTo
import org.opendashboard.engine.expr.FormatSettings
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.Severity
import org.opendashboard.engine.pack.PersonalApp
import org.opendashboard.engine.pack.PersonalPart
import org.opendashboard.engine.pack.ThemePackage
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Scene
import org.opendashboard.engine.scene.ThemeValidator
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader
import java.io.File

/** The outcome of looking at a package somebody wants to use. */
class Checked(
    val theme: LoadedTheme?,
    val bytes: ByteArray,
    /** Why it is refused, or what will not look as intended. In the words of the engine. */
    val errors: List<String>,
    val warnings: List<String>,
    /** The longest time a page took for its first picture. */
    val slowestPageMillis: Double,
    /** Its start page with what is known right now, for the question whether to use it. */
    val preview: Bitmap?,
    /** The apps its author chose for places of the theme, if the package brings them along. */
    val apps: List<PersonalApp>,
) {
    companion object {
        /** For what could not even be looked at. Written like a finding of the engine. */
        fun refused(code: String, message: String) = Checked(null, ByteArray(0), listOf("error [$code] $message"), emptyList(), 0.0, null, emptyList())
    }
}

/** The themes on this device. Package files are kept exactly as they arrived and are never changed. */
class ThemeStore(private val context: Context, private val hostPictures: (Int) -> Bitmap?, private val maxPictureSide: Int) {
    private val folder = ThemeFolder(File(context.filesDir, "themes"))
    private val fonts = File(context.cacheDir, "fonts")
    private val decoder = PictureDecoder(context, File(context.cacheDir, "pictures"))

    fun builtIn(): LoadedTheme = bundled("default")

    /** The launcher's own screens. They are drawn by the same engine but cannot be replaced by a theme. */
    fun system(): LoadedTheme = bundled("system")

    fun load(file: String?): LoadedTheme = if (file == null) builtIn() else usable { d -> ThemePackage.open(folder.file(file).readBytes(), d)?.let { loaded(file, it, d, trusted = false) } }

    private fun bundled(name: String): LoadedTheme = usable { loaded(null, files(name), it, trusted = true) }

    private fun <T> usable(open: (Diagnostics) -> T?): T {
        val d = Diagnostics(20)
        return open(d) ?: throw IllegalStateException("The theme cannot be used: " + d.items.firstOrNull())
    }

    /** A theme inside the app. What both of them need, above all the fonts, is there only once (`odtheme bundle`). */
    private fun files(name: String): ThemeFiles {
        val files = part(name)
        val shared = part("shared")
        for (p in shared.paths()) if (p != "manifest.json") ThemePackage.add(files, p, shared.raw(p)!!)
        return files
    }

    private fun part(name: String): ThemeFiles = usable { d -> ThemePackage.open(context.assets.open("themes/$name").use { it.readUpTo(ThemePackage.MAX_PACKAGE)!! }, d) }

    /** Only what came with the app is [trusted]: pictures from anywhere else are decoded in a process of their own. */
    private fun loaded(file: String?, files: ThemeFiles, d: Diagnostics, trusted: Boolean, hostPictures: (Int) -> Bitmap? = this.hostPictures): LoadedTheme? {
        val theme = ThemeReader.read(files, d) ?: return null
        val use = ThemeValidator.validate(theme, d)
        if (d.hasErrors) return null
        try {
            return LoadedTheme(file, theme, use, files, fonts, hostPictures) { if (trusted) decodePicture(it, maxPictureSide) else decoder.decode(it, maxPictureSide) }
        } finally {
            decoder.release()
        }
    }

    /**
     * Opens, validates and draws a package once, on every page, without showing it (architecture 3.4). Only what
     * survives this can be activated. [data] and [hostPictures] must be usable on this thread.
     */
    fun check(bytes: ByteArray, width: Int, height: Int, data: DataStore, hostPictures: (Int) -> Bitmap?): Checked {
        val d = Diagnostics(60)
        var theme: LoadedTheme? = null
        var apps = emptyList<PersonalApp>()
        val trial = Trial()
        try {
            theme = ThemePackage.open(bytes, d)?.let {
                apps = PersonalPart.apps(it, d)
                loaded(null, it, d, trusted = false, hostPictures)
            }
            if (theme != null) {
                for (p in theme.unreadable) d.warning("image.unreadable", "This device cannot show the picture $p", null)
                if (!theme.use.reachesApps) d.error("theme.apps", "From its start page the list of all apps cannot be reached", null)
                if (!theme.use.reachesSettings) d.error("theme.settings", "From its start page the launcher's settings cannot be reached", null)
                trial.run(theme, width, height, data, d)
            }
        } catch (e: Exception) {
            d.error("theme.trial", "The theme failed on this device: $e", null)
        } catch (e: OutOfMemoryError) {
            d.error("theme.memory", "The theme needs more memory than this device has", null)
        } catch (e: StackOverflowError) {
            d.error("theme.trial", "The theme is nested too deeply for this device", null)
        }
        return Checked(
            theme.takeIf { !d.hasErrors }, bytes,
            d.items.filter { it.severity == Severity.ERROR }.map { it.toString() },
            d.items.filter { it.severity != Severity.ERROR }.map { it.toString() },
            trial.slowest, trial.preview, apps,
        )
    }

    private class Trial {
        var slowest = 0.0
        var preview: Bitmap? = null

        fun run(loaded: LoadedTheme, width: Int, height: Int, data: DataStore, d: Diagnostics) {
            val match = loaded.theme.matchScreen(width.toDouble(), height.toDouble())
            if (match == null) {
                d.error("theme.screen", "The theme has no layout for this screen", null)
                return
            }
            if (match.letterboxed) d.warning("theme.screen", "The theme was not made for a screen of this shape and gets bars around it", null)
            val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(picture)
            loaded.painter.scale = match.scale.toFloat()
            for (page in loaded.theme.pages) {
                canvas.drawColor(Color.BLACK)
                val start = System.nanoTime()
                val scene = Scene.build(loaded.theme, page.id, match, data, loaded.state, loaded.tokens, Formats(FormatSettings()), d)
                if (scene == null) {
                    d.error("theme.trial", "The page '${page.id}' cannot be shown", null)
                    continue
                }
                for (layer in scene.update().layers) loaded.painter.draw(canvas, layer.ops, layer.size)
                slowest = maxOf(slowest, (System.nanoTime() - start) / 1e6)
                if (page.id == loaded.theme.startPage) preview = Bitmap.createScaledBitmap(picture, PREVIEW_WIDTH, maxOf(1, PREVIEW_WIDTH * height / width), true)
            }
            picture.recycle()
        }

        private companion object {
            const val PREVIEW_WIDTH = 960
        }
    }

    /** Keeps a checked package and returns its file name. [inUse] is the theme on the screen. */
    fun install(checked: Checked, inUse: String?): String {
        val theme = checked.theme!!.theme
        return folder.add(theme.id, theme.name, theme.version, checked.bytes, inUse)
    }

    fun list(builtIn: ThemeEntry, inUse: String?): List<ThemeEntry> = listOf(builtIn) + folder.list(inUse)

    /** The package as it can be given to others: without the choices of the person it came from. */
    fun toPassOn(file: String?): ByteArray = PersonalPart.without(bytes(file))

    private fun bytes(file: String?): ByteArray = if (file == null) ThemePackage.write(files("default")) else folder.file(file).readBytes()

    /** The packages the user installed, for a backup. */
    fun installed(): List<ByteArray> = folder.list(null).mapNotNull { it.file }.map { folder.file(it).readBytes() }

    fun exists(file: String): Boolean = folder.exists(file)

    fun delete(file: String, inUse: String?) = folder.delete(file, inUse)
}
