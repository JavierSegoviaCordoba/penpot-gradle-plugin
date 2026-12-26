package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The links to the screens of other Penpot files, with `@navigate` in the name of a layer. */
internal class PenpotScreenLinksTest {

    @Test
    fun `a layer name keeps its other marks without its links 1`() {
        fun parts(name: String): Pair<String, List<String>> =
            PenpotLinkMarks(name).let { it.name to it.marks }
        parts("pay").shouldBe("pay" to emptyList())
        parts("pay @navigate: Payments · Card")
            .shouldBe("pay" to listOf("@navigate: Payments · Card"))
        parts("pay @navigate: Share (dialog) @clickable: button")
            .shouldBe("pay @clickable: button" to listOf("@navigate: Share (dialog)"))
        parts("pay @spin @Navigate : Home").shouldBe("pay @spin" to listOf("@Navigate : Home"))
        parts("pay @navigate @navigate: Home")
            .shouldBe("pay" to listOf("@navigate", "@navigate: Home"))
        parts("tabs @navigation").shouldBe("tabs @navigation" to emptyList())
        parts("me@navigate.example").shouldBe("me@navigate.example" to emptyList())
    }

    @Test
    fun `a link of a name goes to a screen of any file as a link of the prototype 1`() {
        // The wide and the narrow boards of the screens are in files of any name
        val marked: Design =
            design(
                file("Web 1", Board("Orders [wide]", Button("pay @navigate: Payments · Card"))),
                file("Phone 1", Board("Orders [narrow]", Button("pay @navigate: Payments · Card"))),
                file("Web 2", Board("Payments · Card [wide]", Button("done"))),
                file("Phone 2", Board("Payments · Card [narrow]", Button("done"))),
            )
        marked.faults().shouldBeEmpty()
        val screens: PenpotGeneratedScreens = marked.generated()
        screens.generated.shouldBe(
            mapOf(
                "Orders" to listOf("narrow", "wide"),
                "Payments · Card" to listOf("narrow", "wide"),
            )
        )
        screens.links.shouldContainExactly("Orders: `pay` → `Payments · Card` ([narrow] [wide])")
        val native: PenpotGeneratedScreens =
            design(
                    file(
                        "All",
                        Board("Orders [wide]", Button("pay", "Payments · Card [wide]")),
                        Board("Orders [narrow]", Button("pay", "Payments · Card [narrow]")),
                        Board("Payments · Card [wide]", Button("done")),
                        Board("Payments · Card [narrow]", Button("done")),
                    )
                )
                .generated()
        differences(screens.files, native.files).shouldBeEmpty()
    }

    @Test
    fun `a board links in the prototype and the other one with a name 1`() {
        val design: Design =
            design(
                file(
                    "Web",
                    Board("Orders [wide]", Button("pay", "Card [wide]")),
                    Board("Card [wide]", Button("done")),
                ),
                file("Phone 1", Board("Orders [narrow]", Button("pay @navigate: Card"))),
                file("Phone 2", Board("Card [narrow]", Button("done"))),
            )
        design.faults().shouldBeEmpty()
        design.generated().links.shouldContain("Orders: `pay` → `Card` ([narrow] [wide])")
    }

    @Test
    fun `a link of a name goes to a screen of another page of its file 1`() {
        fun orders(button: (width: String) -> Button): List<Board> =
            listOf("wide", "narrow").map { Board("Orders [$it]", button(it)) }
        val card: List<Board> =
            listOf("wide", "narrow").map { width ->
                Board("Card [$width]", Button("done", "Card · Receipt [$width]"))
            }
        val receipt: List<Board> =
            listOf("wide", "narrow").map { Board("Card · Receipt [$it]", Button("close")) }
        // The boards of a page have links of the prototype, and the ones of another page a name
        val marked: Design =
            design(file("Shop", orders { Button("pay @navigate: Card") }, card + receipt))
        marked.faults().shouldBeEmpty()
        val native: Design =
            design(file("Shop", orders { Button("pay", "Card [$it]") } + card + receipt))
        native.faults().shouldBeEmpty()
        val screens: PenpotGeneratedScreens = marked.generated()
        screens.links.shouldContainExactlyInAnyOrder(
            "Orders: `pay` → `Card` ([narrow] [wide])",
            "Card: `done` → `Card · Receipt` ([narrow] [wide])",
        )
        differences(screens.files, native.generated().files).shouldBeEmpty()
        design(file("Shop", orders { Button("pay @navigate: Refunds") }, card + receipt))
            .faults()
            .first()
            .shouldContain("no file of the design has a screen named `Refunds`")
    }

    @Test
    fun `a layer inside a copy and a hotspot have links too 1`() {
        val label: Design = home(Button("pay", label = "label @navigate: Card"))
        label.faults().shouldBeEmpty()
        label.generated().links.shouldContainExactly("Home: `pay` → `Card` ([narrow] [wide])")
        val hotspot: Design = home(Button("pay"), hotspot = "hotspot-pay @navigate: Card")
        hotspot.faults().shouldBeEmpty()
        hotspot.generated().links.shouldBe(label.generated().links)
    }

    @Test
    fun `a layer has the link of its main until the copy has another name 1`() {
        // The label of the main has the link, and the copies take it
        val inherited: Design =
            home(Button("pay"), library = library(label = "label @navigate: Card"))
        inherited.faults().shouldBeEmpty()
        inherited.generated().links.shouldContain("Home: `pay` → `Card` ([narrow] [wide])")
        val renamed: Design =
            home(
                Button("pay", label = "label", isRenamed = true),
                library = library(label = "label @navigate: Card"),
            )
        renamed.faults().shouldBeEmpty()
        renamed.generated().links.shouldContainExactly("Card: `done` → `Card` ([narrow] [wide])")
    }

    @Test
    fun `the annotation of a main links the copies without a link of their own 1`() {
        val library: String =
            library(annotation = """@clickable: button\n@navigate: Card""", label = "label")
        val design: Design = home(Button("pay"), Button("back @navigate: Home"), library = library)
        design.faults().shouldBeEmpty()
        design
            .generated()
            .links
            .shouldContainExactlyInAnyOrder(
                "Home: `pay` → `Card` ([narrow] [wide])",
                "Home: `back` → `Home` ([narrow] [wide])",
                "Card: `done` → `Card` ([narrow] [wide])",
            )
        home(
                Button("pay @clickable: button"),
                library = library(annotation = "@navigate: Card", label = "label"),
            )
            .faults()
            .first()
            .shouldBe(
                "Actions / button: it is `@navigate: Card`, and the component isn't clickable: add " +
                    "the line `@clickable`, or `@clickable: button`, to its annotation, or write " +
                    "the link in the name of the layer that is clicked"
            )
    }

    @Test
    fun `an overlay is a target with its kind or without it 1`() {
        listOf("Share", "Share (dialog)", "Share (sheet)").forEach { target ->
            val design: Design =
                design(
                    file(
                        "Home",
                        Board("Home [wide]", Button("share @navigate: $target")),
                        Board("Home [narrow]", Button("share @navigate: $target")),
                    ),
                    file(
                        "Overlays",
                        Board("Share (dialog) [wide]", Button("done")),
                        Board("Share (sheet) [narrow]", Button("done")),
                    ),
                )
            design.faults().shouldBeEmpty()
            design
                .generated()
                .links
                .shouldContain("Home: `share` → `Share (overlay)` ([narrow] [wide])")
        }
    }

    @Test
    fun `a target that no file has is a fault of its layer 1`() {
        val fault =
            "`row › pay` has `@navigate: %s`, which goes nowhere: no file of the design has a "
        home(Button("pay @navigate: Refunds"))
            .faults()
            .shouldContainExactly(
                listOf("narrow", "wide").map {
                    "Home [$it]: " +
                        fault.format("Refunds") +
                        "screen named `Refunds`, so write the name of its board, without its width"
                }
            )
        home(Button("pay @navigate: card"))
            .faults()
            .first()
            .shouldBe(
                "Home [narrow]: ${fault.format("card")}screen named `card`: did you mean " +
                    "`@navigate: Card`?"
            )
        home(Button("pay @navigate: Card [wide]"))
            .faults()
            .first()
            .shouldBe(
                "Home [narrow]: `row › pay` has `@navigate: Card [wide]`, which has a width, and a link " +
                    "goes to the screen at both: write `@navigate: Card`"
            )
        home(Button("pay @navigate"))
            .faults()
            .first()
            .shouldContain(
                "`row › pay` has `@navigate`, which has no screen: write the name of the one"
            )
        // The code is generated, and the click only has no link
        home(Button("pay @navigate: Refunds")).generated().run {
            // The target that nothing has fails a strict generation, as a fault of the links
            violations.map { it.rule }.distinct().shouldContain(PenpotScreenRule.Links)
            generated.keys.shouldBe(setOf("Card", "Home"))
            // Its fault is the target that nothing has, not a click without link nor mark
            unlinked.shouldContainExactly("Card: `done` `onClick` ([narrow] [wide])")
        }
    }

    @Test
    fun `a target that lacks the suffix of a width is a fault that says it 1`() {
        design(
                file(
                    "Home",
                    Board("Home [wide]", Button("pay @navigate: Refunds")),
                    Board("Home [narrow]", Button("pay @navigate: Refunds")),
                ),
                file("Payments", Board("Refunds", Button("done"))),
            )
            .faults()
            .first()
            .shouldBe(
                "Home [narrow]: `row › pay` has `@navigate: Refunds`, which goes nowhere: the board " +
                    "`Refunds` of `Payments` has no suffix of a width, so it isn't a screen: name " +
                    "it as `Refunds [narrow]` or `[wide]`"
            )
    }

    @Test
    fun `a target with boards in two files is a fault that says them 1`() {
        design(
                file(
                    "Home",
                    Board("Home [wide]", Button("pay @navigate: Card")),
                    Board("Home [narrow]", Button("pay @navigate: Card")),
                ),
                file("Orders", Board("Card [wide]", Button("done"))),
                file(
                    "Payments",
                    Board("Card [wide]", Button("done")),
                    Board("Card [narrow]", Button("done")),
                ),
            )
            .faults()
            .shouldContain(
                "Home [narrow]: `row › pay` has `@navigate: Card`, which goes nowhere: there are several " +
                    "boards with that name, `Card [wide]` in `Orders` and `Card [wide]` in " +
                    "`Payments`, so rename one"
            )
    }

    @Test
    fun `a link of the prototype wins over the one of a name 1`() {
        fun both(target: String): Design =
            design(
                file(
                    "All",
                    Board("Home [wide]", Button("pay @navigate: $target", "Card [wide]")),
                    Board("Home [narrow]", Button("pay @navigate: $target", "Card [narrow]")),
                    Board("Card [wide]", Button("done")),
                    Board("Card [narrow]", Button("done")),
                )
            )
        both("Card").faults().shouldBeEmpty()
        val other: Design = both("Home")
        other
            .faults()
            .shouldContainExactly(
                listOf("narrow", "wide").map {
                    "Home [$it]: `pay` links to `Card` in the prototype and to `Home` with " +
                        "`@navigate`, and the code goes to the first one: leave one"
                }
            )
        other.generated().run {
            drawingViolations.shouldBeEmpty()
            links.shouldContainExactly("Home: `pay` → `Card` ([narrow] [wide])")
        }
    }

    @Test
    fun `two links of a name are a fault 1`() {
        home(Button("pay @navigate: Card @navigate: Home"))
            .faults()
            .first()
            .shouldBe("Home [narrow]: `pay` links to `Card` and `Home`: leave one")
    }

    @Test
    fun `a link on a board is its click 1`() {
        val home: Design = home(Button("pay"), row = "row @navigate: Card")
        home.faults().shouldBeEmpty()
        home.generated().links.shouldContain("Home: `row` → `Card` ([narrow] [wide])")
    }

    @Test
    fun `a board inside a main with a link is clicked as one with a click 1`() {
        fun component(name: String, more: String): String =
            """
            {
              "name": "header", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 40,
              "children": [
                {
                  "name": "$name", "type": "frame", "layout": "flex", "layoutFlexDir": "row", $more
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 40,
                  "children": [$MainLabel]
                }
              ]
            }
            """
        fun generated(name: String, more: String = ""): PenpotGeneratedComponents =
            components(
                """{ "components": { "Bars / header": [{ "root": ${component(name, more)} }] } }"""
            )
        val marked: PenpotGeneratedComponents = generated("back @navigate: Home")
        marked.drawingViolations.shouldBeEmpty()
        val native: PenpotGeneratedComponents = generated("back", """"interactions": ["click"],""")
        fun files(components: PenpotGeneratedComponents): Map<String, String> =
            components.files.associate { it.fileName to it.content }
        differences(files(marked), files(native)).shouldBeEmpty()
        generated("back @navigate:")
            .drawingViolations
            .map { it.message }
            .shouldContainExactly(
                "the layer `back`: the name of the layer has `@navigate`, which has no screen: " +
                    "write the name of the one that it goes to, as `@navigate: Payments · Card`"
            )
    }

    @Test
    fun `the notice of a screen under construction has the links to other files 1`() {
        val boards: List<String> =
            listOf("wide", "narrow").map { width ->
                """
                {
                  "screen": "Home", "width": "$width", "file": "Home", "marks": ["@under-construction"],
                  "root": {
                    "name": "Home [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                    "width": 390, "height": 844,
                    "children": [{
                      "name": "pay", "type": "frame", "width": 80, "height": 40,
                      "interactions": [${PenpotScreenLinks.interaction("@navigate: Share")}]
                    }]
                  }
                },
                {
                  "screen": "Share (${if (width == "wide") "dialog" else "sheet"})", "width": "$width",
                  "file": "Overlays", "root": { "name": "Share", "type": "frame" }
                }
                """
            }
        val notice =
            """
            {
              "name": "notice", "type": "frame",
              "copy": { "component": "Feedback / notice", "annotation": "@under-construction" },
              "children": [{
                "name": "destinations[]", "type": "frame",
                "children": [{
                  "name": "destination", "type": "frame", "copy": { "component": "Actions / button" },
                  "children": [{ "name": "label", "type": "text", "text": "Go" }]
                }]
              }]
            }
            """
        PenpotUnderConstruction.reduced(
                """{ "screens": [${boards.joinToString()}], "notices": ["Feedback / notice"], "components": { "Feedback / notice": [$notice] } }"""
            )
            .shouldContain(""""text":"Share"}],"interactions":[{"action":"navigate"""")
    }

    // region design

    /** The lines of the generated [files] that the [others] don't have, and the other way round. */
    private fun differences(files: Map<String, String>, others: Map<String, String>): List<String> =
        (files.keys + others.keys).flatMap { file ->
            val lines: List<String> = files[file].orEmpty().lines()
            val otherLines: List<String> = others[file].orEmpty().lines()
            if (lines == otherLines) emptyList()
            else listOf(file) + (lines - otherLines.toSet()) + (otherLines - lines.toSet())
        }

    /** A copy of the button, by its layer name, that goes to the board [link] in the prototype. */
    private class Button(
        val name: String,
        val link: String? = null,
        /** The name of the label in the copy, null for the one of its main. */
        val label: String? = null,
        val isRenamed: Boolean = false,
    )

    private class Board(
        val name: String,
        vararg val buttons: Button,
        /** The name of a layer over the first button. */
        val hotspot: String? = null,
        /** The name of the board with the buttons. */
        val row: String = "row",
    )

    private class Design(val files: List<String>, val library: String) {

        private val screens: String =
            PenpotScreensExtractor.extract(
                screenFiles = files.map { PenpotScreensExtractor.Source(it) },
                libraryFile = library,
                image = { ByteArray(0) },
            )

        private val design =
            PenpotDesign(
                tokens = Tokens,
                components = PenpotComponents.extract(library),
                screens = screens,
                config = Config,
                customMarks = emptySet(),
            )

        fun generated(): PenpotGeneratedScreens =
            design.screens(PenpotUnderConstruction.reduced(screens), design.components(), null)

        fun faults(): List<String> =
            PenpotDesignCheck.check(design, screens, hasStrings = false, tokens = { emptyList() })
                .faults
                .filter { it.rule != PenpotScreenRule.Navigation.name }
                .map { "${it.owner}: ${it.message}" }
    }

    private fun design(vararg files: String, library: String = library()): Design =
        Design(files.toList(), library)

    /** `Home`, with the [buttons], and `Card`, in another file. */
    private fun home(
        vararg buttons: Button,
        hotspot: String? = null,
        row: String = "row",
        library: String = library(),
    ): Design =
        design(
            file(
                "Home",
                Board("Home [wide]", *buttons, hotspot = hotspot, row = row),
                Board("Home [narrow]", *buttons, hotspot = hotspot, row = row),
            ),
            file(
                "Payments",
                Board("Card [wide]", Button("done")),
                Board("Card [narrow]", Button("done")),
            ),
            library = library,
        )

    private fun library(
        annotation: String = "@clickable: button",
        label: String = "label",
    ): String =
        """
        {
          "name": "Library",
          "data": {
            "components": {
              "c-button": {
                "name": "button", "path": "Actions", "annotation": "$annotation",
                "mainInstanceId": "m-button", "mainInstancePage": "p"
              }
            },
            "pagesIndex": { "p": { "name": "Library", "objects": {
              "$Root": { "shapes": ["m-button"] },
              "m-button": {
                "id": "m-button", "name": "button", "componentId": "c-button", "mainInstance": true,
                $Hugs, "shapes": ["m-label"]
              },
              "m-label": { "id": "m-label", "name": "$label", $Label }
            } } }
          }
        }
        """

    /** A Penpot file whose [boards] are in one page. */
    private fun file(name: String, vararg boards: Board): String = file(name, boards.toList())

    /** A Penpot file with the boards of each one of its [pages]. */
    private fun file(name: String, vararg pages: List<Board>): String {
        val indexed: String =
            pages
                .mapIndexed { index, boards -> """"p$index": ${page("Page $index", boards)}""" }
                .joinToString()
        return """{ "name": "$name", "data": { "pagesIndex": { $indexed } } }"""
    }

    private fun page(name: String, boards: List<Board>): String {
        val objects: List<String> = boards.flatMap { board ->
            val id: String = id(board.name)
            val copies: List<String> = board.buttons.indices.map { "$id-$it" }
            val hotspots: List<String> =
                listOfNotNull("$id-hotspot".takeIf { board.hotspot != null })
            listOf(
                """
                "$id": {
                  "id": "$id", "name": "${board.name}", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "fix", "layoutItemVSizing": "fix", "x": 0, "y": 0, "width": 390, "height": 844,
                  "shapes": [${(listOf("$id-row") + hotspots).joinToString { "\"$it\"" }}]
                }
                """,
                """
                "$id-row": {
                  "id": "$id-row", "name": "${board.row}", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 80,
                  "shapes": [${copies.joinToString { "\"$it\"" }}]
                }
                """,
                """
                "$id-hotspot": {
                  "id": "$id-hotspot", "name": "${board.hotspot}", "type": "rect", "layoutItemAbsolute": true,
                  "x": 0, "y": 0, "width": 10, "height": 10
                }
                """,
            ) +
                board.buttons.zip(copies).flatMap { (button, copy) ->
                    val link: String =
                        if (button.link == null) ""
                        else
                            """"interactions": [{ "eventType": "click", "actionType": "navigate", "destination": "${id(button.link)}" }],"""
                    val touched: String =
                        if (button.isRenamed) """"touched": ["name-group"],""" else ""
                    listOf(
                        """
                        "$copy": {
                          "id": "$copy", "name": "${button.name}", "componentId": "c-button",
                          "shapeRef": "m-button", $link $Hugs, "shapes": ["$copy-label"]
                        }
                        """,
                        """
                        "$copy-label": {
                          "id": "$copy-label", "name": "${button.label ?: "label"}", "shapeRef": "m-label", $touched $Label
                        }
                        """,
                    )
                }
        }
        val shapes: String = boards.joinToString { "\"${id(it.name)}\"" }
        return """
            {
              "name": "$name",
              "objects": { "$Root": { "shapes": [$shapes] }, ${objects.joinToString()} }
            }
            """
    }

    private fun id(board: String): String = PenpotDesignJson.slug(board)

    private fun components(json: String): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                tokens = PenpotTokens.parse(Tokens),
                config = Config,
            )
            .generate()

    // endregion

    private companion object {
        const val Root: String = "00000000-0000-0000-0000-000000000000"

        const val Hugs: String =
            """"type": "frame", "layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "auto",
            "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 40"""

        const val Label: String =
            """"type": "text", "growType": "auto-width", "layoutItemHSizing": "auto",
            "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 20,
            "appliedTokens": { "fill": "color.ink", "typography": "type.body" },
            "content": { "type": "root", "children": [{ "type": "paragraph", "children": [{ "text": "Go" }] }] }"""

        const val MainLabel: String =
            """
            {
              "name": "label", "type": "text", "text": "Go", "growType": "auto-width",
              "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 20,
              "appliedTokens": { "fill": "color.ink", "typography": "type.body" }
            }
            """

        val Config =
            PenpotComponentsConfig(packageName = "com.example.design", themeName = "Sample")

        const val Tokens: String =
            """
            {
              "base": {
                "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "768" } },
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#102030" } },
                "type": {
                  "body": {
                    "${'$'}type": "typography",
                    "${'$'}value": {
                      "fontFamilies": ["Sample"], "fontSizes": "14", "fontWeights": "400",
                      "lineHeights": "1.4", "letterSpacing": "0"
                    }
                  }
                }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
