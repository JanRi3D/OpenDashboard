package org.opendashboard.engine.model

/** How much a finding matters to whether a theme can be used. */
enum class Severity {
    /** The theme is refused. */
    ERROR,

    /** The theme works; the author should look at this. */
    WARNING,

    /** The theme works on this device with something missing, for example a data key no provider offers. */
    DEGRADATION,
}

/**
 * One finding about a theme, with the place it refers to.
 *
 * [code] is a stable identifier such as `json.syntax`. Tools and tests match on it; [message] is for people
 * and may be reworded. [line] and [column] start at 1 and are 0 when the finding has no place in a file.
 */
class Diagnostic(
    val severity: Severity,
    val code: String,
    val message: String,
    val file: String,
    val offset: Int,
    val line: Int,
    val column: Int,
) {
    override fun toString(): String {
        val place = when {
            file.isEmpty() -> ""
            line == 0 -> "$file: "
            else -> "$file:$line:$column: "
        }
        return "$place${severity.name.lowercase()} [$code] $message"
    }
}

/**
 * Collects findings. The list is bounded, so a hostile or badly broken theme cannot fill memory with messages:
 * after [limit] findings only the counters keep counting.
 */
class Diagnostics(private val limit: Int = 200) {
    private val list = ArrayList<Diagnostic>()

    var errorCount: Int = 0
        private set

    /** Findings that were counted but not kept because the list was full. */
    var dropped: Int = 0
        private set

    val items: List<Diagnostic> get() = list

    val hasErrors: Boolean get() = errorCount > 0

    private val seen = HashSet<String>()

    /**
     * Adds a finding. The same finding at the same place is kept once: a theme is checked for every screen
     * class and every page, and what they share would otherwise be reported once for each.
     */
    fun add(diagnostic: Diagnostic) {
        if (diagnostic.offset >= 0 && list.size < limit) {
            if (!seen.add(diagnostic.code + "\n" + diagnostic.file + "\n" + diagnostic.offset + "\n" + diagnostic.message)) return
        }
        if (diagnostic.severity == Severity.ERROR) errorCount++
        if (list.size < limit) list.add(diagnostic) else dropped++
    }

    fun report(severity: Severity, code: String, message: String, source: SourceFile?, offset: Int = -1) {
        if (source == null) {
            add(Diagnostic(severity, code, message, "", -1, 0, 0))
        } else if (offset < 0) {
            add(Diagnostic(severity, code, message, source.path, -1, 0, 0))
        } else {
            add(Diagnostic(severity, code, message, source.path, offset, source.lineOf(offset), source.columnOf(offset)))
        }
    }

    fun error(code: String, message: String, source: SourceFile?, offset: Int = -1) =
        report(Severity.ERROR, code, message, source, offset)

    fun warning(code: String, message: String, source: SourceFile?, offset: Int = -1) =
        report(Severity.WARNING, code, message, source, offset)
}

/**
 * The text of one file of a package, with its path inside the package.
 * Turns character offsets into line and column numbers for messages.
 */
class SourceFile(val path: String, val text: String) {
    private var lineStarts: IntArray? = null

    private fun starts(): IntArray {
        lineStarts?.let { return it }
        var count = 1
        for (c in text) if (c == '\n') count++
        val result = IntArray(count)
        var n = 1
        for (i in text.indices) if (text[i] == '\n') result[n++] = i + 1
        lineStarts = result
        return result
    }

    /** Line of the character at [offset], starting at 1. */
    fun lineOf(offset: Int): Int {
        val s = starts()
        var lo = 0
        var hi = s.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (s[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo + 1
    }

    /** Column of the character at [offset], starting at 1, counted in characters. */
    fun columnOf(offset: Int): Int = offset - starts()[lineOf(offset) - 1] + 1
}
