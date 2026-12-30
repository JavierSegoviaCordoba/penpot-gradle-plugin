package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** A library and the files of its screens, with clicked buttons, as Penpot saves them. */
internal object ClickedDesignFixture {

    /** The lines of the generated [files] that the [others] don't have, and the other way round. */
    fun differences(files: Map<String, String>, others: Map<String, String>): List<String> =
        (files.keys + others.keys).flatMap { file ->
            val lines: List<String> = files[file].orEmpty().lines()
            val otherLines: List<String> = others[file].orEmpty().lines()
            if (lines == otherLines) emptyList()
            else listOf(file) + (lines - otherLines.toSet()) + (otherLines - lines.toSet())
        }

    /** A copy of the button, by its layer name, that goes to the board [link] in the prototype. */
    class Button(
        val name: String,
        val link: String? = null,
        /** The name of the label in the copy, null for the one of its main. */
        val label: String? = null,
        val isLabelHidden: Boolean = false,
        val says: PenpotFacts = PenpotFacts.None,
        val labelSays: PenpotFacts = PenpotFacts.None,
    )

    class Board(
        val name: String,
        vararg val buttons: Button,
        /** The name of a layer over the first button. */
        val hotspot: String? = null,
        val says: PenpotFacts = PenpotFacts.None,
        val hotspotSays: PenpotFacts = PenpotFacts.None,
        val rowSays: PenpotFacts = PenpotFacts.None,
    )

    class Design(
        val files: List<String>,
        val library: String,
        val allowsMissing: Boolean = false,
    ) {

        private val screens: JsonObject =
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
            )

        fun generated(): PenpotGeneratedScreens =
            design.screens(
                PenpotUnderConstruction.reduced(screens),
                design.components(),
                null,
                allowsMissing = allowsMissing,
            )

        fun checked(): PenpotCheckedDesign =
            PenpotDesignCheck.check(
                design,
                screens,
                hasStrings = false,
                allowsMissing = allowsMissing,
                tokens = { emptyList() },
            )

        /** Every fault of the check, as `Orders: message`. */
        fun faults(): List<String> = checked().faults.map { "${it.owner}: ${it.message}" }

        /** The faults of the navigation only. */
        fun navigation(): List<String> =
            checked()
                .faults
                .filter { it.rule == PenpotScreenRule.Navigation.name }
                .map { "${it.owner}: ${it.message}" }

        /** The faults that are not of the navigation. */
        fun otherFaults(): List<String> =
            checked()
                .faults
                .filter { it.rule != PenpotScreenRule.Navigation.name }
                .map { "${it.owner}: ${it.message}" }
    }

    fun design(
        vararg files: String,
        library: String = library(),
        allowMissing: Boolean = false,
    ): Design = Design(files.toList(), library, allowMissing)

    /**
     * `Orders` with the [buttons], which opens `Payments` in another one; the `Orders` board [says]
     * that it is opened from outside.
     */
    fun orders(
        vararg buttons: Button,
        says: PenpotFacts = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
        allowMissing: Boolean = false,
    ): Design =
        design(
            file(
                "Orders",
                Board("Orders [wide]", *buttons, says = says),
                Board("Orders [narrow]", *buttons, says = says),
            ),
            file(
                "Payments",
                Board(
                    "Payments [wide]",
                    Button("done", says = PenpotFacts(PenpotDestination.Action())),
                    says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                ),
                Board(
                    "Payments [narrow]",
                    Button("done", says = PenpotFacts(PenpotDestination.Action())),
                    says = PenpotFacts(PenpotScreenFact.OpenedFromOutside()),
                ),
            ),
            allowMissing = allowMissing,
        )

    /** `Home`, with the [buttons], and `Card`, in another file. */
    fun home(
        vararg buttons: Button,
        hotspot: PenpotFacts? = null,
        row: PenpotFacts = PenpotFacts.None,
        library: String = library(),
    ): Design {
        fun home(name: String) =
            Board(
                name,
                *buttons,
                hotspot = hotspot?.let { "hotspot-pay" },
                hotspotSays = hotspot ?: PenpotFacts.None,
                rowSays = row,
            )
        return design(
            file(
                "Home",
                home("Home [wide]"),
                home("Home [narrow]"),
            ),
            file(
                "Payments",
                Board("Card [wide]", Button("done")),
                Board("Card [narrow]", Button("done")),
            ),
            library = library,
        )
    }

    fun library(
        says: PenpotFacts = PenpotFacts(PenpotFact.Click()),
        labelSays: PenpotFacts = PenpotFacts.None,
    ): String =
        """
        {
          "name": "Library",
          "data": {
            "components": {
              "c-button": {
                "name": "button", "path": "Actions", ${says(says)},
                "mainInstanceId": "m-button", "mainInstancePage": "p"
              }
            },
            "pagesIndex": { "p": { "name": "Library", "objects": {
              "$Root": { "shapes": ["m-button"] },
              "m-button": {
                "id": "m-button", "name": "button", "componentId": "c-button", "mainInstance": true,
                $Hugs, "shapes": ["m-label"]
              },
              "m-label": { "id": "m-label", "name": "label", ${says(labelSays)}, $Label }
            } } }
          }
        }
        """

    /** A Penpot file whose [boards] are in one page. */
    fun file(name: String, vararg boards: Board): String = file(name, boards.toList())

    /** A Penpot file with the boards of each one of its [pages]. */
    fun file(name: String, vararg pages: List<Board>): String {
        val indexed: String =
            pages
                .mapIndexed { index, boards -> """"p$index": ${page("Page $index", boards)}""" }
                .joinToString()
        return """{ "name": "$name", "data": { "pagesIndex": { $indexed } } }"""
    }

    fun page(name: String, boards: List<Board>): String {
        val objects: List<String> = boards.flatMap { board ->
            val id: String = id(board.name)
            val copies: List<String> = board.buttons.indices.map { "$id-$it" }
            val hotspots: List<String> =
                listOfNotNull("$id-hotspot".takeIf { board.hotspot != null })
            listOf(
                """
                "$id": {
                  "id": "$id", "name": "${board.name}", ${says(board.says)}, "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "fix", "layoutItemVSizing": "fix", "x": 0, "y": 0, "width": 390, "height": 844,
                  "shapes": [${(listOf("$id-row") + hotspots).joinToString { "\"$it\"" }}]
                }
                """,
                """
                "$id-row": {
                  "id": "$id-row", "name": "row", ${says(board.rowSays)}, "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                  "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "x": 0, "y": 0, "width": 80, "height": 80,
                  "shapes": [${copies.joinToString { "\"$it\"" }}]
                }
                """,
                """
                "$id-hotspot": {
                  "id": "$id-hotspot", "name": "${board.hotspot}", ${says(board.hotspotSays)}, "type": "rect", "layoutItemAbsolute": true,
                  "x": 0, "y": 0, "width": 10, "height": 10
                }
                """,
            ) +
                board.buttons.zip(copies).flatMap { (button, copy) ->
                    val link: String =
                        if (button.link == null) ""
                        else
                            """"interactions": [{ "eventType": "click", "actionType": "navigate", "destination": "${id(button.link)}" }],"""
                    val hidden: String = if (button.isLabelHidden) """"hidden": true,""" else ""
                    listOf(
                        """
                        "$copy": {
                          "id": "$copy", "name": "${button.name}", ${says(button.says)}, "componentId": "c-button",
                          "shapeRef": "m-button", $link $Hugs, "shapes": ["$copy-label"]
                        }
                        """,
                        """
                        "$copy-label": {
                          "id": "$copy-label", "name": "${button.label ?: "label"}", "shapeRef": "m-label", ${says(button.labelSays)}, $hidden $Label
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

    fun id(board: String): String = PenpotDesignJson.slug(board)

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

    val Config = PenpotComponentsConfig(packageName = "com.example.design", themeName = "Sample")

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
