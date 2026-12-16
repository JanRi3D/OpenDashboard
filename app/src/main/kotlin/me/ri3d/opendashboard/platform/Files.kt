package me.ri3d.opendashboard.platform

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Writes so that a power cut at any moment leaves either the old or the new content: first beside the old file,
 * then onto the disk, then in its place. The file before the last one stays as a copy.
 */
fun File.writeSafely(bytes: ByteArray) {
    parentFile?.mkdirs()
    val next = File("$path.new")
    FileOutputStream(next).use {
        it.write(bytes)
        it.fd.sync()
    }
    val copy = File("$path.old")
    if (exists()) {
        copy.delete()
        renameTo(copy)
    }
    if (!next.renameTo(this)) throw IOException("Cannot replace $path")
}

/** Deletes the file and its copies. */
fun File.deleteSafely() {
    delete()
    File("$path.old").delete()
    File("$path.new").delete()
}

/** The content, or that of the copy if the file itself is missing or [valid] refuses it. Null if neither serves. */
fun <T> File.readSafely(valid: (ByteArray) -> T?): T? {
    for (f in listOf(this, File("$path.old"))) {
        if (!f.isFile) continue
        val result = try {
            valid(f.readBytes())
        } catch (_: Exception) {
            null
        }
        if (result != null) return result
    }
    return null
}

/** Reads everything, or returns null if there is more than [limit]. */
fun InputStream.readUpTo(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > limit) return null
        out.write(buffer, 0, n)
    }
}
