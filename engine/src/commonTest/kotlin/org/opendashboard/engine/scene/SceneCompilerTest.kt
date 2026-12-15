package org.opendashboard.engine.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What is said about faulty themes, and where. */
class SceneCompilerTest {
    /** Column at which the page's root node starts in the test theme's file. */
    private val start = """{"id":"main","root":""".length + 1

    private fun findings(json: String): List<String> = TestTheme(json).findings()

    private fun expect(code: String, json: String) = assertEquals(listOf(code), TestTheme(json).codes(), json)

    private fun frame(more: String) = """{"type":"frame","id":"a",$more}"""

    private fun text(more: String) = """{"type":"text","id":"t","style":"${'$'}type.body",$more}"""

    @Test
    fun pointsAtTheFault() {
        // The position of "true" inside the expression inside the text inside the file.
        val node = text(""""text":"{{ 1 + true }}"""")
        assertEquals(listOf("expr.kind@pages/main.json:1:${start + node.indexOf("true")}"), findings(node))
        val colour = frame(""""fill":"${'$'}color.nope"""")
        assertEquals(listOf("token.unknown@pages/main.json:1:${start + colour.indexOf("\"${'$'}color")}"), findings(colour))
    }

    @Test
    fun namesFaultsOfNodesAndBoxes() {
        expect("property.missing", """{"id":"a"}""")
        expect("property.missing", """{"type":"frame"}""")
        expect("node.type", """{"type":"fram","id":"a"}""")
        expect("node.notImplemented", """{"type":"gauge","id":"a"}""")
        expect("id.invalid", """{"type":"frame","id":"a b"}""")
        expect("id.duplicate", frame(""""children":[{"type":"frame","id":"a"}]"""))
        expect("property.unknown", frame(""""colour":"#000000""""))
        expect("property.notImplemented", frame(""""rotate":10"""))
        expect("box.conflict", frame(""""box":{"left":0,"right":0,"width":5}"""))
        expect("box.conflict", frame(""""box":{"left":0,"centerX":0}"""))
        expect("value.type", frame(""""box":{"width":"wide"}"""))
        expect("value.range", frame(""""box":{"width":-1}"""))
        expect("token.kind", frame(""""box":{"width":"${'$'}color.ink"}"""))
        expect("token.unknown", frame(""""box":{"width":"${'$'}size.nope"}"""))
        expect("box.ignored", frame(""""layout":"row","children":[{"type":"frame","id":"b","box":{"left":4}}]"""))
        expect("screen.unknown", frame(""""variants":{"tiny":{}}"""))
        expect("variant.property", frame(""""variants":{"only":{"children":[]}}"""))
        expect("pageHost.place", """{"type":"pageHost","id":"a"}""")
    }

    @Test
    fun namesFaultsOfLooksRulesAndActions() {
        expect("token.kind", frame(""""fill":"${'$'}size.s""""))
        expect("color.invalid", frame(""""fill":"red""""))
        expect("color.invalid", frame(""""fill":"{{ state.open ? '#FFFFFF' : 'red' }}""""))
        expect("value.range", frame(""""opacity":2"""))
        expect("state.unknown", text(""""text":"{{ state.nope }}""""))
        expect("expr.props", text(""""text":"{{ props.x }}""""))
        expect("style.noFont", """{"type":"text","id":"t","text":"x","style":{"font":"Outfit","weight":700,"size":10}}""")
        expect("rule.property", frame(""""rules":[{"if":"state.open","set":{"padding":4}}]"""))
        expect("action.unknown", frame(""""on":{"tap":[{"do":"shell.exec"}]}"""))
        expect("page.unknown", frame(""""on":{"tap":[{"do":"nav.open","page":"x"}]}"""))
        expect("value.choice", frame(""""on":{"tap":[{"do":"state.set","name":"tab","value":"c"}]}"""))
        expect("state.unknown", frame(""""on":{"tap":[{"do":"state.toggle","name":"nope"}]}"""))
    }

    @Test
    fun aConditionMustBeTrueOrFalse() {
        expect("expr.kind", frame(""""visibleWhen":"1 + 1""""))
        expect("expr.kind", frame(""""visibleWhen":"state.tab""""))
        assertEquals(emptyList(), findings(frame(""""visibleWhen":"state.tab == 'a' && !pressed"""")))
    }

    @Test
    fun listsEveryFaultInOneRun() {
        val page = frame(""""fill":"red","opacity":7,"children":[{"type":"nope","id":"b"},{"type":"text","id":"c"}]""")
        assertEquals(
            listOf("value.range", "color.invalid", "node.type", "property.missing", "property.missing"),
            TestTheme(page).codes(),
        )
    }

    // ---------------------------------------------------------------- components

    private val box = """{"params":{
        "label":{"type":"text"},
        "on":{"type":"condition","optional":true},
        "size":{"type":"number","default":1},
        "tint":{"type":"color","default":"${'$'}color.ink"}},
        "root":{"type":"frame","id":"r","fill":"{{ props.tint }}","opacity":"{{ props.size / 2 }}","visibleWhen":"props.on ?? true",
        "children":[{"type":"text","id":"l","style":"${'$'}type.body","text":"<{{ props.label }}>"}]}}"""

    private fun use(props: String, id: String = "u", name: String = "box") =
        """{"type":"use","id":"$id","component":"$name","props":{$props}}"""

    @Test
    fun fillsInParameters() {
        val first = use(""""label":"{{ round(x.y) }} of 5"""")
        val second = use(""""label":"two","tint":"#00FF00","size":"{{ state.n }}","on":"state.open"""", "v")
        val t = TestTheme(frame(""""children":[$first,$second]""")).component("box", box)
        t.data.setNumber("x.y", 3.2)
        val s = t.scene()
        assertEquals("<3 of 5>", s.find("u/l")!!.text)
        assertEquals(0xFF112233.toInt(), s.find("u/r")!!.curFill)
        assertEquals(0.5, s.find("u/r")!!.curOpacity)
        assertTrue(s.find("u/r")!!.isShown)
        assertFalse(s.find("v/r")!!.isShown)
        t.state.setBoolean("open", true)
        s.update()
        assertTrue(s.find("v/r")!!.isShown)
        assertEquals("<two>", s.find("v/l")!!.text)
        assertEquals(0xFF00FF00.toInt(), s.find("v/r")!!.curFill)
        assertEquals(1.0, s.find("v/r")!!.curOpacity)
    }

    @Test
    fun handsParametersThroughNestedComponents() {
        val outer = """{"params":{"name":{"type":"text"},"c":{"type":"color","optional":true}},
            "root":{"type":"use","id":"inner","component":"box","props":{"label":"a {{ props.name }} b","tint":"{{ props.c }}","on":"available(x.y)"}}}"""
        val t = TestTheme(frame(""""children":[${use(""""name":"{{ x.y }}!","c":"${'$'}color.warn"""", "o", "outer")}]"""))
            .component("box", box).component("outer", outer)
        assertEquals(emptyList(), t.findings())
        t.data.setText("x.y", "deep")
        val s = t.scene()
        assertEquals("<a deep! b>", s.find("o/inner/l")!!.text)
        assertEquals(0xFFFF0000.toInt(), s.find("o/inner/r")!!.curFill)
    }

    @Test
    fun namesComponentFaults() {
        fun codes(page: String) = TestTheme(page).component("box", box).codes()
        assertEquals(listOf("use.missingProp"), codes(use("")))
        assertEquals(listOf("use.unknownProp"), codes(use(""""label":"x","lable":"y"""")))
        assertEquals(listOf("use.unknownComponent"), codes(use("", name = "boks")))
        // A text where a number is needed is found at the place of use.
        val page = use(""""label":"x","size":"{{ state.tab }}"""")
        assertEquals(
            listOf("expr.kind@pages/main.json:1:${start + page.indexOf("state.tab")}"),
            TestTheme(page).component("box", box).findings(),
        )
        val loop = """{"root":{"type":"frame","id":"r","children":[{"type":"use","id":"x","component":"loop"}]}}"""
        assertEquals(listOf("use.cycle"), TestTheme(use("", name = "loop")).component("loop", loop).codes().distinct())
    }

    @Test
    fun checksComponentsNobodyUses() {
        val t = TestTheme("""{"type":"frame","id":"a"}""").component("idle", """{"root":{"type":"frame","id":"r","fill":"red"}}""")
        assertEquals(listOf("color.invalid"), t.codes())
    }

    @Test
    fun idsAreUniqueAcrossPages() {
        val t = TestTheme("""{"type":"frame","id":"a"}""")
        t.theme(pages = """[{"id":"main","src":"pages/main.json"},{"id":"other","src":"pages/other.json"}]""")
        t.files.putText("pages/other.json", """{"id":"other","root":{"type":"frame","id":"a"}}""")
        assertEquals(listOf("id.duplicate"), t.codes())
    }

    // ---------------------------------------------------------------- hostile themes

    @Test
    fun nestingHasALimit() {
        var node = """{"type":"frame","id":"n"}"""
        for (i in 0 until 40) node = """{"type":"frame","id":"n$i","children":[$node]}"""
        expect("limit.depth", node)
    }

    @Test
    fun componentsThatMultiplyAreStopped() {
        // Ten copies of ten copies of ten copies of ten: 10,000 nodes from a few lines.
        val t = TestTheme(use("", name = "c0"))
        for (level in 0 until 4) {
            val children = (0 until 10).joinToString(",") {
                if (level == 3) """{"type":"frame","id":"x$it"}""" else """{"type":"use","id":"x$it","component":"c${level + 1}"}"""
            }
            t.component("c$level", """{"root":{"type":"frame","id":"r","children":[$children]}}""")
        }
        assertTrue("limit.nodes" in t.codes())
    }

    @Test
    fun expressionsThatMultiplyAreStopped() {
        // Every level doubles what it was given; 25 levels would be 33 million additions.
        val t = TestTheme(use(""""v":"x.y"""", name = "c0"))
        for (level in 0 until 25) {
            val root = if (level == 24) {
                """{"type":"frame","id":"r","opacity":"{{ props.v }}"}"""
            } else {
                """{"type":"use","id":"r","component":"c${level + 1}","props":{"v":"props.v + props.v"}}"""
            }
            t.component("c$level", """{"params":{"v":{"type":"expression"}},"root":$root}""")
        }
        assertTrue("limit.expression" in t.codes())
    }

    @Test
    fun textsThatMultiplyAreStopped() {
        val t = TestTheme(use(""""v":"{{ x.y }}"""", name = "c0"))
        for (level in 0 until 25) {
            val root = if (level == 24) {
                text(""""text":"{{ props.v }}"""")
            } else {
                """{"type":"use","id":"r","component":"c${level + 1}","props":{"v":"{{ props.v }} {{ props.v }}"}}"""
            }
            t.component("c$level", """{"params":{"v":{"type":"text"}},"root":$root}""")
        }
        assertTrue("limit.text" in t.codes())
    }
}
