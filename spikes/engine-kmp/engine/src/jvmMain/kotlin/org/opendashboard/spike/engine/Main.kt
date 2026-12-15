package org.opendashboard.spike.engine

import java.io.File

/**
 * Desktop entry point.
 *   <fixtures dir> gen       writes F500.json and F2000.json
 *   <fixtures dir> textcard  writes textcard.json from the fonts next to the fixtures (spike 0.3)
 *   <fixtures dir> scene     writes the scene for the rendering test app (spike 0.4)
 *   <fixtures dir> all    hashes and timings
 *   <fixtures dir> hash   hashes only
 */
fun main(args: Array<String>) {
    val dir = File(args[0])
    when (args.getOrElse(1) { "all" }) {
        "gen" -> {
            File(dir, "F500.json").writeText(FixtureGen(seed = 500, total = 500, layers = 6, texts = 100).generate())
            File(dir, "F2000.json").writeText(FixtureGen(seed = 2000, total = 2000, layers = 8, texts = 400).generate())
            println("fixtures written to $dir")
        }

        "textcard" -> {
            val fonts = File(dir.parentFile, "fonts")
            val extraLight = File(fonts, "Outfit-ExtraLight.ttf").readBytes()
            val json = textCardJson(extraLight, File(fonts, "Outfit-Regular.ttf").readBytes(), File(fonts, "Outfit-Medium.ttf").readBytes())
            File(dir, "textcard.json").writeText(json)
            println("textcard.json: ${json.length} characters")
            for (mode in listOf("normal", "cell", "tnum")) {
                println("clock jitter, digits '$mode': ${clockJitter(extraLight, mode)} of 1440 minutes differ from 00:00")
            }
            for (name in fonts.list()!!.sorted()) {
                if (name.endsWith(".ttf") || name.endsWith(".otf")) println("$name: ${describeFont(File(fonts, name).readBytes())}")
            }
        }

        "scene" -> {
            val fonts = File(dir.parentFile, "fonts")
            val gen = SceneGen(File(fonts, "Outfit-ExtraLight.ttf").readBytes(), File(fonts, "Outfit-Regular.ttf").readBytes(), File(fonts, "Outfit-Medium.ttf").readBytes())
            val json = gen.generate()
            val out = File(dir.parentFile.parentFile, "render-android/src/main/assets/scene.json")
            out.parentFile.mkdirs()
            out.writeText(json)
            println("scene.json: ${json.length} characters; ${gen.texts} texts, ${gen.shapes} rectangles and lines, ${gen.icons} icons")
        }

        "hash" -> for (name in listOf("F20", "F500", "F2000")) {
            println("hash.$name: ${Bench.conformanceHash(File(dir, "$name.json").readText())}")
        }

        else -> {
            val fixtures = LinkedHashMap<String, String>()
            for (name in listOf("F20", "F500", "F2000")) fixtures[name] = File(dir, "$name.json").readText()
            println("platform: JVM ${System.getProperty("java.version")} ${System.getProperty("os.arch")}")
            Bench.run(fixtures, quick = false) { println(it) }
        }
    }
}
