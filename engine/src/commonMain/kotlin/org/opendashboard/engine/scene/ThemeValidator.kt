package org.opendashboard.engine.scene

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.Src
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader
import org.opendashboard.engine.theme.TokenTable

/** What a theme uses, found by building all of it. What the manifest claims plays no part in it. */
class ThemeUse internal constructor(
    /** Data keys the theme reads. */
    val keys: Set<String>,
    /** Classes of actions the theme can trigger: navigation, launch, media, appearance, system, control. */
    val actionClasses: Set<String>,
    /** Places for apps, as in `app('home.shortcut.1')`. */
    val appSlots: Set<String>,
    /** On every screen class, the list of all apps can be reached from the start page. */
    val reachesApps: Boolean,
    /** On every screen class, the launcher's settings can be reached from the start page. */
    val reachesSettings: Boolean,
)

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

    fun validate(theme: Theme, diagnostics: Diagnostics): ThemeUse {
        val tokens = TokenTable(theme)
        val keys = LinkedHashSet<String>()
        val classes = LinkedHashSet<String>()
        val slots = LinkedHashSet<String>()
        var reachesApps = theme.screens.isNotEmpty()
        var reachesSettings = theme.screens.isNotEmpty()
        for (screen in theme.screens) {
            val owner = HashMap<String, String>()
            val actions = HashMap<String, List<ActionDef>>()
            for (page in theme.pages) {
                val compiler = SceneCompiler(theme, tokens, screen.id, diagnostics, DataStore())
                compiler.compile(page.id)
                keys.addAll(compiler.usedKeys)
                slots.addAll(compiler.appSlots)
                for (a in compiler.usedActions) classes.add(classOf(a.name))
                actions[page.id] = compiler.usedActions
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
            val reached = reachable(theme, actions)
            if (reached.none { it.name == "apps.openDrawer" }) reachesApps = false
            if (reached.none { it.name == "system.open" && (it.args["target"] ?: "menu") in SETTINGS }) reachesSettings = false
        }
        val declared = theme.declaredActions
        if (declared != null) {
            for (c in classes) {
                if (c !in declared) diagnostics.error("manifest.actions", "The theme uses actions of the class '$c', which its manifest does not list under 'uses'", null)
            }
        }
        return ThemeUse(keys, classes, slots, reachesApps, reachesSettings)
    }

    /** The actions of every page one can get to from the start page, by a button or by a swipe that is always possible. */
    private fun reachable(theme: Theme, actions: Map<String, List<ActionDef>>): List<ActionDef> {
        val stops = theme.pagerStops
        val seen = LinkedHashSet<String>()
        val open = ArrayList<String>()
        val out = ArrayList<ActionDef>()
        open.add(theme.startPage)
        var i = 0
        while (i < open.size) {
            val page = open[i++]
            if (!seen.add(page)) continue
            if (stops.any { it.page == page }) for (s in stops) if (s.condition == null) open.add(s.page)
            for (a in actions[page] ?: continue) {
                out.add(a)
                val target = a.args["page"]
                if (a.name == "nav.open" && target is String) open.add(target)
            }
        }
        return out
    }

    private val SETTINGS = setOf<Any>("menu", "settings")

    private fun classOf(action: String): String = when {
        action.startsWith("nav.") || action.startsWith("state.") -> "navigation"
        action.startsWith("app") -> "launch"
        action.startsWith("media.") -> "media"
        action.startsWith("theme.") -> "appearance"
        action == "command" -> "control"
        else -> "system"
    }
}
