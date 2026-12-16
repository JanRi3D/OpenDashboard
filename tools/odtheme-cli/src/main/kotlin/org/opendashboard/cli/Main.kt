package org.opendashboard.cli

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.pack.PersonalPart
import org.opendashboard.engine.pack.ThemePackage
import org.opendashboard.engine.scene.ThemeValidator
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader
import java.io.File
import kotlin.system.exitProcess

private const val USAGE = """odtheme: tools for OpenDashboard themes

  odtheme check <theme>           checks a theme folder or .odtheme file
  odtheme pack <folder> <file>    checks a theme folder and writes it as an .odtheme file
  odtheme unpack <file> <folder>  writes the files of an .odtheme file into a new folder
  odtheme info <theme>            says what a theme contains and uses
  odtheme bundle <folder> <name>=<theme> ...
                                  checks themes that an app brings along and writes them for it: what they have
                                  in common goes into the file 'shared', so that it is there only once"""

fun main(args: Array<String>) {
    val ok = when {
        args.size == 2 && args[0] == "check" -> load(File(args[1])) != null
        args.size == 3 && args[0] == "pack" -> pack(File(args[1]), File(args[2]))
        args.size == 3 && args[0] == "unpack" -> unpack(File(args[1]), File(args[2]))
        args.size == 2 && args[0] == "info" -> info(File(args[1]))
        args.size > 2 && args[0] == "bundle" -> bundle(File(args[1]), args.drop(2).associate { it.substringBefore('=') to File(it.substringAfter('=')) })
        else -> {
            println(USAGE)
            false
        }
    }
    if (!ok) exitProcess(1)
}

private fun read(source: File, d: Diagnostics): ThemeFiles? {
    if (source.isFile) return ThemePackage.open(source.readBytes(), d)
    if (!source.isDirectory) {
        d.error("file.missing", "There is no theme at '$source'", null)
        return null
    }
    val files = ThemeFiles()
    for (f in source.walkTopDown().filter { it.isFile }.sortedBy { it.path }) {
        val path = f.relativeTo(source).invariantSeparatorsPath
        if (path.split('/').any { it.startsWith(".") }) continue
        if (!ThemePackage.isSafePath(path)) {
            d.error("package.path", "'$path' is not allowed as a path in a theme", null)
            continue
        }
        ThemePackage.add(files, path, f.readBytes())?.let { d.error("package.content", it, null) }
    }
    return files
}

/** Reads and checks a theme and prints what was found. */
private fun load(source: File): ThemeFiles? {
    val d = Diagnostics()
    val files = read(source, d)
    if (files != null && !d.hasErrors) ThemeValidator.load(files, d)
    for (item in d.items) System.err.println(item)
    if (d.hasErrors) {
        System.err.println("$source: ${d.errorCount} error(s); the launcher would refuse this theme")
        return null
    }
    println("$source: ok")
    return files
}

private fun pack(folder: File, target: File): Boolean {
    val files = load(folder) ?: return false
    val bytes = ThemePackage.write(files)
    if (bytes.size > ThemePackage.MAX_PACKAGE) {
        System.err.println("The package would be larger than ${ThemePackage.MAX_PACKAGE / 1024 / 1024} MB")
        return false
    }
    target.absoluteFile.parentFile.mkdirs()
    target.writeBytes(bytes)
    println("$target: ${files.paths().size} files, ${(bytes.size + 1023) / 1024} KB")
    return true
}

/** None of the files is a whole theme; the launcher puts them together again (its ThemeStore). */
private fun bundle(folder: File, sources: Map<String, File>): Boolean {
    val themes = sources.mapValues { load(it.value) ?: return false }
    val one = themes.values.first()
    val common = one.paths().filter { p -> p != "manifest.json" && themes.values.all { it.raw(p)?.contentEquals(one.raw(p)) ?: false } }
    val shared = ThemeFiles()
    for (p in common) ThemePackage.add(shared, p, one.raw(p)!!)
    for (theme in themes.values) common.forEach(theme::remove)
    folder.mkdirs()
    for ((name, files) in themes + ("shared" to shared)) {
        val bytes = ThemePackage.write(files, hashed = false)
        File(folder, name).writeBytes(bytes)
        println("$name: ${files.paths().size} files, ${(bytes.size + 1023) / 1024} KB")
    }
    return true
}

private fun unpack(source: File, folder: File): Boolean {
    if (folder.exists()) {
        System.err.println("'$folder' exists already")
        return false
    }
    val d = Diagnostics()
    val files = ThemePackage.open(source.readBytes(), d)
    for (item in d.items) System.err.println(item)
    if (files == null) return false
    for (path in files.paths()) {
        val f = File(folder, path)
        f.parentFile.mkdirs()
        f.writeBytes(files.raw(path)!!)
    }
    println("$folder: ${files.paths().size} files")
    return true
}

private fun info(source: File): Boolean {
    val d = Diagnostics()
    val files = read(source, d)
    val theme = files?.let { ThemeReader.read(it, d) }
    val use = theme?.let { ThemeValidator.validate(it, d) }
    for (item in d.items) System.err.println(item)
    if (theme == null || use == null) return false
    println("${theme.name} ${theme.version} (${theme.id})")
    println("screens:  " + theme.screens.joinToString { "${it.id} ${it.referenceWidth.toInt()}x${it.referenceHeight.toInt()}" })
    println("pages:    " + theme.pages.joinToString { it.id })
    println("palettes: " + theme.palettes.joinToString { it.id })
    println("options:  " + theme.options.joinToString { o -> o.id + " (" + o.choices.joinToString { it.id } + ")" })
    println("modules:  " + theme.components.filter { it.isModule }.joinToString { it.name })
    println("can:      " + use.actionClasses.joinToString())
    println("reads:    " + use.keys.joinToString())
    println("apps in:  " + use.appSlots.joinToString())
    val own = PersonalPart.apps(files, Diagnostics())
    if (own.isNotEmpty()) println("personal: " + own.joinToString { "${it.place} = ${it.label}" } + "; export without it before you share the theme")
    println("reaches:  apps ${use.reachesApps}, settings ${use.reachesSettings}")
    return true
}
