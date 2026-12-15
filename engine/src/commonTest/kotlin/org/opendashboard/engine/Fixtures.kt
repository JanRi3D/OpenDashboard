package org.opendashboard.engine

import org.opendashboard.engine.theme.ThemeFiles

/** Reads a file below `spec/fixtures`, the same files on every target the tests run on. */
expect fun readFixture(path: String): ByteArray

/** The theme in `spec/fixtures/themes/minimal-black`. Its fonts are the ones in `spec/fixtures/fonts`. */
fun minimalBlack(): ThemeFiles {
    val files = ThemeFiles()
    val texts = listOf(
        "manifest.json", "theme.json", "shell.json", "pages/home.json", "pages/vehicle.json",
        "components/dock.json", "components/reading.json", "components/shortcut.json",
    )
    for (path in texts) files.putText(path, readFixture("themes/minimal-black/$path").decodeToString())
    for (name in listOf("Outfit-ExtraLight.ttf", "Outfit-Regular.ttf", "Outfit-Medium.ttf")) {
        files.putBytes("assets/fonts/$name", readFixture("fonts/$name"))
    }
    return files
}
