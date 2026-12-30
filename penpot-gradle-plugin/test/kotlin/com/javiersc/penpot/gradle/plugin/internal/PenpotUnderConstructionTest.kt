package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The boards under construction, with only their navigation and the notice. */
internal class PenpotUnderConstructionTest {

    private fun json(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

    /** A board of the design, with its flex layout in [direction] or without one. */
    private fun frame(
        name: String,
        direction: String?,
        vararg layers: String,
        more: String = "",
    ): String {
        val layout: String =
            if (direction == null) "" else """"layout": "flex", "layoutFlexDir": "$direction", """
        return """{"name": "$name", "type": "frame", $layout$more
            "children": [${layers.joinToString()}]}"""
    }

    private fun layer(name: String, size: Int = 10, more: String = ""): String =
        """{"name": "$name", "type": "frame", $more "width": $size, "height": $size}"""

    /** A copy that says that it is navigation. */
    private fun navigation(name: String, more: String = ""): String =
        """{"name": "$name", "type": "frame", $more ${says(PenpotFact.Navigation)},
            "width": 10, "height": 10, "copy": {"component": "Navigation / $name"}}"""

    private fun goes(screen: String): String =
        """"interactions": [{"action": "navigate", "screen": "$screen"}],"""

    private val back: String = """"interactions": [{"action": "back"}],"""

    private fun notice(layout: String): JsonObject =
        json(
            """
            {
              "name": "notice $layout", "type": "frame", "layout": "flex",
              "layoutFlexDir": "column", "width": 500, "height": 300,
              "copy": {"component": "Feedback / notice", "properties": {"layout": "$layout"}},
              "children": [
                {"name": "title", "type": "text", "text": "Soon"},
                {"name": "destinations", "type": "frame", "children": [
                  {"name": "caption", "type": "text", "text": "Meanwhile"},
                  {"name": "destinations[]", "type": "frame", "children": [
                    {"name": "destination", "type": "frame",
                     "copy": {"component": "Actions / button"},
                     "children": [{"name": "label", "type": "text", "text": "Label"}]}
                  ]}
                ]}
              ]
            }
            """
        )

    private val notices: List<JsonObject> = listOf("page", "dialog", "narrow").map(::notice)

    private fun board(
        board: String,
        name: String = "Trips",
        width: String = "wide",
    ): PenpotUnderConstruction.Board =
        PenpotUnderConstruction.board(
            board = json(board),
            name = name,
            width = width,
            screens =
                mapOf(
                    "Trips" to "Trips",
                    "Trip - Detail" to "Trip - Detail",
                    "Share (overlay)" to "Compartir el viaje",
                ),
            notices = notices,
        )

    private fun JsonObject.layers(): List<String> =
        objects("children").map { it.string("name").orEmpty() }

    private fun JsonObject.layer(name: String): JsonObject =
        objects("children").first { it.string("name") == name }

    /** The copy of the notice in this board. */
    private fun JsonObject.notice(): JsonObject =
        layer("under construction").objects("children").single()

    private fun JsonObject.destinations(): JsonObject =
        layer("destinations").layer("destinations[]")

    @Test
    fun `each board has layers of its own in its notice 1`() {
        fun title(): JsonObject =
            board(frame("Trips", "column", layer("large"))).root.notice().layer("title")
        val one: JsonObject = title()
        val other: JsonObject = title()
        one.shouldBe(other)
        one.shouldNotBeSameInstanceAs(other)
    }

    @Test
    fun `the notice takes the place of the largest omitted layer 1`() {
        val root: JsonObject =
            board(
                    frame(
                        "Trips",
                        "column",
                        layer("small"),
                        navigation("header"),
                        layer("large", size = 90),
                        navigation("bar"),
                    )
                )
                .root
        root.layers().shouldContainExactly("header", "under construction", "bar")
        root.layer("under construction").run {
            string("layoutItemVSizing").shouldBe("fill")
            string("layoutJustifyContent").shouldBe("center")
            string("layoutAlignItems").shouldBe("center")
        }
    }

    @Test
    fun `the boards around the navigation stay, and the notice goes in the one that omits the most 1`() {
        val root: JsonObject =
            board(
                    frame(
                        "Trips",
                        "column",
                        frame("top", "row", navigation("tabs"), layer("filter")),
                        frame("body", "row", navigation("sidebar"), layer("list", size = 90)),
                    )
                )
                .root
        root.layers().shouldContainExactly("top", "body")
        root.layer("top").layers().shouldContainExactly("tabs")
        root.layer("body").layers().shouldContainExactly("sidebar", "under construction")
    }

    @Test
    fun `a menu that is all navigation has no notice 1`() {
        fun layers(name: String, vararg layers: String): List<String> =
            board(frame(name, "column", *layers), name = name).root.layers()
        layers("Sort (menu)", navigation("menu")).shouldContainExactly("menu")
        layers("Sort (menu)", layer("menu")).shouldContainExactly("under construction")
        layers("Sort (dialog)", navigation("menu"))
            .shouldContainExactly("menu", "under construction")
    }

    @Test
    fun `an omitted layer that fills a board leaves its room 1`() {
        val fills = """"layoutItemHSizing": "fill","""
        val root: JsonObject =
            board(
                    frame(
                        "Trips",
                        "column",
                        frame(
                            "top",
                            "row",
                            navigation("logo"),
                            layer("search", more = fills),
                            layer("chips"),
                            navigation("account"),
                        ),
                        layer("list", size = 90),
                    )
                )
                .root
        root.layer("top").layers().shouldContainExactly("logo", "omitted", "account")
        root.layer("top").layer("omitted").string("layoutItemHSizing").shouldBe("fill")
    }

    @Test
    fun `a board that is a row goes inside a column 1`() {
        val root: JsonObject =
            board(frame("Trips", "row", navigation("sidebar"), layer("list", size = 90))).root
        root.string("layoutFlexDir").shouldBe("column")
        root.layers().shouldContainExactly("content")
        root.layer("content").run {
            string("layoutFlexDir").shouldBe("row")
            layers().shouldContainExactly("sidebar", "under construction")
        }
    }

    @Test
    fun `the values without a token of a board around the navigation aren't kept 1`() {
        val more =
            """"r1": 8, "layoutPadding": {"p1": 7, "p2": 16}, "fills": 1, "strokes": [],
                "appliedTokens": {"p2": "space.md"},"""
        val body: JsonObject =
            board(
                    frame(
                        "Trips",
                        "column",
                        frame("body", "row", navigation("sidebar"), layer("list"), more = more),
                    )
                )
                .root
                .layer("body")
        body.child("layoutPadding")!!.keys.shouldContainExactly("p2")
        listOf("r1", "fills", "strokes").filter { it in body }.shouldBeEmpty()
    }

    @Test
    fun `the notice has a button for each screen that only the omitted layers go to 1`() {
        val notice: JsonObject =
            board(
                    frame(
                        "Trips",
                        "column",
                        navigation("header", more = goes("Trips")),
                        layer("row", size = 90, more = goes("Trip - Detail")),
                        layer("other", more = goes("Trip - Detail")),
                        layer("share", more = goes("Share (dialog)")),
                        layer("gone", more = goes("Removed")),
                        layer("again", more = goes("Trips")),
                    )
                )
                .root
                .notice()
        notice.string("name").shouldBe("notice page")
        notice.layer("destinations").string("hidden").shouldBeNull()
        notice
            .destinations()
            .objects("children")
            .map { it.objects("children").single() }
            .map { it.string("text") }
            .shouldContainExactly("Trip - Detail", "Compartir el viaje")
    }

    @Test
    fun `the notice hides the board of its buttons without destinations 1`() {
        val notice: JsonObject = board(frame("Trips", "column", layer("list"))).root.notice()
        notice.layer("destinations").flag("hidden").shouldBe(true)
        notice.destinations().objects("children").shouldBeEmpty()
    }

    @Test
    fun `the notice is in the center of the height of a panel 1`() {
        val hugs = """"layoutItemVSizing": "auto","""
        fun sizing(name: String): String? =
            board(frame(name, "column", layer("list"), more = hugs), name)
                .root
                .layer("under construction")
                .string("layoutItemVSizing")
        sizing("Share (panel)").shouldBe("fill")
        sizing("Share (dialog)").shouldBe("auto")
    }

    @Test
    fun `the variant of the notice is the one of the kind of the board or of its width 1`() {
        fun variant(name: String, width: String): String? =
            board(frame(name, "column", layer("list")), name, width).root.notice().string("name")
        variant("Trips", "wide").shouldBe("notice page")
        variant("Trips", "narrow").shouldBe("notice narrow")
        variant("Share (dialog)", "wide").shouldBe("notice dialog")
        variant("Share (sheet)", "narrow").shouldBe("notice narrow")
        // A panel is as narrow as a phone at the side of a wide window
        variant("Share (panel)", "wide").shouldBe("notice narrow")
        variant("Share (panel)", "narrow").shouldBe("notice narrow")
    }

    @Test
    fun `the notice has a button to go back if only what it omits does 1`() {
        fun buttons(vararg layers: String): List<String> =
            board(frame("Trips", "column", *layers))
                .also { it.omitsBack.shouldBe(false) }
                .root
                .notice()
                .destinations()
                .objects("children")
                .map { button ->
                    val link: JsonObject = button.objects("interactions").single()
                    "${button.objects("children").single().string("text")}: ${link.string("action")}"
                }
        // The navigation goes back
        buttons(navigation("header", more = back), layer("x", more = back)).shouldBeEmpty()
        // An icon that goes back has no text
        buttons(navigation("header"), layer("x", more = back)).shouldContainExactly("Back: back")
        val cancel: String =
            """{"name": "cancel", "type": "frame", $back "width": 10, "height": 10,
                "children": [{"name": "label", "type": "text", "text": "Cancel"}]}"""
        buttons(
                layer("x", more = back),
                cancel,
                layer("save", more = goes("Trip - Detail")),
            )
            .shouldContainExactly("Trip - Detail: navigate", "Cancel: back")
    }

    @Test
    fun `it says if only what it omits goes back and the notice has no buttons 1`() {
        fun omitsBack(notices: List<JsonObject>): Boolean =
            PenpotUnderConstruction.board(
                    board =
                        json(
                            frame("Trips", "column", navigation("header"), layer("x", more = back))
                        ),
                    name = "Trips",
                    width = "wide",
                    screens = mapOf("Trips" to "Trips"),
                    notices = notices,
                )
                .omitsBack
        omitsBack(emptyList()).shouldBe(true)
        omitsBack(
                listOf(json("""{"name": "notice", "type": "frame", "copy": {"component": "a"}}"""))
            )
            .shouldBe(true)
        omitsBack(notices).shouldBe(false)
    }

    @Test
    fun `the system bars are navigation, and a board without a layout is a column with them 1`() {
        fun bar(bar: PenpotSystemBar, top: Int): String =
            """{"name": "${bar.value}", "type": "frame", ${says(PenpotFact.SystemBar(bar))}, "offsets": {"top": $top},
                "copy": {"component": "System / bar"}}"""
        val root: JsonObject =
            board(
                    frame(
                        "Trips",
                        null,
                        bar(PenpotSystemBar.Navigation, 800),
                        layer("list", size = 90, more = """"offsets": {"top": 40},"""),
                        bar(PenpotSystemBar.Status, 0),
                    )
                )
                .root
        root.string("layoutFlexDir").shouldBe("column")
        root.layers().shouldContainExactly("status", "under construction", "navigation")
    }

    @Test
    fun `without a notice its place is empty 1`() {
        val root: JsonObject =
            PenpotUnderConstruction.board(
                    board = json(frame("Trips", "column", navigation("header"), layer("list"))),
                    name = "Trips",
                    width = "wide",
                    screens = mapOf("Trips" to "Trips"),
                    notices = emptyList(),
                )
                .root
        root.layers().shouldContainExactly("header", "under construction")
        root.layer("under construction").objects("children").shouldBeEmpty()
    }
}
