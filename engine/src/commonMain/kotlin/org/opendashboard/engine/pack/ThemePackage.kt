package org.opendashboard.engine.pack

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonReader
import org.opendashboard.engine.model.JsonString
import org.opendashboard.engine.model.SourceFile
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader

/**
 * Opens and writes `.odtheme` files (theme format 3 and 9.2).
 *
 * A package comes from anywhere: a stranger's USB stick, a forum. Everything is checked before its content is
 * looked at: sizes, number of files, paths that lead out of the package, compression that unpacks into far
 * more than a theme needs, and whether a file is what its name says.
 */
object ThemePackage {
    const val MAX_PACKAGE = 32 * 1024 * 1024
    const val MAX_FILES = 512

    /** All files together, unpacked. */
    const val MAX_UNPACKED = 96 * 1024 * 1024
    const val MAX_TEXT_FILE = 2 * 1024 * 1024
    const val MAX_IMAGE_SIDE = 4096

    private class Entry(val path: String, val method: Int, val crc: Int, val packed: Int, val size: Int, val header: Int)

    /** Returns the files, or null after reporting why the package is refused. */
    fun open(bytes: ByteArray, diagnostics: Diagnostics): ThemeFiles? {
        fun refuse(code: String, message: String): ThemeFiles? {
            diagnostics.error(code, message, null)
            return null
        }
        if (bytes.size > MAX_PACKAGE) return refuse("package.size", "The package is larger than ${MAX_PACKAGE / 1024 / 1024} MB")
        val end = findEnd(bytes)
        if (end < 0) return refuse("package.notZip", "The file is not a theme package")
        val count = u16(bytes, end + 10)
        val directory = u32(bytes, end + 16)
        if (count == 0xFFFF || directory < 0) return refuse("package.damaged", "This kind of ZIP file is not supported")
        if (count > MAX_FILES) return refuse("package.files", "The package has more than $MAX_FILES files")
        val entries = ArrayList<Entry>()
        val seen = HashSet<String>()
        var p = directory
        var total = 0.0
        for (k in 0 until count) {
            if (p < 0 || p + 46 > end || u32(bytes, p) != 0x02014b50) return refuse("package.damaged", "The package's list of files is damaged")
            val flags = u16(bytes, p + 8)
            val method = u16(bytes, p + 10)
            val packed = u32(bytes, p + 20)
            val size = u32(bytes, p + 24)
            val nameLength = u16(bytes, p + 28)
            val header = u32(bytes, p + 42)
            val next = p + 46 + nameLength + u16(bytes, p + 30) + u16(bytes, p + 32)
            if (next > end || packed < 0 || size < 0 || header < 0) return refuse("package.damaged", "The package's list of files is damaged")
            val path = try {
                bytes.decodeToString(p + 46, p + 46 + nameLength, throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                return refuse("package.path", "A file name in the package is not readable")
            }
            val crc = u32(bytes, p + 16)
            p = next
            if (path.endsWith("/") && size == 0) continue
            if (!ThemeReader.isSafePath(path)) return refuse("package.path", "The package contains the path '$path', which is not allowed")
            // Two names that differ only in capitals would be one file on some systems.
            if (!seen.add(path.lowercase())) return refuse("package.path", "The package contains '$path' twice")
            if (flags and 1 != 0) return refuse("package.encrypted", "The package is encrypted")
            if (method != 0 && method != 8) return refuse("package.damaged", "'$path' is compressed in a way that is not supported")
            if (size > MAX_UNPACKED || (size > 1024 * 1024 && size / 200 > packed)) return refuse("package.size", "'$path' unpacks to far more than a theme needs")
            total += size
            if (total > MAX_UNPACKED) return refuse("package.size", "The package unpacks to more than ${MAX_UNPACKED / 1024 / 1024} MB")
            entries.add(Entry(path, method, crc, packed, size, header))
        }
        val files = ThemeFiles()
        for (e in entries) {
            if (e.header + 30 > bytes.size || u32(bytes, e.header) != 0x04034b50) return refuse("package.damaged", "'${e.path}' is damaged")
            val start = e.header + 30 + u16(bytes, e.header + 26) + u16(bytes, e.header + 28)
            if (start > bytes.size || bytes.size - start < e.packed) return refuse("package.damaged", "'${e.path}' is damaged")
            val data = if (e.method == 0) {
                if (e.packed != e.size) return refuse("package.damaged", "'${e.path}' is damaged")
                bytes.copyOfRange(start, start + e.size)
            } else {
                try {
                    Inflate(bytes, start, start + e.packed, e.size).run()
                } catch (x: InflateError) {
                    return refuse("package.damaged", "'${e.path}' is damaged: ${x.problem}")
                }
            }
            if (Crc32.of(data) != e.crc) return refuse("package.damaged", "'${e.path}' is damaged")
            val problem = add(files, e.path, data)
            if (problem != null) return refuse("package.content", problem)
        }
        if (files.text("manifest.json") == null) return refuse("file.missing", "The package has no file 'manifest.json'")
        if (!verify(files, diagnostics)) return null
        return files
    }

    /** Whether [path] may name a file in a package: forward slashes, no way out of the package. */
    fun isSafePath(path: String): Boolean = ThemeReader.isSafePath(path)

    /**
     * Puts one file into the table after looking at what it really is. Returns the reason if it does not belong
     * in a theme. Also used by tools that read a theme from a folder.
     */
    fun add(files: ThemeFiles, path: String, data: ByteArray): String? {
        val dot = path.lastIndexOf('.')
        when (if (dot < 0) "" else path.substring(dot + 1).lowercase()) {
            "json", "svg", "txt", "md" -> {
                if (data.size > MAX_TEXT_FILE) return "'$path' is larger than ${MAX_TEXT_FILE / 1024 / 1024} MB"
                val from = if (data.size >= 3 && data[0] == 0xEF.toByte() && data[1] == 0xBB.toByte() && data[2] == 0xBF.toByte()) 3 else 0
                val text = try {
                    data.decodeToString(from, data.size, throwOnInvalidSequence = true)
                } catch (_: CharacterCodingException) {
                    return "'$path' is not a text in UTF-8"
                }
                files.putText(path, text)
            }

            "png", "jpg", "jpeg" -> {
                val info = ImageInfo.read(data) ?: return "'$path' is not a PNG or JPEG image"
                if (info.width > MAX_IMAGE_SIDE || info.height > MAX_IMAGE_SIDE) {
                    return "'$path' is ${info.width} by ${info.height} pixels large; at most $MAX_IMAGE_SIDE are allowed in each direction"
                }
                files.putBytes(path, data)
            }

            "ttf", "otf" -> files.putBytes(path, data)
            else -> return "'$path' is not a kind of file that belongs in a theme"
        }
        return null
    }

    /** The hash of every file but the manifest, as the manifest's `files` lists them. */
    fun hashes(files: ThemeFiles): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (path in files.paths()) if (path != "manifest.json") out[path] = Sha256.hex(files.raw(path)!!)
        return out
    }

    /** Compares the files with the hashes in the manifest, if it lists any. */
    internal fun verify(files: ThemeFiles, d: Diagnostics): Boolean {
        val source = SourceFile("manifest.json", files.text("manifest.json")!!)
        // A manifest that cannot be read is reported when the theme itself is read.
        val listed = (JsonReader.parse(source, Diagnostics()) as? JsonObject)?.get("files") as? JsonObject ?: return true
        val actual = hashes(files)
        var ok = true
        for (i in 0 until listed.size) {
            val path = listed.nameAt(i)
            val wanted = (listed.valueAt(i) as? JsonString)?.value
            if (actual[path] != wanted) {
                d.error("package.hash", if (actual[path] == null) "'$path' is missing from the package" else "'$path' was changed after the package was made", source, listed.keyOffsetAt(i))
                ok = false
            }
        }
        for (path in actual.keys) {
            if (!listed.has(path)) {
                d.error("package.hash", "The manifest does not list '$path'", null)
                ok = false
            }
        }
        return ok
    }

    /**
     * Writes a package. Files are stored without compression: what is large in a theme, images and fonts, hardly
     * shrinks, and equal content always gives equal bytes. The hashes are written into the manifest; [hashed] is
     * false only for what travels inside an app, whose own signature covers it.
     */
    fun write(files: ThemeFiles, hashed: Boolean = true): ByteArray {
        val plain = files.text("manifest.json") ?: "{}"
        val manifest = if (hashed) withHashes(plain, hashes(files)) else plain
        val out = Buffer()
        val directory = Buffer()
        val paths = ArrayList<String>()
        paths.add("manifest.json")
        for (p in files.paths()) if (p != "manifest.json") paths.add(p)
        for (path in paths) {
            val data = if (path == "manifest.json") manifest.encodeToByteArray() else files.raw(path)!!
            val name = path.encodeToByteArray()
            val crc = Crc32.of(data)
            val at = out.size
            out.u32(0x04034b50)
            common(out, crc, data.size, name.size)
            out.bytes(name)
            out.bytes(data)
            directory.u32(0x02014b50)
            directory.u16(20)
            common(directory, crc, data.size, name.size)
            directory.u16(0)
            directory.u16(0)
            directory.u16(0)
            directory.u32(0)
            directory.u32(at)
            directory.bytes(name)
        }
        val start = out.size
        val size = directory.size
        out.bytes(directory.done())
        out.u32(0x06054b50)
        out.u16(0)
        out.u16(0)
        out.u16(paths.size)
        out.u16(paths.size)
        out.u32(size)
        out.u32(start)
        out.u16(0)
        return out.done()
    }

    private fun common(b: Buffer, crc: Int, size: Int, nameSize: Int) {
        b.u16(20)
        b.u16(0x0800) // names are UTF-8
        b.u16(0) // stored
        b.u16(0) // 00:00
        b.u16(0x21) // 1 January 1980: a fixed date, so that equal themes give equal files
        b.u32(crc)
        b.u32(size)
        b.u32(size)
        b.u16(nameSize)
        b.u16(0)
    }

    /** Replaces or adds the manifest's `files`, leaving the rest of its text as the author wrote it. */
    private fun withHashes(manifest: String, hashes: Map<String, String>): String {
        val source = SourceFile("manifest.json", manifest)
        val root = JsonReader.parse(source, Diagnostics()) as? JsonObject ?: return manifest
        val sb = StringBuilder("{")
        for ((path, hash) in hashes) {
            if (sb.length > 1) sb.append(',')
            sb.append("\n    \"").append(path).append("\": \"").append(hash).append('"')
        }
        sb.append("\n  }")
        val old = root["files"]
        if (old is JsonObject) {
            val end = closing(manifest, old.offset)
            return manifest.substring(0, old.offset) + sb + manifest.substring(end + 1)
        }
        val end = manifest.lastIndexOf('}')
        var last = end - 1
        while (last > 0 && manifest[last].isWhitespace()) last--
        return manifest.substring(0, last + 1) + (if (root.size > 0) "," else "") + "\n  \"files\": " + sb + "\n}\n"
    }

    /** The position of the brace that closes the object starting at [open]. The text is known to be valid JSON. */
    private fun closing(s: String, open: Int): Int {
        var depth = 0
        var inText = false
        var i = open
        while (i < s.length) {
            val c = s[i]
            if (inText) {
                if (c == '\\') i++ else if (c == '"') inText = false
            } else if (c == '"') {
                inText = true
            } else if (c == '{') {
                depth++
            } else if (c == '}' && --depth == 0) {
                return i
            }
            i++
        }
        return s.length - 1
    }

    /** The end record stands in the last 22 bytes, or further up if the file has a comment. */
    private fun findEnd(b: ByteArray): Int {
        var p = b.size - 22
        val lowest = maxOf(0, b.size - 22 - 65535)
        while (p >= lowest) {
            if (u32(b, p) == 0x06054b50) return p
            p--
        }
        return -1
    }

    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)

    private fun u32(b: ByteArray, i: Int) = u16(b, i) or (u16(b, i + 2) shl 16)

    private class Buffer {
        private var data = ByteArray(4096)
        var size = 0
            private set

        private fun room(n: Int) {
            if (size + n > data.size) data = data.copyOf(maxOf(size + n, data.size * 2))
        }

        fun u16(v: Int) {
            room(2)
            data[size++] = v.toByte()
            data[size++] = (v ushr 8).toByte()
        }

        fun u32(v: Int) {
            u16(v)
            u16(v ushr 16)
        }

        fun bytes(b: ByteArray) {
            room(b.size)
            b.copyInto(data, size)
            size += b.size
        }

        fun done(): ByteArray = data.copyOf(size)
    }
}
