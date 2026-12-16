package me.ri3d.opendashboard.platform

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.util.Log
import org.opendashboard.engine.pack.Sha256
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Decodes a picture in this process. Its longer side ends up below twice [maxSide]: old devices have little memory. */
fun decodePicture(bytes: ByteArray, maxSide: Int): Bitmap? {
    val options = BitmapFactory.Options()
    options.inJustDecodeBounds = true
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= maxSide) options.inSampleSize *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

/**
 * Decodes pictures of unknown origin. Android's decoders had flaws through which a prepared picture could run code,
 * and Android 4 will never get the corrections. So this service runs in a process of its own that Android gives no
 * permissions, no files and no network (`isolatedProcess` in the manifest). What comes back are plain pixels.
 */
class DecoderService : Service() {
    override fun onBind(intent: Intent): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != DECODE) return super.onTransact(code, data, reply, flags)
            val input = data.readFileDescriptor()
            val output = data.readFileDescriptor()
            val maxSide = data.readInt()
            // A picture can also be made to keep a decoder busy for ever.
            val done = CountDownLatch(1)
            thread(isDaemon = true) { if (!done.await(LIMIT_SECONDS, TimeUnit.SECONDS)) exitProcess(1) }
            try {
                val bytes = ParcelFileDescriptor.AutoCloseInputStream(input).use { it.readUpTo(MAX_BYTES) }
                DataOutputStream(BufferedOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(output), 1 shl 16)).use { out ->
                    val bitmap = if (bytes == null) null else decodePicture(bytes, maxSide)
                    if (bitmap == null) return@use out.writeInt(0)
                    out.writeInt(bitmap.width)
                    out.writeInt(bitmap.height)
                    val row = IntArray(bitmap.width)
                    for (y in 0 until bitmap.height) {
                        bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
                        for (pixel in row) out.writeInt(pixel)
                    }
                }
            } catch (e: Exception) {
                Log.w("OpenDashboard", "A picture could not be decoded", e)
            } finally {
                done.countDown()
            }
            return true
        }
    }

    companion object {
        const val DECODE = IBinder.FIRST_CALL_TRANSACTION
        const val LIMIT_SECONDS = 15L
        const val MAX_BYTES = 32 * 1024 * 1024
    }
}

/**
 * The launcher's side of [DecoderService]. The result is kept as a picture the launcher wrote itself, so each one is
 * decoded there only once and later starts are not slowed down.
 *
 * Not for the main thread, which has to be free to receive the connection. Call [release] when done for now.
 */
class PictureDecoder(private val context: Context, private val folder: File) {
    private var connection: ServiceConnection? = null
    private var service: IBinder? = null

    fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val kept = File(folder, "${Sha256.hex(bytes).substring(0, 40)}-$maxSide.png")
        if (kept.isFile) BitmapFactory.decodeFile(kept.path)?.let { return it }
        val bitmap = outside(bytes, maxSide) ?: return null
        folder.mkdirs()
        val next = File(kept.path + ".new")
        val written = FileOutputStream(next).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!written || !next.renameTo(kept)) next.delete()
        return bitmap
    }

    fun release() {
        connection?.let { context.unbindService(it) }
        connection = null
        service = null
    }

    private fun connect(): IBinder? {
        service?.let { if (it.isBinderAlive) return it }
        release()
        val ready = CountDownLatch(1)
        val next = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = binder
                ready.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
            }
        }
        connection = next
        if (!context.bindService(Intent(context, DecoderService::class.java), next, Context.BIND_AUTO_CREATE)) return null
        ready.await(CONNECT_SECONDS, TimeUnit.SECONDS)
        return service
    }

    private fun outside(bytes: ByteArray, maxSide: Int): Bitmap? {
        val target = connect() ?: return null
        val (theirInput, input) = ParcelFileDescriptor.createPipe()
        val (output, theirOutput) = ParcelFileDescriptor.createPipe()
        val data = Parcel.obtain()
        try {
            data.writeFileDescriptor(theirInput.fileDescriptor)
            data.writeFileDescriptor(theirOutput.fileDescriptor)
            data.writeInt(maxSide)
            target.transact(DecoderService.DECODE, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: Exception) {
            input.close()
            output.close()
            return null
        } finally {
            data.recycle()
            // With these closed here, the end of the other process ends the reading below.
            theirInput.close()
            theirOutput.close()
        }
        thread(isDaemon = true) {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(bytes) }
            } catch (_: Exception) {
            }
        }
        val answer = FutureTask { receive(output, maxSide) }
        thread(isDaemon = true) { answer.run() }
        return try {
            answer.get(DecoderService.LIMIT_SECONDS + CONNECT_SECONDS, TimeUnit.SECONDS)
        } catch (_: Exception) {
            null
        }
    }

    /** The other side may have been taken over, so its answer is not believed blindly. */
    private fun receive(output: ParcelFileDescriptor, maxSide: Int): Bitmap? =
        DataInputStream(BufferedInputStream(ParcelFileDescriptor.AutoCloseInputStream(output), 1 shl 16)).use { input ->
            val width = input.readInt()
            if (width !in 1 until 2 * maxSide) return null
            val height = input.readInt()
            if (height !in 1 until 2 * maxSide) return null
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val bytes = ByteArray(width * 4)
            val row = IntArray(width)
            for (y in 0 until height) {
                input.readFully(bytes)
                for (x in 0 until width) {
                    val i = x * 4
                    row[x] = (bytes[i].toInt() and 255 shl 24) or (bytes[i + 1].toInt() and 255 shl 16) or (bytes[i + 2].toInt() and 255 shl 8) or (bytes[i + 3].toInt() and 255)
                }
                bitmap.setPixels(row, 0, width, 0, y, width, 1)
            }
            bitmap
        }

    private companion object {
        const val CONNECT_SECONDS = 10L
    }
}
