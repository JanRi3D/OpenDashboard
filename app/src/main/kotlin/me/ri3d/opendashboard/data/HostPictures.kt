package me.ri3d.opendashboard.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import org.opendashboard.engine.scene.ImageValue
import java.util.concurrent.Executor

/**
 * Pictures that do not come from a theme: app icons and covers. A display list names them by a number. Icons are
 * drawn in the background when somebody looks for them, and forgotten again when there are too many.
 *
 * For the main thread only, apart from [peek].
 */
class HostPictures(
    private val context: Context,
    private val store: PictureStore,
    private val worker: Executor,
    private val iconSize: Int,
    private val arrived: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val numbers = HashMap<String, ImageValue>()
    private val names = HashMap<Int, String>()
    private val waiting = HashSet<Int>()
    private var next = 1
    @Volatile private var cover: Bitmap? = null
    @Volatile private var coverNumber = 0
    private var preview: Bitmap? = null
    private var previewNumber = 0

    private val icons = object : LruCache<Int, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.rowBytes * value.height
    }

    /** The icon of an app by its component name, a picture by [picture], or a folder by [folder]. */
    fun icon(key: String): ImageValue = numbers[key] ?: ImageValue(next++, iconSize, iconSize).also {
        numbers[key] = it
        names[it.id] = key
    }

    fun cover(bitmap: Bitmap): ImageValue {
        val side = maxOf(bitmap.width, bitmap.height)
        val kept = if (side <= LARGEST_COVER) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, maxOf(1, bitmap.width * LARGEST_COVER / side), maxOf(1, bitmap.height * LARGEST_COVER / side), true)
        }
        cover = kept
        // A new number for each cover, so a scene notices the change.
        coverNumber = next++
        return ImageValue(coverNumber, kept.width, kept.height)
    }

    /** The picture of a theme that is being looked at before it is used. */
    fun preview(bitmap: Bitmap): ImageValue {
        preview = bitmap
        previewNumber = next++
        return ImageValue(previewNumber, bitmap.width, bitmap.height)
    }

    fun find(id: Int): Bitmap? {
        if (id == coverNumber) return cover
        if (id == previewNumber) return preview
        icons.get(id)?.let { return it }
        val key = names[id] ?: return null
        if (waiting.add(id)) {
            worker.execute {
                val bitmap = draw(key)
                main.post {
                    waiting.remove(id)
                    if (bitmap == null) {
                        // Without a picture there is nothing to wait for; asking again would not end.
                        names.remove(id)
                    } else {
                        icons.put(id, bitmap)
                        arrived()
                    }
                }
            }
        }
        return null
    }

    /** What is there already, for any thread. Nothing is drawn for it. */
    fun peek(id: Int): Bitmap? = if (id == coverNumber) cover else icons.get(id)

    /** An app was updated and may look different. */
    fun forgetIcons() {
        icons.evictAll()
        numbers.clear()
    }

    private fun draw(key: String): Bitmap? = when {
        key.startsWith(PICTURE) -> store.find(key.substring(PICTURE.length))
        key.startsWith(FOLDER) -> drawFolder(key.substring(FOLDER.length).split(SEPARATOR).filter { it.isNotEmpty() })
        else -> drawApp(key)
    }

    /** Up to four of the icons in it, on a disc that works on light and dark themes. */
    private fun drawFolder(keys: List<String>): Bitmap? = try {
        val bitmap = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.color = 0x40808080
        val size = iconSize.toFloat()
        canvas.drawRoundRect(RectF(0f, 0f, size, size), size * 0.22f, size * 0.22f, paint)
        paint.color = Color.BLACK
        val small = size * 0.34f
        val edge = size * 0.12f
        keys.take(4).forEachIndexed { i, key ->
            val x = if (i % 2 == 0) edge else size - edge - small
            val y = if (i < 2) edge else size - edge - small
            draw(key)?.let { canvas.drawBitmap(it, null, RectF(x, y, x + small, y + small), paint) }
        }
        bitmap
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun drawApp(component: String): Bitmap? = try {
        val name = ComponentName.unflattenFromString(component)
        val drawable = if (name == null) null else context.packageManager.getActivityIcon(name)
        if (drawable == null) {
            null
        } else {
            val bitmap = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, iconSize, iconSize)
            drawable.draw(Canvas(bitmap))
            bitmap
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    companion object {
        private const val LARGEST_COVER = 600
        private const val PICTURE = "picture:"
        private const val FOLDER = "folder:"
        private const val SEPARATOR = "|"

        /** The key of a picture in the [PictureStore]. */
        fun picture(name: String): String = PICTURE + name

        /** The key of a folder in which the apps with these keys are. */
        fun folder(keys: List<String>): String = FOLDER + keys.take(4).joinToString(SEPARATOR)
    }
}
