package me.ri3d.opendashboard.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import org.opendashboard.engine.scene.ImageValue
import java.util.concurrent.Executor

/**
 * Pictures that do not come from a theme: app icons and covers. A display list names them by a number. Icons are
 * drawn in the background when somebody looks for them, and forgotten again when there are too many.
 *
 * For the main thread only.
 */
class HostPictures(private val context: Context, private val worker: Executor, private val iconSize: Int, private val arrived: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val numbers = HashMap<String, ImageValue>()
    private val names = HashMap<Int, String>()
    private val waiting = HashSet<Int>()
    private var next = 1
    private var cover: Bitmap? = null
    private var coverNumber = 0
    private var preview: Bitmap? = null
    private var previewNumber = 0

    private val icons = object : LruCache<Int, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.rowBytes * value.height
    }

    /** The icon of the app with this component name. */
    fun icon(component: String): ImageValue = numbers[component] ?: ImageValue(next++, iconSize, iconSize).also {
        numbers[component] = it
        names[it.id] = component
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
        val component = names[id] ?: return null
        if (waiting.add(id)) {
            worker.execute {
                val bitmap = draw(component)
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

    /** An app was updated and may look different. */
    fun forgetIcons() {
        icons.evictAll()
        numbers.clear()
    }

    private fun draw(component: String): Bitmap? = try {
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

    private companion object {
        const val LARGEST_COVER = 600
    }
}
