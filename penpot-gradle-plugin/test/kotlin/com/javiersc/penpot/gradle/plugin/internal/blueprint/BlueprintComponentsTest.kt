package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotCalendarView
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotEnter
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotGlow
import com.javiersc.penpot.gradle.plugin.internal.PenpotKey
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyAction
import com.javiersc.penpot.gradle.plugin.internal.PenpotKeyBinding
import com.javiersc.penpot.gradle.plugin.internal.PenpotMaterial3Component
import com.javiersc.penpot.gradle.plugin.internal.PenpotStateVariant
import com.javiersc.penpot.gradle.plugin.internal.PenpotSystemBar
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField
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

/** What Blueprint says of the components, as the facts of the components and of their layers. */
internal class BlueprintComponentsTest {

    private fun library(vararg components: Component): Pair<String, JsonObject> =
        "library" to file("Library", emptyList(), components.toList())

    /** The facts of a component that says [says]. */
    private fun factsOf(
        vararg says: Pair<String, String>,
        layers: List<Layer> = emptyList(),
    ): List<PenpotFact> {
        val main: Layer = board("main", "main", *layers.toTypedArray(), says = says.toMap())
        return design(
                library(Component(main, "Main")),
            )
            .componentSays("main")
    }

    @Test
    fun `a design without Blueprint is the same one 1`() {
        val files: Map<String, JsonObject> =
            mapOf(
                library(
                    Component(
                        board("main", "main", board("label", "label")),
                        "Main",
                        annotation = "The button of a form",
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
        factsOf("click" to """{"kind": "undecided"}""").shouldContainExactly(PenpotFact.Click())
        (PenpotClickable.entries - PenpotClickable.Plain).forEach { role ->
            factsOf("click" to """{"kind": "undecided", "as": "${role.value}"}""")
                .shouldContainExactly(PenpotFact.Click(role))
        }
    }

    @Test
    fun `a thing without words says what it is for who can't see it 1`() {
        factsOf(
                "click" to """{"kind": "undecided"}""",
                "accessibleName" to "\"Previous day\"",
            )
            .shouldContainExactlyInAnyOrder(
                PenpotFact.Click(),
                PenpotFact.AccessibleName("Previous day"),
            )
    }

    @Test
    fun `a field has its type, its variants and its keyboard 1`() {
        factsOf(
                "field" to
                    """{"type": "password", "error": "help", "focusedVariant": "state = typing",
                        "errorVariant": "state = wrong", "selectAll": true}""",
                "keyboard" to """{"startsHere": true, "enter": "next", "arrowsStep": true}""",
            )
            .shouldContainExactly(
                PenpotFact.Field(PenpotTextField.Password),
                PenpotFact.Focused(PenpotStateVariant("state", "typing")),
                PenpotFact.Error("help", PenpotStateVariant("state", "wrong")),
                PenpotFact.SelectsAll,
                PenpotFact.StartsFocus,
                PenpotFact.Enter(PenpotEnter.Next),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowUp, PenpotKeyAction.Increment)),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowDown, PenpotKeyAction.Decrement)),
            )
        mapOf(
                "text" to PenpotTextField.Plain,
                "lines" to PenpotTextField.Multiline,
                "search" to PenpotTextField.Search,
                "code" to PenpotTextField.Code,
            )
            .forEach { (type, field) ->
                factsOf("field" to """{"type": "$type"}""")
                    .shouldContainExactly(PenpotFact.Field(field))
            }
    }

    @Test
    fun `a field takes the time of a token to change, which goes with its variant 1`() {
        factsOf(
                "field" to
                    """{"type": "text", "focusedVariant": "state = typing",
                        "duration": "motion.fast"}"""
            )
            .shouldContainExactly(
                PenpotFact.Field(PenpotTextField.Plain),
                PenpotFact.Focused(PenpotStateVariant("state", "typing"), "motion.fast"),
            )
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
        factsOf(
                "keyboard" to
                    """{"arrowsStep": true, "keys": {"arrowDown": "next", "arrowRight": "increment",
                        "enter": "submit", "shiftTab": "previous", "escape": "dismiss"}}"""
            )
            .shouldContainExactly(
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowUp, PenpotKeyAction.Increment)),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowDown, PenpotKeyAction.Next)),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ArrowRight, PenpotKeyAction.Increment)),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.Enter, PenpotKeyAction.Submit)),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.ShiftTab, PenpotKeyAction.Previous)),
                PenpotFact.Key(PenpotKeyBinding(PenpotKey.Escape, PenpotKeyAction.Dismiss)),
            )
    }

    @Test
    fun `a component is the notice, or has the color of its picture in its shadow 1`() {
        factsOf(
                "notice" to "\"underConstruction\"",
            )
            .shouldContainExactly(PenpotFact.Notice)
        factsOf("effects" to """{"glow": "shadow"}""")
            .shouldContainExactly(PenpotFact.ShadowOfPicture)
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
        design.componentSays("cover").shouldContainExactly(PenpotFact.ShadowOfPicture)
        design.says("same").shouldBeEmpty()
        design.says("own").shouldBeEmpty()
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
    fun `a component says where its copies leave to or what isn't drawn 1`() {
        factsOf("click" to """{"kind": "outside", "name": "Help center"}""")
            .shouldContainExactly(PenpotFact.Click(), PenpotDestination.Outside("Help center"))
        factsOf("click" to """{"kind": "missing", "name": "Refunds", "as": "tab"}""")
            .shouldContainExactly(
                PenpotFact.Click(PenpotClickable.Tab),
                PenpotDestination.Missing("Refunds"),
            )
        factsOf("click" to """{"kind": "missing"}""")
            .shouldContainExactly(PenpotFact.Click(), PenpotDestination.Missing())
    }

    @Test
    fun `the other parts are their facts 1`() {
        factsOf("effects" to """{"spins": true, "glow": "reflection"}""")
            .shouldContainExactly(PenpotFact.Spins, PenpotFact.Glow(PenpotGlow.Reflection))
        factsOf("scroll" to "\"horizontal\"").shouldContainExactly(PenpotFact.Scrolls)
        factsOf("calendar" to """{"view": "week"}""")
            .shouldContainExactly(PenpotFact.Calendar(PenpotCalendarView.Week))
        factsOf("responsive" to """{"variant": "size=compact"}""")
            .shouldContainExactly(PenpotFact.Scaled(PenpotStateVariant("size", "compact")))
        factsOf("navigation" to "true").shouldContainExactly(PenpotFact.Navigation)
        factsOf("systemBar" to "\"status\"")
            .shouldContainExactly(PenpotFact.SystemBar(PenpotSystemBar.Status))
        factsOf("systemBar" to "\"navigation\"")
            .shouldContainExactly(PenpotFact.SystemBar(PenpotSystemBar.Navigation))
        factsOf("systemBar" to "\"pinned\"")
            .shouldContainExactly(PenpotFact.SystemBar(PenpotSystemBar.Pinned))
        factsOf("description" to "\"clickable: tab\"").shouldBeEmpty()
    }

    @Test
    fun `what is drawn by hand has its name 1`() {
        factsOf("custom" to """{"name": "Route map"}""")
            .shouldContainExactly(PenpotFact.Custom("Route map"))
    }

    @Test
    fun `the native component is the one of Material that is clicked or has a list as it 1`() {
        factsOf(
                "native" to """["material"]""",
                "click" to """{"kind": "undecided", "as": "tab"}""",
            )
            .shouldContainExactly(
                PenpotFact.Official(PenpotMaterial3Component.NavigationBarItem),
                PenpotFact.Click(PenpotClickable.Tab),
            )
        factsOf(
                "native" to """["material"]""",
                layers = listOf(board("tabs", "tabs[]")),
            )
            .shouldContainExactly(PenpotFact.Official(PenpotMaterial3Component.NavigationBar))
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
    fun `the layers of a component say their parts, and their names are the same 1`() {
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
        design.says("minus").shouldContainExactly(PenpotFact.Click())
        design.name("rows").shouldBe("rows[]")
        design.says("rows").shouldContainExactly(PenpotFact.Scrolls)
        design.says("ring").shouldContainExactly(PenpotFact.Spins)
        design.says("plus").shouldBeEmpty()
        design.componentSays("main").shouldContainExactly(PenpotFact.FocusSkips("plus"))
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
        design.componentSays("one").shouldContainExactly(PenpotFact.Collapses("label"))
        design.componentSays("two").shouldContainExactly(PenpotFact.Collapses("label"))
        design.componentSays("other").shouldBeEmpty()
    }

    @Test
    fun `a text shrinks to the smallest typography of the design 1`() {
        val tokens =
            """
            { "base": { "type": {
              "body": { "${'$'}type": "typography", "${'$'}value": { "fontSizes": "16" } },
              "small": { "${'$'}type": "typography", "${'$'}value": { "fontSizes": "12" } } } } }
            """
        fun main(room: String = """{"lines": 2, "tooLong": "shrink"}"""): Pair<String, JsonObject> =
            library(
                Component(
                    board(
                        "main",
                        "main",
                        text("value", "value", "120", says = mapOf("room" to room)),
                    ),
                    "Amount",
                )
            )
        val design: BlueprintDesign = design(main(), tokens = tokens)
        design
            .says("value")
            .shouldContainExactly(PenpotFact.Lines(2), PenpotFact.Shrinks("type.small"))
        design(
                main("""{"lines": 1, "tooLong": "shrink", "smallest": "type.tiny"}"""),
                tokens = tokens,
            )
            .says("value")
            .shouldContainExactly(PenpotFact.Shrinks("type.tiny"))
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
        design.componentSays("main").shouldContainExactly(PenpotFact.LayerNotClicked("action"))
        design.says("action").shouldBeEmpty()
        design.says("other").shouldBeEmpty()
    }

    @Test
    fun `a layer inside a copy says what it is for who can't see it 1`() {
        val button: Layer =
            board("button", "button", says = mapOf("click" to """{"kind": "undecided"}"""))
        val bar: Layer = board("bar", "bar", copy("action", "action", button))
        val named = Change(says = mapOf("accessibleName" to "\"New order\""))
        val main: Layer =
            board("main", "main", copy("top", "top", bar, changes = mapOf("action" to named)))
        val design: BlueprintDesign =
            design(
                library(
                    Component(button, "Button"),
                    Component(bar, "Bar"),
                    Component(main, "Card"),
                )
            )
        design.notes.shouldBeEmpty()
        design.says("top-action").shouldContainExactly(PenpotFact.AccessibleName("New order"))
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
        design.says("one-cover-photo").shouldContainExactly(PenpotFact.Glow(PenpotGlow.Reflection))
        design.says("two-cover-photo").shouldBeEmpty()
        design.notes.shouldBeEmpty()
    }

    @Test
    fun `a field has the keyboard of what is written in it 1`() {
        fun factsOf(type: String): List<PenpotFact> {
            val main: Layer =
                board("main", "main", says = mapOf("field" to """{"type": "$type"}"""))
            val design: BlueprintDesign = design(library(Component(main, "Main")))
            design.notes.shouldBeEmpty()
            return design.componentSays("main")
        }
        mapOf(
                "email" to PenpotTextField.Email,
                "number" to PenpotTextField.Number,
                "amount" to PenpotTextField.Amount,
                "phone" to PenpotTextField.Phone,
            )
            .forEach { (type, field) ->
                factsOf(type).shouldContainExactly(PenpotFact.Field(field))
            }
        // The keyboards of numbers of some phones have no separator of a date
        listOf("text", "date").forEach {
            factsOf(it).shouldContainExactly(PenpotFact.Field(PenpotTextField.Plain))
        }
    }

    @Test
    fun `a component whose data the app gives once is told, and it is generated 1`() {
        val main: Layer = board("header", "header", says = mapOf("shared" to "true"))
        val note: BlueprintNote = design(library(Component(main, "Header"))).notes.single()
        note.isFault.shouldBe(false)
        note.message.shouldBe(
            "`shared` says that the app gives its data once, and the code asks for it in each " +
                "screen that has it"
        )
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
