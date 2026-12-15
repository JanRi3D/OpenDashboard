package me.ri3d.opendashboard.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import me.ri3d.opendashboard.render.Painter
import me.ri3d.opendashboard.render.Pictures
import org.opendashboard.engine.pack.Sha256
import org.opendashboard.engine.scene.ThemeUse
import org.opendashboard.engine.scene.UiState
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.TokenTable
import java.io.File

/** A theme with everything Android needs to show it. Built away from the main thread. */
class LoadedTheme(
    /** Its file in the theme store; null for a theme inside the app. */
    val file: String?,
    val theme: Theme,
    val use: ThemeUse,
    files: ThemeFiles,
    fontFolder: File,
    hostPictures: (Int) -> Bitmap?,
    maxPictureSide: Int,
) {
    val tokens = TokenTable(theme)
    val state = UiState(theme)

    private val pictures = arrayOfNulls<Bitmap>(theme.images.size)

    private val fonts: Array<Typeface> = Array(theme.fonts.size) {
        val entry = theme.fonts[it]
        // Android reads fonts from files only. The name is the content's hash, so equal fonts share one file.
        val bytes = files.bytes(entry.src)
        if (bytes == null) {
            Typeface.DEFAULT
        } else {
            val f = File(fontFolder, Sha256.hex(bytes).substring(0, 32) + ".ttf")
            if (f.length() != bytes.size.toLong()) {
                fontFolder.mkdirs()
                val next = File(f.path + ".new")
                next.writeBytes(bytes)
                next.renameTo(f)
            }
            Typeface.createFromFile(f)
        }
    }

    val painter = Painter(theme, fonts, object : Pictures {
        override fun ofTheme(index: Int): Bitmap? = pictures[index]

        override fun ofHost(id: Int): Bitmap? = hostPictures(id)
    })

    init {
        for (i in theme.images.indices) {
            val image = theme.images[i]
            val bytes = files.bytes(image.path) ?: continue
            val options = BitmapFactory.Options()
            options.inSampleSize = 1
            // Nothing larger than the screen is kept; old devices have a few dozen megabytes for everything.
            while (image.info.width / (options.inSampleSize * 2) >= maxPictureSide || image.info.height / (options.inSampleSize * 2) >= maxPictureSide) options.inSampleSize *= 2
            pictures[i] = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    }
}
