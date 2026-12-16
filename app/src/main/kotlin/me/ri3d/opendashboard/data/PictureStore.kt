package me.ri3d.opendashboard.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import me.ri3d.opendashboard.platform.PictureDecoder
import org.opendashboard.engine.pack.Sha256
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Pictures the user chose for apps, as square PNG files the launcher wrote itself. A name is made from the content,
 * so the same picture is stored once. Not for the main thread.
 */
class PictureStore(private val folder: File, private val decoder: PictureDecoder, private val side: Int) {
    /** Takes a picture from anywhere. Returns its name, or null if it is none. */
    fun add(bytes: ByteArray): String? {
        val picture = try {
            decoder.decode(bytes, side * 2)
        } finally {
            decoder.release()
        }
        return picture?.let { add(it) }
    }

    /** The whole picture, in the middle of a square that is transparent where nothing is. */
    fun add(picture: Bitmap): String? {
        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val scale = side.toFloat() / maxOf(picture.width, picture.height)
        val w = maxOf(1, (picture.width * scale).toInt())
        val h = maxOf(1, (picture.height * scale).toInt())
        val x = (side - w) / 2
        val y = (side - h) / 2
        Canvas(square).drawBitmap(picture, null, Rect(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val bytes = ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val name = Sha256.hex(bytes).substring(0, 32) + ".png"
        val file = File(folder, name)
        if (!file.isFile) {
            folder.mkdirs()
            val next = File(file.path + ".new")
            next.writeBytes(bytes)
            if (!next.renameTo(file)) return null
        }
        return name
    }

    fun find(name: String): Bitmap? = if (isName(name)) BitmapFactory.decodeFile(File(folder, name).path) else null

    fun bytes(name: String): ByteArray? = File(folder, name).takeIf { isName(name) && it.isFile }?.readBytes()

    /** Deletes what no profile needs any more. */
    fun keep(names: Set<String>) {
        for (f in folder.listFiles().orEmpty()) if (f.name !in names) f.delete()
    }

    companion object {
        private val NAME = Regex("[0-9a-f]{32}\\.png")

        fun isName(text: String): Boolean = NAME.matches(text)
    }
}
