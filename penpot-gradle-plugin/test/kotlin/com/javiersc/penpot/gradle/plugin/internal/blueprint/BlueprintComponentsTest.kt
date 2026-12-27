package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Change
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Component
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.Layer
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.board
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.copy
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.file
import com.javiersc.penpot.gradle.plugin.internal.blueprint.BlueprintFiles.text
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** What Blueprint says of the components, as the annotations and the names that say the same. */
internal class BlueprintComponentsTest {

    private fun library(vararg components: Component): Pair<String, JsonObject> =
        "library" to file("Library", emptyList(), components.toList())

    /** The annotation of a component that says [says]. */
    private fun annotationOf(
        vararg says: Pair<String, String>,
        annotation: String = "",
        customMarks: Set<String> = emptySet(),
        layers: List<Layer> = emptyList(),
    ): String {
        val main: Layer = board("main", "main", *layers.toTypedArray(), says = says.toMap())
        return design(
                library(Component(main, "Main", annotation = annotation)),
                customMarks = customMarks,
            )
            .annotation("main")
    }

    @Test
    fun `a design without Blueprint is the same one 1`() {
        val files: Map<String, JsonObject> =
            mapOf(
                library(
                    Component(
                        board("main", "main", text("label", "label @lines: 2", "Hello")),
                        "Main",
                        annotation = "@clickable: button",
                    )
                )
            )
        val design: BlueprintDesign = BlueprintDesign.read(files)
        design.files.shouldContainExactly(files)
        design.files.values.single().shouldBe(files.values.single())
        design.notes.shouldBeEmpty()
        design.languages.shouldBeEmpty()
    }

    @Test
    fun `a component is clicked as what Blueprint says, and as a button without it 1`() {
        annotationOf("click" to """{"kind": "undecided"}""").shouldBe("@clickable: button")
        listOf("tab", "checkbox", "radio", "switch").forEach { role ->
            annotationOf("click" to """{"kind": "undecided", "as": "$role"}""")
                .shouldBe("@clickable: $role")
        }
    }

    @Test
    fun `a thing without words says what it is for who can't see it 1`() {
        annotationOf(
                "click" to """{"kind": "undecided"}""",
                "accessibleName" to "\"Previous day\"",
            )
            .lines()
            .shouldContainExactlyInAnyOrder(
                "@clickable: button",
                "@accessible-name: Previous day",
            )
    }

    @Test
    fun `a field has its type, its variants and its keyboard 1`() {
        annotationOf(
                "field" to
                    """{"type": "password", "error": "help", "focusedVariant": "state = typing",
                        "errorVariant": "state = wrong", "selectAll": true}""",
                "keyboard" to """{"startsHere": true, "enter": "next", "arrowsStep": true}""",
            )
            .shouldBe(
                """
                @text-field: password
                @focused: state = typing
                @error: help | state = wrong
                @select-on-focus
                @focus: start
                @enter: next
                @key: arrow-up = increment
                @key: arrow-down = decrement
                """
                    .trimIndent()
            )
        mapOf("text" to null, "lines" to "multiline", "search" to "search", "code" to "code")
            .forEach { (type, mark) ->
                annotationOf("field" to """{"type": "$type"}""")
                    .shouldBe(listOfNotNull("@text-field", mark).joinToString(": "))
            }
    }

    @Test
    fun `a field takes the time of a token to change, which goes with its variant 1`() {
        annotationOf(
                "field" to
                    """{"type": "text", "focusedVariant": "state = typing",
                        "duration": "motion.fast"}""",
                annotation = "@focused: motion.slow",
            )
            .shouldBe("@text-field\n@focused: state = typing | motion.fast")
        val alone = """{"type": "text", "duration": "motion.fast"}"""
        design(library(Component(board("main", "main", says = mapOf("field" to alone)), "Main")))
            .notes
            .single()
            .message
            .shouldBe(
                "`field.duration` says that `motion.fast` is the time of its change, but not how " +
                    "the field is drawn while it is written in: choose its `focusedVariant` too"
            )
    }

    @Test
    fun `each key does what Blueprint says, before what all the arrows do 1`() {
        annotationOf(
                "keyboard" to
                    """{"arrowsStep": true, "keys": {"arrowDown": "next", "arrowRight": "increment",
                        "enter": "submit", "shiftTab": "previous", "escape": "dismiss"}}""",
                annotation = "@key: tab = next",
            )
            .shouldBe(
                """
                @key: arrow-up = increment
                @key: arrow-down = next
                @key: arrow-right = increment
                @key: enter = submit
                @key: shift-tab = previous
                @key: escape = dismiss
                """
                    .trimIndent()
            )
    }

    @Test
    fun `a component is the notice, or has the color of its picture in its shadow 1`() {
        annotationOf(
                "notice" to "\"underConstruction\"",
                annotation = "@under-construction\nWhat isn't made yet",
            )
            .shouldBe("What isn't made yet\n@under-construction")
        annotationOf(
                "effects" to """{"glow": "shadow"}""",
                annotation = "@shadow-from-image",
            )
            .shouldBe("@shadow-from-image")
    }

    @Test
    fun `only a component says that its shadow has the color of its picture 1`() {
        val shadow: Pair<String, String> = "effects" to """{"glow": "shadow"}"""
        val cover: Layer = board("cover", "cover", says = mapOf(shadow))
        val plain: Layer = board("plain", "plain")
        val main: Layer =
            board(
                "main",
                "main",
                copy("same", "same", cover),
                copy(
                    "spinning",
                    "spinning",
                    cover,
                    says = mapOf("effects" to """{"spins": true}"""),
                ),
                copy("own", "own", plain, says = mapOf(shadow)),
            )
        val design: BlueprintDesign =
            design(
                library(
                    Component(cover, "Cover"),
                    Component(plain, "Plain"),
                    Component(main, "Main"),
                )
            )
        design.annotation("cover").shouldBe("@shadow-from-image")
        design.name("same").shouldBe("same")
        design.name("own").shouldBe("own")
        design.notes
            .map { Triple(it.layer, it.isFault, it.message) }
            .shouldContainExactlyInAnyOrder(
                Triple(
                    "main > spinning",
                    true,
                    "its `effects` takes away that its shadow has the color of its picture, and " +
                        "only its component says it: change the component, or use another one",
                ),
                Triple(
                    "main > own",
                    true,
                    "`effects.glow` is `shadow`, and it is a copy: only a component says that its " +
                        "shadow has the color of its picture",
                ),
            )
    }

    @Test
    fun `the annotation of a component says where its copies leave to or what isn't drawn 1`() {
        annotationOf("click" to """{"kind": "outside", "name": "Help center"}""")
            .shouldBe("@clickable: button\n@external: Help center")
        annotationOf(
                "click" to """{"kind": "missing", "name": "Refunds", "as": "tab"}""",
                annotation = "@missing",
            )
            .shouldBe("@clickable: tab\n@missing: Refunds")
        annotationOf("click" to """{"kind": "missing"}""").shouldBe("@clickable: button\n@missing")
    }

    @Test
    fun `the other parts are their marks 1`() {
        annotationOf("effects" to """{"spins": true, "glow": "reflection"}""")
            .shouldBe("@spin\n@glow: reflection")
        annotationOf("scroll" to "\"horizontal\"").shouldBe("@scroll: horizontal")
        annotationOf("calendar" to """{"view": "week"}""").shouldBe("@calendar: week")
        annotationOf("responsive" to """{"variant": "size=compact"}""")
            .shouldBe("@scaled: size = compact")
        annotationOf("navigation" to "true").shouldBe("@navigation")
        annotationOf("systemBar" to "\"status\"").shouldBe("@status-bar")
        annotationOf("systemBar" to "\"navigation\"").shouldBe("@navigation-bar")
        annotationOf("systemBar" to "\"pinned\"").shouldBe("@bar-inset")
        annotationOf("description" to "\"clickable: tab\"").shouldBe("")
    }

    @Test
    fun `what is drawn by hand has the mark of the project, or isn't generated 1`() {
        annotationOf("custom" to """{"name": "Route map"}""", customMarks = setOf("route-map"))
            .shouldBe("@route-map")
        annotationOf("custom" to """{"name": "Route map"}""").shouldBe("@codegen: skip")
    }

    @Test
    fun `the native component is the one of Material that is clicked or has a list as it 1`() {
        annotationOf(
                "native" to """["material"]""",
                "click" to """{"kind": "undecided", "as": "tab"}""",
            )
            .shouldBe("@material: NavigationBarItem\n@clickable: tab")
        annotationOf(
                "native" to """["material"]""",
                layers = listOf(board("tabs", "tabs[]")),
            )
            .shouldBe("@material: NavigationBar")
        design(
                library(
                    Component(
                        board("main", "main", says = mapOf("native" to """["material"]""")),
                        "Main",
                    )
                )
            )
            .notes
            .single()
            .isFault
            .shouldBe(true)
    }

    @Test
    fun `what Blueprint says takes the place of the marks of the same, and the rest stays 1`() {
        annotationOf(
                "click" to """{"kind": "undecided", "as": "tab"}""",
                annotation = "The tab of a menu\n@clickable: button\n@lines: label = 2",
            )
            .shouldBe("The tab of a menu\n@lines: label = 2\n@clickable: tab")
        // Until somebody decides it, a mark can say where it goes
        annotationOf(
                "click" to """{"kind": "undecided"}""",
                annotation = "@clickable: tab\n@missing: Help",
            )
            .shouldBe("@missing: Help\n@clickable: button")
    }

    @Test
    fun `the layers of a component have their marks in their names 1`() {
        val main: Layer =
            board(
                "main",
                "main",
                board("minus", "minus", says = mapOf("click" to """{"kind": "undecided"}""")),
                board(
                    "rows",
                    "rows",
                    says = mapOf("list" to """{"name": "trips"}""", "scroll" to "\"horizontal\""),
                ),
                board("ring", "ring", says = mapOf("effects" to """{"spins": true}""")),
                board("plus", "plus", says = mapOf("keyboard" to """{"tabSkips": true}""")),
            )
        val design: BlueprintDesign = design(library(Component(main, "Stepper")))
        design.name("minus").shouldBe("minus @clickable: button")
        design.name("rows").shouldBe("rows[] @scroll: horizontal")
        design.name("ring").shouldBe("ring @spin")
        design.name("plus").shouldBe("plus")
        design.annotation("main").shouldBe("@not-focusable: plus")
        design.notes.shouldBeEmpty()
    }

    @Test
    fun `what a component says of its layers is in all of its variants 1`() {
        fun main(id: String, vararg says: Pair<String, String>): Layer =
            board(id, "main", text("$id-label", "label", "New trip", says = says.toMap()))
        val icon: Pair<String, String> = "room" to """{"lines": 1, "tooLong": "icon"}"""
        val design: BlueprintDesign =
            design(
                library(
                    Component(main("one", icon), "Button", variant = "size=big"),
                    Component(main("two"), "Button", variant = "size=small"),
                    Component(main("other"), "Link"),
                )
            )
        design.annotation("one").shouldBe("@collapse: label")
        design.annotation("two").shouldBe("@collapse: label")
        design.annotation("other").shouldBe("")
    }

    @Test
    fun `a text shrinks to the smallest typography of the design 1`() {
        val tokens =
            """
            { "base": { "type": {
              "body": { "${'$'}type": "typography", "${'$'}value": { "fontSizes": "16" } },
              "small": { "${'$'}type": "typography", "${'$'}value": { "fontSizes": "12" } } } } }
            """
        fun main(
            annotation: String = "",
            room: String = """{"lines": 2, "tooLong": "shrink"}""",
        ): Pair<String, JsonObject> =
            library(
                Component(
                    board(
                        "main",
                        "main",
                        text("value", "value", "120", says = mapOf("room" to room)),
                    ),
                    "Amount",
                    annotation = annotation,
                )
            )
        val design: BlueprintDesign = design(main(), tokens = tokens)
        design.annotation("main").shouldBe("@shrink: value = type.small")
        design.name("value").shouldBe("value @lines: 2")
        // Blueprint says the size, and the marks of the other texts stay
        design(
                main(
                    "@shrink: value = type.body\n@shrink: other = type.body",
                    room = """{"lines": 1, "tooLong": "shrink", "smallest": "type.tiny"}""",
                ),
                tokens = tokens,
            )
            .annotation("main")
            .shouldBe("@shrink: other = type.body\n@shrink: value = type.tiny")
        // The mark says the size, and Blueprint doesn't
        design(main("@shrink: value = type.body"), tokens = tokens)
            .annotation("main")
            .shouldBe("@shrink: value = type.body")
        design(main())
            .notes
            .map { it.message }
            .shouldContainExactly(
                "`room.tooLong` is `shrink`, and the design has no typography token that says the " +
                    "smallest size: add one"
            )
    }

    @Test
    fun `a copy inside a component that isn't clicked says it in its component 1`() {
        val button: Layer =
            board("button", "button", says = mapOf("click" to """{"kind": "undecided"}"""))
        val main: Layer =
            board(
                "main",
                "main",
                copy("action", "action", button, says = mapOf("click" to "null")),
                copy("other", "other", button),
            )
        val design: BlueprintDesign =
            design(library(Component(button, "Button"), Component(main, "Card")))
        design.annotation("main").shouldBe("@not-clickable: action")
        design.name("action").shouldBe("action")
        design.name("other").shouldBe("other")
    }

    @Test
    fun `a picture inside a copy glows only in the component that says it 1`() {
        val cover: Layer = board("cover", "cover", board("photo", "photo"))
        fun card(id: String, says: Map<String, String> = emptyMap()): Layer =
            board(
                id,
                id,
                copy("$id-cover", "cover", cover, changes = mapOf("photo" to Change(says = says))),
            )
        val design: BlueprintDesign =
            design(
                library(
                    Component(cover, "Cover"),
                    Component(card("one", mapOf("effects" to """{"glow": "reflection"}""")), "One"),
                    Component(card("two"), "Two"),
                )
            )
        design.name("one-cover-photo").shouldBe("photo @glow: reflection")
        design.name("two-cover-photo").shouldBe("photo")
        design.notes.shouldBeEmpty()
    }

    @Test
    fun `a field has the keyboard of what is written in it 1`() {
        fun annotationOf(type: String): String {
            val main: Layer =
                board("main", "main", says = mapOf("field" to """{"type": "$type"}"""))
            val design: BlueprintDesign = design(library(Component(main, "Main")))
            design.notes.shouldBeEmpty()
            return design.annotation("main")
        }
        listOf("email", "number", "amount", "phone").forEach { type ->
            annotationOf(type).shouldBe("@text-field: $type")
        }
        // The keyboards of numbers of some phones have no separator of a date
        listOf("text", "date").forEach { annotationOf(it).shouldBe("@text-field") }
    }

    @Test
    fun `the code doesn't have all that Blueprint says, and it is told 1`() {
        val main: Layer =
            board(
                "main",
                "main",
                board(
                    "photo",
                    "photo",
                    says =
                        mapOf(
                            "picture" to """{"kind": "data", "name": "photo"}""",
                            "effects" to """{"appears": "fade"}""",
                            "calendar" to """{"view": "month"}""",
                        ),
                ),
                says = mapOf("field" to """{"type": "email", "error": "help"}"""),
            )
        val notes: List<BlueprintNote> = design(library(Component(main, "Main"))).notes
        notes
            .map { Triple(it.layer, it.isFault, it.message) }
            .shouldContainExactly(
                Triple(
                    "main",
                    true,
                    "`field.error` says that `help` has the message of the error, but not how the " +
                        "field is drawn with it: choose its `errorVariant` too",
                ),
                Triple(
                    "main > photo",
                    true,
                    "it is a layer of a component, which can't say `calendar` in the code: remove " +
                        "it, or say it in the layer that it describes",
                ),
                Triple(
                    "main > photo",
                    false,
                    "`picture` says that the app puts `photo`, and the code decides it from where " +
                        "the picture is",
                ),
                Triple(
                    "main > photo",
                    false,
                    "`effects.appears` is `fade`, and the code shows it at once",
                ),
            )
    }
}
