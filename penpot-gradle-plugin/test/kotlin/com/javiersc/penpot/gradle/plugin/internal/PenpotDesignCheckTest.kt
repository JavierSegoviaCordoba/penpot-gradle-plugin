package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.serialization.json.JsonObject

/** The check of the files of a design, whose boards under construction are read whole. */
internal class PenpotDesignCheckTest {

    private val root: String = "00000000-0000-0000-0000-000000000000"

    private val tokens: String =
        """
        {
          "base": {
            "color": {
              "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" },
              "accent": { "${'$'}type": "color", "${'$'}value": "#C8323C" }
            },
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "840" } }
          }
        }
        """

    private fun file(name: String, components: String, shapes: List<String>, objects: String) =
        """
        {
          "name": "$name",
          "data": {
            "components": { $components },
            "pagesIndex": {
              "p": {
                "name": "Screens",
                "objects": { "$root": { "shapes": [${shapes.joinToString { "\"$it\"" }}] }, $objects }
              }
            }
          }
        }
        """

    /** `Inputs / tag`, which follows the rules, and `Inputs / box`, whose [size] has no token. */
    private fun library(size: String = "fix"): String =
        file(
            name = "Library",
            components =
                """
                "c-tag": { "name": "tag", "path": "Inputs", "mainInstanceId": "m-tag", "mainInstancePage": "p" },
                "c-box": { "name": "box", "path": "Inputs", "mainInstanceId": "m-box", "mainInstancePage": "p" }
                """,
            shapes = listOf("m-tag", "m-box"),
            objects =
                """
                "m-tag": {
                  "id": "m-tag", "name": "tag", "type": "frame", "componentId": "c-tag", "mainInstance": true,
                  "layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "auto",
                  "layoutItemVSizing": "auto", "width": 80, "height": 20, "shapes": ["m-line"]
                },
                "m-line": {
                  "id": "m-line", "name": "line", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                  "layoutItemHSizing": "fill", "layoutItemVSizing": "auto", "width": 80, "height": 20, "shapes": [],
                  "fills": [{ "fillColor": "#1c2b33", "fillOpacity": 1 }], "appliedTokens": { "fill": "color.ink" }
                },
                "m-box": {
                  "id": "m-box", "name": "box", "type": "frame", "componentId": "c-box", "mainInstance": true,
                  "layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "$size",
                  "layoutItemVSizing": "$size", "width": 80, "height": 20, "shapes": []
                }
                """,
        )

    private fun copy(id: String, component: String, vararg layers: String): String =
        """
        "$id": {
          "id": "$id", "name": "$component", "type": "frame", "componentId": "c-$component",
          "shapeRef": "m-$component", "layout": "flex", "layoutFlexDir": "row",
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 80, "height": 20,
          "shapes": [${layers.joinToString { "\"$it\"" }}]
        }
        """

    private fun board(
        id: String,
        name: String,
        vararg layers: String,
        says: PenpotFacts = PenpotFacts.None,
    ): String =
        """
        "$id": {
          "id": "$id", "name": "$name", ${says(says)}, "type": "frame", "layout": "flex", "layoutFlexDir": "column",
          "layoutItemHSizing": "fix", "layoutItemVSizing": "auto", "width": 390, "height": 844,
          "shapes": [${layers.joinToString { "\"$it\"" }}]
        }
        """

    private val unfinished =
        PenpotFacts(PenpotScreenFact.UnderConstruction, PenpotScreenFact.OpenedFromOutside())

    /** A board of each width of `Home` under construction, with a fault in several layers. */
    private val screens: String =
        file(
            name = "Shop",
            components = "",
            shapes = listOf("wide", "narrow", "old"),
            objects =
                listOf(
                        board("wide", "Home [wide]", says = unfinished),
                        board(
                            "narrow",
                            "Home [narrow]",
                            "tag",
                            "box",
                            "photo",
                            "link",
                            says = unfinished,
                        ),
                        board("old", "Old cover", "note"),
                        copy("tag", "tag", "tag-line"),
                        copy("box", "box"),
                        """
                        "tag-line": {
                          "id": "tag-line", "name": "line", "type": "frame", "shapeRef": "m-line",
                          "layout": "flex", "layoutFlexDir": "row", "layoutItemHSizing": "fill",
                          "layoutItemVSizing": "auto", "width": 80, "height": 20, "shapes": [],
                          "fills": [{ "fillColor": "#1c2b33", "fillOpacity": 1 }],
                          "shadow": [{
                            "style": "drop-shadow", "color": { "color": "#000000", "opacity": 0.2 },
                            "offsetX": 0, "offsetY": 2, "blur": 4, "spread": 0, "hidden": false
                          }],
                          "appliedTokens": { "fill": "color.ink", "shadow": "shadow.card" },
                          "touched": ["shadow-group"]
                        },
                        "photo": {
                          "id": "photo", "name": "photo", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                          "layoutItemHSizing": "fix", "layoutItemVSizing": "auto", "width": 73, "height": 20, "shapes": []
                        },
                        "link": {
                          "id": "link", "name": "link", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 73, "height": 20, "shapes": [],
                          "interactions": [{ "eventType": "click", "actionType": "navigate", "destination": "old" }]
                        },
                        "note": { "id": "note", "name": "note", "type": "rect", "width": 7, "height": 7 }
                        """,
                    )
                    .joinToString(),
        )

    private fun check(
        library: String = library(),
        screens: String = this.screens,
        app: String? = null,
        width: String? = null,
        tokens: List<String> = emptyList(),
        allowsHandChanges: Boolean = true,
    ): PenpotCheckedDesign {
        val extracted: JsonObject =
            PenpotScreensExtractor.extract(
                screenFiles =
                    listOf(PenpotScreensExtractor.Source(screens, app = app, width = width)),
                libraryFile = library,
                image = { id -> id.encodeToByteArray() },
            )
        val design =
            PenpotDesign(
                tokens = this.tokens,
                components = PenpotComponents.extract(library),
                screens = extracted,
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
        return PenpotDesignCheck.check(
            design = design,
            screens = extracted,
            hasStrings = false,
            allowsHandChanges = allowsHandChanges,
            tokens = { tokens },
        )
    }

    /** Where each fault is, as `Shop: Home [narrow] › photo (Sizes)`. */
    private fun List<PenpotDesignFault>.places(): List<String> = map {
        "${(listOf("${it.app}: ${it.owner}") + it.layer).joinToString(" › ")} (${it.rule})"
    }

    @Test
    fun `every fault is told at once with its file, board, layer and rule 1`() {
        check(tokens = listOf("The Penpot token `ink` has no group"))
            .faults
            .places()
            .shouldContainExactly(
                "Tokens: Tokens (Tokens)",
                "Components: Inputs / box (Sizes)",
                // No component is the notice of the boards under construction
                "Screens: Screens (Blueprint)",
                // The board is under construction, and it is read whole
                "Shop: Home › link (Links)",
                "Shop: Home [narrow] › tag › line (Overrides)",
                "Shop: Home [narrow] › photo (Tokens)",
            )
    }

    @Test
    fun `what only follows from a component with faults is told apart 1`() {
        val checked: PenpotCheckedDesign = check()
        checked.consequences.places().shouldContainExactly("Shop: Home [narrow] › box (Copies)")
        checked.consequences.single().cause.shouldBe("Inputs / box")
        check(library = library(size = "auto")).run {
            consequences.shouldBeEmpty()
            faults.map { it.owner }.toSet().shouldBe(setOf("Screens", "Home", "Home [narrow]"))
        }
    }

    @Test
    fun `the boards without the suffix of a width are listed 1`() {
        check()
            .ignored
            .shouldContainExactly(
                PenpotCheckedBoard(
                    app = "Shop",
                    flow = "old-cover",
                    file = "Shop",
                    name = "Screens › Old cover",
                )
            )
    }

    @Test
    fun `the boards under construction are told 1`() {
        check().run {
            boards.map { it.name }.shouldContainExactly("Home [narrow]", "Home [wide]")
            unfinished.shouldBe(setOf("Home [narrow]", "Home [wide]"))
        }
    }

    @Test
    fun `the report has the counts and each fault with how to fix it 1`() {
        val report: String = check().textReport()
        report.shouldStartWith(
            """
            |Faults: 5. Consequences of them: 1. Boards ignored, without `[wide]` or `[narrow]`: 1
            |
            |Components: 1, in 1 of 2 components
            |  inputs: 1, in 1 of 2 components
            |    Inputs / box: 1 (Sizes 1)
            |
            |Screens: 1
            |  Screens: 1 (Blueprint 1)
            |
            |Shop: 3, in 1 of 2 boards
            |  home: 3, in 1 of 2 boards
            |    Home: 1 (Links 1)
            |    Home [narrow] (under construction): 2 (Overrides 1, Tokens 1)
            |
            |Warnings: the copies change by hand what their component has
            |  1 copy of `Inputs / tag` changes the shadow by hand: put it in the component, or make a variant
            |
            |By rule
            |  Sizes: 1, fixed sizes must be fill, hug or a sizing token
            |"""
                .trimMargin()
        )
        report.shouldContain(
            """
            |Home [narrow] (under construction) (2)
            |  tag › line
            |    - Overrides: `tag › line` changes the shadow of `Inputs / tag`: reset it, or add a variant to the component
            |  photo
            |    - Tokens: `photo`: its width is 73 without a token: apply a sizing token to it: none is 73, and the closest is `breakpoint.wide` (840)
            |"""
                .trimMargin()
        )
        report.shouldContain("Inputs / box (1)\n  - Home [narrow]\n")
        report.shouldContain("Shop (1)\n  - Screens › Old cover\n")
    }

    @Test
    fun `what the copies change by hand is a warning, or a fault if the project says so 1`() {
        val sentence =
            "1 copy of `Inputs / tag` changes the shadow by hand: put it in the component, or make a variant"
        val change = "1 × `line`: main none, copies shadow.card"
        check().run {
            changedByHand.map { it.sentence }.shouldContainExactly(sentence)
            textReport().shouldContain("$sentence (1)\n  - $change\n")
        }
        check(allowsHandChanges = false).run {
            changedByHand.shouldBeEmpty()
            faults
                .filter { it.owner == "Inputs / tag" }
                .map { "${it.rule}: ${it.message}" }
                .shouldContainExactly("Overrides: $sentence. $change")
        }
    }

    @Test
    fun `where a copy puts a layer of its component is a fault, as the code lacks it 1`() {
        val line =
            """"layoutItemHSizing": "fill",
                          "layoutItemVSizing": "auto", "width": 80"""
        screens.shouldContain(line)
        val moved: String = line.replace("fill", "auto").replace("80", "40")
        check(screens = screens.replace(line, moved))
            .of("Overrides")
            .shouldContain(
                "a copy of `Inputs / tag` changes by hand the size of `line` (main: fills the width, copy: has a width of its own), which the code doesn't have: put it in the component, or make a variant"
            )
    }

    @Test
    fun `a minimum size that Penpot ignores is a fault 1`() {
        val tag = """"layoutItemVSizing": "auto", "width": 80, "height": 20, "shapes": ["m-line"]"""
        fun faults(library: String): List<PenpotDesignFault> =
            check(library = library).faults.filter { it.owner == "Inputs / tag" }
        library().shouldContain(tag)
        val least: String =
            tag +
                """, "layoutItemMinH": 48, "appliedTokens": { "layoutItemMinH": "breakpoint.wide" }"""
        faults(library().replace(tag, least))
            .map { "${it.rule}: ${it.message}" }
            .shouldContainExactly(
                "Sizes: `the root board`: it is drawn 20 high, under its minimum height, `breakpoint.wide` (48): Penpot ignores the minimum of a board that hugs its layers, and the app doesn't. Fix its height with that token too, and the app will still make it larger if its layers don't fit, or remove the minimum"
            )
        // It is as high as its layers, over its minimum
        faults(library().replace(tag, least.replace("48", "12"))).shouldBeEmpty()
    }

    @Test
    fun `what the code leaves out by decision is a note and not a fault 1`() {
        val design: PenpotCheckedDesign =
            check(
                screens =
                    screens.replace(
                        """"name": "photo", """,
                        """"name": "photo", "hidden": true, """,
                    )
            )
        design.faults.none { "photo" in it.layer }.shouldBe(true)
        design.notes.shouldBe(
            mapOf(PenpotScreenNotes.HiddenLayers to listOf("Home [narrow]: `photo`"))
        )
        design.summary().shouldContain("  1: ${PenpotScreenNotes.HiddenLayers}\n")
        design.textReport().shouldContain("  - Home [narrow]: `photo`\n")
        check().notes.shouldBe(emptyMap())
    }

    @Test
    fun `the boards of the files of an app are told together with its name 1`() {
        check(app = "store").run {
            boards.map { it.app to it.flow }.toSet().shouldBe(setOf("store" to "store/home"))
            textReport()
                .shouldContain("store: 3, in 1 of 2 boards\n  store/home: 3, in 1 of 2 boards")
        }
    }

    /** The messages of the faults of [rule]. */
    private fun PenpotCheckedDesign.of(rule: String): List<String> =
        faults.filter { it.rule == rule }.map { it.message }

    @Test
    fun `two boards with the same path and one in the file of the other width are faults 1`() {
        check(screens = screens.replace("Old cover", "Home! [narrow]"))
            .of("Boards")
            .shouldContain(
                "`Home [narrow]` and `Home! [narrow]` have the same file, `home/home.narrow.json`: rename one"
            )
        check(width = "narrow")
            .of("Boards")
            .shouldContainExactly(
                "it is in `Shop`, the Penpot file of the `[narrow]` boards: rename it, or move it to the file of its width"
            )
    }

    @Test
    fun `a copy without the last changes of its component is a fault, and its size too 1`() {
        // The layer has another color than the one of its main, and nobody changed it in the copy
        check(screens = screens.replace(""""touched": ["shadow-group"]""", """"touched": []"""))
            .of("Copies")
            .shouldContainExactly(
                "the copies of `Inputs / tag` don't have its last changes: update the library in the Penpot file of the screen"
            )
        val line =
            """"layoutItemVSizing": "auto", "width": 80, "height": 20, "shapes": [],
                          "fills""""
        screens.shouldContain(line)
        check(
                screens =
                    screens
                        .replace(line, line.replace("\"auto\"", "\"fix\"").replace("20", "30"))
                        .replace("shadow-group", "geometry-group")
            )
            .of("Tokens")
            .shouldContain(
                "`line`: its height is 30 without a token: apply a sizing token to it: none is 30, and the closest is `breakpoint.wide` (840)"
            )
    }
}
