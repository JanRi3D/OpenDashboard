package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.FormatSettings
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.TokenTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pictures, levels, lists, scrolling, typing, transforms and motion. */
class NodeTypesTest {
    private val tick = """<svg viewBox="0 0 24 24"><path d="M4 12l6 6L20 6" fill="none" stroke="#000" stroke-width="2" stroke-linecap="round"/></svg>"""

    private fun page(children: String, more: String = "") = TestTheme("""{"type":"frame","id":"root",$more"children":[$children]}""")

    private fun ops(s: Scene, layer: String): List<String> = OpReader(s.update().layers.first { it.id == layer }).all()

    private class Host : ActionHost {
        val done = ArrayList<String>()

        override fun perform(action: Action) {
            val args = listOf("page", "slot", "package", "key", "state", "target").mapNotNull { k -> action.text(k)?.let { "$k=$it" } }
            done.add((listOf(action.name) + args).joinToString(" "))
        }
    }

    private fun apps(vararg names: String) = ItemList(names.mapIndexed { i, n -> Item(mapOf("label" to n, "package" to "org.$n", "icon" to ImageValue(i + 1, 96, 96))) })

    @Test
    fun iconsTakeTheirColourFromTheNode() {
        val t = page("""{"type":"icon","id":"i","icon":"assets/tick.svg","size":48,"color":"${'$'}color.warn","box":{"left":10,"top":20}}""")
        t.files.putText("assets/tick.svg", tick)
        val s = t.scene()
        assertEquals("10 20 48 48", s.boxOf("i"))
        assertEquals(listOf("stroke-path 0 at 10 20 x2 x2 w 4 cap 1 join 0 #FFFF0000"), ops(s, "i"))
    }

    @Test
    fun anUnknownPictureIsAFault() {
        assertEquals(listOf("asset.unknown"), page("""{"type":"icon","id":"i","icon":"assets/nope.svg"}""").codes())
        assertEquals(listOf("asset.unknown"), page("""{"type":"icon","id":"i","icon":"{{ state.open ? 'assets/nope.svg' : 'assets/tick.svg' }}"}""").also { it.files.putText("assets/tick.svg", tick) }.codes())
    }

    @Test
    fun imagesFromDataCoverTheirBox() {
        val t = page("""{"type":"image","id":"art","src":"{{ media.albumArt }}","radius":10,"box":{"left":0,"top":0,"width":100,"height":100}}""")
        val s = t.scene()
        assertEquals(emptyList(), ops(s, "art"))
        t.data.setImage("media.albumArt", ImageValue(7, 400, 200))
        assertEquals(listOf("image 1:7 -50 0 200 100 in 0 0 100 100 r 10 10 10 10 a 255"), ops(s, "art"))
    }

    @Test
    fun gaugesDrawTheirTrackAndTheirLevel() {
        val t = page("""{"type":"gauge","id":"g","value":"{{ n.x }}","track":"#000000","fill":"#FFFFFF","thickness":10,"startAngle":-90,"endAngle":90,"box":{"left":0,"top":0,"width":100,"height":100}}""")
        t.data.setNumber("n.x", 0.5)
        assertEquals(listOf("arc 5 5 90 90 from -90 by 180 w 10 cap 0 #FF000000", "arc 5 5 90 90 from -90 by 90 w 10 cap 0 #FFFFFFFF"), ops(t.scene(), "g"))
    }

    @Test
    fun gradientsShadowsAndTransforms() {
        val t = page(
            """{"type":"frame","id":"a","box":{"left":0,"top":0,"width":100,"height":50},"rotate":90,"scale":0.5,"translate":[4,8],
            "shadow":{"y":2,"blur":8,"color":"#00000080"},
            "fill":{"gradient":"linear","from":[0,0],"to":[1,0],"stops":[{"color":"#000000"},{"color":"${'$'}color.ink"}]}}""",
        )
        assertEquals(
            listOf(
                "push 4 8 x0.5 turn 90 about 50 25",
                "shadow 0 2 100 50 r 0 0 0 0 blur 8 #80000000",
                "gradient 0 0 0 100 0 | 0 #FF000000 | 1 #FF112233",
                "rect 0 0 100 50 #FFFFFFFF",
                "pop",
            ),
            ops(t.scene(), "a"),
        )
    }

    @Test
    fun listsShowOneCopyPerItem() {
        val t = page(
            """{"type":"repeat","id":"list","source":"apps.all","as":"app","where":"contains(app.label, state.search)","layout":{"type":"grid","columns":2,"gap":10},
            "box":{"left":0,"top":0,"width":210},
            "template":{"type":"frame","id":"tile","box":{"height":40},"on":{"tap":[{"do":"app.launch","package":"{{ app.package }}"}]},
              "children":[{"type":"icon","id":"icon","icon":"{{ app.icon }}","size":32}]}}""",
        )
        val s = t.scene()
        assertEquals("0 0 210 0", s.boxOf("list"))
        t.data.setList("apps.all", apps("Maps", "Music", "Phone"))
        s.update()
        assertEquals("0 0 210 90", s.boxOf("list"))
        assertEquals("110 0 100 40", s.boxOf("list/1/tile"))
        assertEquals("0 50 100 40", s.boxOf("list/2/tile"))
        val host = Host()
        s.tap(s.hitTest(120.0, 10.0)!!, host)
        assertEquals(listOf("app.launch package=org.Music"), host.done)

        // The filter moves the remaining items up, and the copies are used again for other items.
        t.state.setText("search", "MU")
        s.update()
        assertEquals("0 0 210 40", s.boxOf("list"))
        s.tap(s.hitTest(10.0, 10.0)!!, host)
        assertEquals("app.launch package=org.Music", host.done.last())
        assertNull(s.hitTest(120.0, 10.0))
        assertEquals(listOf("image 1:2 0 0 32 32 in 0 0 32 32 r 0 0 0 0 a 255"), ops(s, "list"))
    }

    @Test
    fun listsInsideListsAndComponentsKeepTheirItemsApart() {
        val t = page(
            """{"type":"repeat","id":"groups","source":"g.all","as":"group","layout":"column","template":
              {"type":"repeat","id":"members","source":"group.members","as":"item","layout":"row","template":
                {"type":"use","id":"u","component":"chip","props":{"label":"{{ group.name }}{{ item.name }}","tap":{"do":"command","key":"{{ item.name }}"}}}}}""",
        )
        t.component("chip", """{"params":{"label":{"type":"text"},"tap":{"type":"action"}},"root":{"type":"text","id":"t","style":"${'$'}type.body","text":"{{ props.label }}","on":{"tap":"{{ props.tap }}"}}}""")
        fun group(name: String, vararg members: String) = Item(mapOf("name" to name, "members" to ItemList(members.map { Item(mapOf("name" to it)) })))
        t.data.setList("g.all", ItemList(listOf(group("A", "x", "y"), group("B", "z"))))
        val s = t.scene()
        assertEquals(listOf("Ax", "Ay", "Bz"), listOf("groups/0/members/0/u/t", "groups/0/members/1/u/t", "groups/1/members/0/u/t").map { s.find(it)!!.text })
        val host = Host()
        s.tap(s.find("groups/0/members/1/u/t")!!, host)
        assertEquals(listOf("command key=y"), host.done)
    }

    @Test
    fun scrollRegionsMoveTheirContent() {
        val t = page(
            """{"type":"scroll","id":"s","box":{"left":0,"top":0,"width":200,"height":100},"layout":"column","children":[
            {"type":"shape","id":"one","fill":"#FF0000","box":{"height":80}},{"type":"shape","id":"two","fill":"#00FF00","box":{"height":300}}]}""",
        )
        val s = t.scene()
        val region = s.scrollTarget(50.0, 50.0, sideways = false)
        assertNotNull(region)
        assertNull(s.scrollTarget(50.0, 50.0, sideways = true))
        assertEquals(280.0, region.scrollRange)
        assertTrue(s.scrollTo(region, 1000.0))
        s.update()
        assertEquals("0 -200 200 300", s.boxOf("two"))
        // The first shape is far outside and is not drawn.
        assertEquals(listOf("clip 0 0 200 100 r 0 0 0 0", "rect 0 -200 200 300 #FF00FF00", "end"), ops(s, "s"))
        assertFalse(s.scrollTo(region, 2000.0))
    }

    @Test
    fun inputsShowTheStateOrThePlaceholder() {
        val t = page("""{"type":"input","id":"in","value":"state.search","placeholder":"Find","style":"${'$'}type.body","box":{"left":0,"top":0,"width":500}}""")
        val s = t.scene()
        assertEquals("Find", s.find("in")!!.text)
        val host = Host()
        s.tap(s.hitTest(5.0, 5.0)!!, host)
        assertEquals(listOf("input.edit state=search"), host.done)
        t.state.setText("search", "Maps")
        s.update()
        assertEquals("Maps", s.find("in")!!.text)
        assertEquals(listOf("input.state"), page("""{"type":"input","id":"in","value":"state.tab","style":"${'$'}type.body"}""").codes())
    }

    @Test
    fun appsInPlaces() {
        val t = page("""{"type":"use","id":"u","component":"shortcut","props":{"place":"home.1"}}""")
        t.component(
            "shortcut",
            """{"params":{"place":{"type":"text"}},"root":{"type":"text","id":"t","style":"${'$'}type.body","text":"{{ app(props.place).label }}","fallback":"Empty",
            "on":{"tap":[{"do":"app.launch","slot":"{{ props.place }}"}]}}}""",
        )
        val s = t.scene()
        assertEquals("Empty", s.find("u/t")!!.text)
        assertEquals(listOf("slot.home.1"), s.usedKeys)
        t.data.setRecord("slot.home.1", Item(mapOf("label" to "Maps")))
        s.update()
        assertEquals("Maps", s.find("u/t")!!.text)
        val host = Host()
        s.tap(s.find("u/t")!!, host)
        assertEquals(listOf("app.launch slot=home.1"), host.done)
        assertEquals(setOf("home.1"), ThemeValidator.validate(t.theme, Diagnostics()).appSlots)
    }

    @Test
    fun changesTakeTheirTime() {
        val t = page("""{"type":"progress","id":"p","value":"{{ n.x }}","fill":"#FFFFFF","box":{"left":0,"top":0,"width":100,"height":10},"transitions":{"value":{"duration":100,"easing":"linear"}}}""")
        t.data.setNumber("n.x", 0.0)
        val s = t.scene()
        s.update(1000.0)
        assertFalse(s.isMoving)
        t.data.setNumber("n.x", 1.0)
        s.update(1000.0)
        assertTrue(s.isMoving)
        s.update(1050.0)
        assertEquals(0.5, s.find("p")!!.curValue)
        // A new goal half way: from here, not from the start.
        t.data.setNumber("n.x", 0.0)
        s.update(1050.0)
        s.update(1100.0)
        assertEquals(0.25, s.find("p")!!.curValue)
        s.update(1150.0)
        assertEquals(0.0, s.find("p")!!.curValue)
        assertFalse(s.isMoving)
    }

    @Test
    fun nodesAppearOneAfterTheOther() {
        val t = page(
            """{"type":"shape","id":"a","fill":"#FFFFFF","box":{"width":10,"height":10}},{"type":"shape","id":"b","fill":"#FFFFFF","box":{"width":10,"height":10}}""",
            """"enter":{"from":{"opacity":0,"translate":[0,10]},"motion":{"duration":100,"easing":"linear"},"stagger":50},""",
        )
        val s = t.scene()
        s.invalidate()
        s.find("root")!!.children.forEach { it.since = Double.NaN }
        s.update(0.0)
        s.update(50.0)
        assertEquals("0.5 5.0 0.0 10.0", listOf(s.find("a")!!, s.find("b")!!).joinToString(" ") { "${d(it.curOpacity)} ${d(it.curMoveY)}" })
        s.reduceMotion = true
        s.update(100.0)
        assertEquals("0.0 0.0", listOf(s.find("a")!!, s.find("b")!!).joinToString(" ") { d(it.curMoveY) })
        s.update(150.0)
        assertFalse(s.isMoving)
    }

    /** Kotlin/JS writes whole numbers without a fraction. */
    private fun d(v: Double): String = v.toString().let { if ('.' in it) it else "$it.0" }

    @Test
    fun sizesMayComeFromParametersButNotFromData() {
        val t = page("""{"type":"use","id":"u","component":"c","props":{"size":30}}""")
        t.component("c", """{"params":{"size":{"type":"number"}},"root":{"type":"shape","id":"s","box":{"width":"{{ props.size * 2 }}","height":"{{ props.size }}"}}}""")
        assertEquals("0 0 60 30", t.scene().boxOf("u/s"))
        assertEquals(listOf("value.fixed"), page("""{"type":"frame","id":"a","box":{"width":"{{ n.x }}"}}""").codes())
    }

    @Test
    fun actionsAreChecked() {
        fun codes(action: String) = page("""{"type":"frame","id":"a","on":{"tap":[$action]}}""").codes()
        assertEquals(listOf("page.unknown"), codes("""{"do":"nav.open","page":"nope"}"""))
        assertEquals(listOf("action.arguments"), codes("""{"do":"app.launch"}"""))
        assertEquals(listOf("action.arguments"), codes("""{"do":"app.launch","slot":"a","package":"b"}"""))
        assertEquals(listOf("option.unknown"), codes("""{"do":"theme.setOption","option":"a","choice":"b"}"""))
        assertEquals(listOf("property.unknown"), codes("""{"do":"nav.back","page":"main"}"""))
        assertEquals(listOf("action.arguments"), codes("""{"do":"state.toggle","name":"search","value":"x"}"""))
    }

    private fun scene(t: TestTheme, language: String = "en", overlay: Map<String, String> = emptyMap()): Scene {
        t.scene()
        return Scene.build(t.theme, "main", t.theme.matchScreen(1000.0, 500.0)!!, t.data, t.state, TokenTable(t.theme), Formats(FormatSettings(language = language)), t.diagnostics, overlay)!!.also { it.update() }
    }

    @Test
    fun textsAreTranslated() {
        val t = page("""{"type":"text","id":"t","style":"${'$'}type.body","text":"{{ state.tab == 'a' ? 'Left' : 'Right' }}"},{"type":"text","id":"u","style":"${'$'}type.body","text":"Left"}""")
        t.files.putText("strings/de.json", """{"Left":"Links","a":"falsch"}""")
        assertEquals(listOf("Links", "Links"), scene(t, "de").let { listOf(it.find("t")!!.text, it.find("u")!!.text) })
        assertEquals("Left", scene(t, "fr").find("t")!!.text)
        // The names of palettes and modules, which the launcher shows.
        assertEquals(listOf("Links", "Left", "Unknown"), listOf(t.theme.name("Left", "de"), t.theme.name("Left", "fr"), t.theme.name("Unknown", "de")))
    }

    @Test
    fun theUserCanFillSlots() {
        val t = page("""{"type":"slot","id":"place","default":{"type":"text","id":"own","style":"${'$'}type.body","text":"Theme"}}""")
        t.component("mine", """{"kind":"module","root":{"type":"text","id":"t","style":"${'$'}type.body","text":"Mine"}}""")
        assertNotNull(scene(t).find("own"))
        assertEquals("Mine", scene(t, overlay = mapOf("place" to """{"type":"use","id":"m","component":"mine"}""")).find("place/m/t")!!.text)
        assertNull(scene(t, overlay = mapOf("place" to "")).find("own"))
        // A module that does not exist any more: the theme's own content comes back.
        assertNotNull(scene(t, overlay = mapOf("place" to """{"type":"use","id":"m","component":"gone"}""")).find("own"))
        assertFalse(t.diagnostics.hasErrors)
        assertEquals(listOf("overlay.invalid"), t.diagnostics.items.map { it.code })
    }

    @Test
    fun fingersFindSmallTargets() {
        val t = page("""{"type":"shape","id":"dot","box":{"left":100,"top":100,"width":20,"height":20},"on":{"tap":[{"do":"nav.back"}]}}""")
        val s = t.scene()
        assertNull(s.hitTest(90.0, 110.0))
        assertEquals("dot", s.hitTest(90.0, 110.0, 60.0)?.id)
        assertNull(s.hitTest(75.0, 110.0, 60.0))
    }

    @Test
    fun pagesFollowEachOther() {
        val t = TestTheme("""{"type":"shape","id":"root","fill":"#FFFFFF"}""")
        t.files.putText("shell.json", """{"type":"frame","id":"shell","children":[{"type":"pageHost","id":"host","transition":{"kind":"slide","distance":40,"motion":{"duration":100,"easing":"linear"}}}]}""")
        t.files.putText("theme.json", t.files.text("theme.json")!!.replace("\"pages\":", "\"shell\":\"shell.json\",\"pages\":"))
        val s = t.scene()
        s.enterPage(backwards = false)
        s.update(0.0)
        s.update(75.0)
        assertEquals(10.0, s.find("root")!!.curMoveX)
        assertEquals(0.75, s.find("root")!!.curOpacity)
        assertEquals(1.0, s.find("host")!!.curOpacity)
        s.update(100.0)
        assertFalse(s.isMoving)
    }

    private fun pager(pager: String): TestTheme {
        val t = TestTheme("""{"type":"shape","id":"root","fill":"#FFFFFF"}""")
        t.theme("""[{"id":"left","src":"pages/left.json"},{"id":"main","src":"pages/main.json"},{"id":"car","src":"pages/car.json"},{"id":"right","src":"pages/right.json"}],"start":"main","pager":$pager""")
        for (p in listOf("left", "car", "right")) t.files.putText("pages/$p.json", """{"id":"$p","root":{"type":"frame","id":"$p.root"}}""")
        return t
    }

    private val withCar = """["left","main",{"page":"car","when":"available(vehicle.speed)"},"right"]"""

    @Test
    fun aSwipeSkipsPagesWhoseConditionDoesNotHold() {
        val t = pager(withCar)
        val s = t.scene()
        assertEquals(emptyList(), t.findings())
        assertEquals("left", s.neighbour(-1))
        assertEquals("right", s.neighbour(1))
        t.data.setNumber("vehicle.speed", 10.0, Quantity.SPEED)
        assertEquals("car", s.neighbour(1))
        assertTrue("vehicle.speed" in s.usedKeys)
    }

    @Test
    fun aPageFollowsTheFingerAndGoesBack() {
        val s = pager("""["main","right"]""").scene()
        s.update(0.0)
        s.dragPage(-100.0)
        s.update(10.0)
        assertEquals(-100.0, s.find("root")!!.curMoveX)
        // Too short and too slow.
        assertNull(s.endSwipe(-100.0, -50.0))
        s.update(20.0)
        assertEquals(-100.0, s.find("root")!!.curMoveX)
        s.update(400.0)
        assertEquals(0.0, s.find("root")!!.curMoveX)
        assertEquals(1.0, s.find("root")!!.curOpacity)
        assertFalse(s.isMoving)
        // There is nothing on the left, so the page gives way only a little.
        s.dragPage(100.0)
        s.update(410.0)
        assertEquals(20.0, s.find("root")!!.curMoveX)
        assertNull(s.endSwipe(900.0, 5000.0))
    }

    @Test
    fun aSwipeChangesThePageByItsLengthOrItsSpeed() {
        val s = pager("""["left","main","right"]""").scene()
        assertEquals("right", s.endSwipe(-200.0, 0.0))
        assertEquals("left", s.endSwipe(200.0, 0.0))
        assertEquals("right", s.endSwipe(-30.0, -900.0))
        // The finger was moving back when it left the screen.
        assertNull(s.endSwipe(-200.0, 900.0))
        s.enterFromSide(1)
        s.update(1000.0)
        assertEquals(150.0, s.find("root")!!.curMoveX)
        assertEquals(0.0, s.find("root")!!.curOpacity)
        s.update(1300.0)
        assertEquals(0.0, s.find("root")!!.curMoveX)
        assertEquals(1.0, s.find("root")!!.curOpacity)
    }

    @Test
    fun withoutAPagerNothingCanBeSwiped() {
        val s = TestTheme("""{"type":"frame","id":"root"}""").scene()
        assertFalse(s.canSwipe)
        assertNull(s.endSwipe(-900.0, -5000.0))
    }

    @Test
    fun faultsInAPager() {
        assertEquals(listOf("page.unknown", "pager.duplicate"), pager("""["main","gone","main"]""").codes())
        assertEquals(listOf("pager.single"), pager("""["main"]""").codes())
        assertEquals(1, pager("""["main",{"page":"car","when":"1 +"}]""").codes().size)
    }

    @Test
    fun enterInATextFieldCanDoSomething() {
        val t = TestTheme("""{"type":"frame","id":"root","children":[{"type":"input","id":"in","value":"state.search","style":"${'$'}type.body","on":{"submit":[{"do":"command","key":"find","value":"{{ state.search }}"}]}}]}""")
        val s = t.scene()
        t.state.setText("search", "Berlin")
        val sent = ArrayList<Action>()
        val host = object : ActionHost {
            override fun perform(action: Action) {
                sent.add(action)
            }
        }
        assertTrue(s.submit(s.find("in")!!, host))
        assertEquals("Berlin", sent.single().text("value"))
        assertEquals(1, TestTheme("""{"type":"frame","id":"root","on":{"submit":[]}}""").codes().size)
    }
}
