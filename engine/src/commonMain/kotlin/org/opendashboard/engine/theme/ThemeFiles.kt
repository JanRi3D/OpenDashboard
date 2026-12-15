package org.opendashboard.engine.theme

/**
 * The files of an opened theme package, by their path inside the package (`pages/home.json`).
 * Paths use forward slashes. Whoever opens the container fills this table; the engine reads from it
 * and never touches a file system itself.
 */
class ThemeFiles {
    private val texts = HashMap<String, String>()
    private val binaries = HashMap<String, ByteArray>()

    fun putText(path: String, text: String) {
        texts[path] = text
    }

    fun putBytes(path: String, bytes: ByteArray) {
        binaries[path] = bytes
    }

    fun text(path: String): String? = texts[path]

    fun bytes(path: String): ByteArray? = binaries[path]

    /** Paths of the text files that start with [prefix], sorted. */
    fun textPaths(prefix: String): List<String> = texts.keys.filter { it.startsWith(prefix) }.sorted()
}
