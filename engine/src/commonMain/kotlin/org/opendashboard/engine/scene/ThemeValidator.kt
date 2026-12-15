package org.opendashboard.engine.scene

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.Src
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader
import org.opendashboard.engine.theme.TokenTable

/**
 * Checks a whole theme: the files [ThemeReader] reads, every page on every screen class, and every component
 * on its own. The Studio runs it while the author works, the launcher before it accepts a theme.
 *
 * It finds faults by building what the launcher would build, so "valid" means "this engine can show it".
 */
object ThemeValidator {
    /** Returns the theme if it may be used. Otherwise [diagnostics] says why not. */
    fun load(files: ThemeFiles, diagnostics: Diagnostics): Theme? {
        val theme = ThemeReader.read(files, diagnostics) ?: return null
        validate(theme, diagnostics)
        return if (diagnostics.hasErrors) null else theme
    }

    fun validate(theme: Theme, diagnostics: Diagnostics) {
        val tokens = TokenTable(theme)
        for (screen in theme.screens) {
            val owner = HashMap<String, String>()
            for (page in theme.pages) {
                val compiler = SceneCompiler(theme, tokens, screen.id, diagnostics, DataStore())
                compiler.compile(page.id)
                val src: Src = compiler.pageSrc ?: continue
                for ((id, offset) in compiler.pageIds) {
                    val other = owner[id]
                    if (other == null) {
                        owner[id] = page.id
                    } else {
                        src.errorAt("id.duplicate", "The id '$id' is also used on the page '$other'; ids are unique in the whole theme", offset)
                    }
                }
            }
            for (component in theme.componentMap.values) {
                SceneCompiler(theme, tokens, screen.id, diagnostics, DataStore()).compileAlone(component)
            }
        }
    }
}
