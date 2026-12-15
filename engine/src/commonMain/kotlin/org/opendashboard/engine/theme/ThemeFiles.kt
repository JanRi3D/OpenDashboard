package org.opendashboard.engine.theme

/**
 * The files of an opened theme package, by their path inside the package (`pages/home.json`).
 * Paths use forward slashes. Whoever opens the container fills this table
 * ([org.opendashboard.engine.pack.ThemePackage] does it for `.odtheme` files); the engine reads from it
 * and never touches a file system itself.
 */
class ThemeFiles {
    private val texts = HashMap<String, String>()
    private val binaries = HashMap<String, ByteArray>()

    fun putText(path: String, text: String) {
        binaries.remove(path)
        texts[path] = text
    }

    fun putBytes(path: String, bytes: ByteArray) {
        texts.remove(path)
        binaries[path] = bytes
    }

    fun remove(path: String) {
        texts.remove(path)
        binaries.remove(path)
    }

    fun text(path: String): String? = texts[path]

    fun bytes(path: String): ByteArray? = binaries[path]

    /** The file's content as bytes, whatever kind it is. */
    fun raw(path: String): ByteArray? = binaries[path] ?: texts[path]?.encodeToByteArray()

    /** Paths of the text files that start with [prefix], sorted. */
    fun textPaths(prefix: String): List<String> = texts.keys.filter { it.startsWith(prefix) }.sorted()

    /** Paths of the binary files that start with [prefix], sorted. */
    fun binaryPaths(prefix: String): List<String> = binaries.keys.filter { it.startsWith(prefix) }.sorted()

    /** All paths, sorted. */
    fun paths(): List<String> = (texts.keys + binaries.keys).sorted()
}
