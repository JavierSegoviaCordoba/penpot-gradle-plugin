package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class PenpotItemSizesTest {

    @Test
    fun `the cells of a row take the widths that its copies give them 1`() {
        val narrow: String =
            """"changed": ["size"], "layoutItemHSizing": "fix", "appliedTokens": { "width": "size.cell" }"""
        val fill: String = """"layoutItemHSizing": "fill""""
        val widths: Set<PenpotSizedList> = sized(fill, narrow, narrow)
        widths.shouldBe(setOf(PenpotSizedList("Lists / row", "cells[]")))
        sized(fill, fill, fill).shouldBeEmpty()

        with(components(widths).files.single { it.fileName.endsWith("Row.kt") }.content) {
            shouldContain(
                "    cellModifier: @Composable RowScope.(index: Int) -> Modifier = " +
                    "{ Modifier.weight(1f) },\n"
            )
            shouldContain("cells.forEachIndexed { index, each ->")
            shouldContain("modifier = Modifier.then(cellModifier(index)),")
            shouldContain("import androidx.compose.foundation.layout.RowScope\n")
        }
        components(emptySet()).files.forEach { it.content.shouldNotContain("cellModifier") }

        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens = parsed(screens(fill, narrow, narrow)),
                    tokensJson = Tokens,
                    apis = components(widths).apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBeEmpty()
        generated.mismatches.shouldBeEmpty()
        generated.files
            .getValue("HomeScreen.kt")
            .shouldContain(
                "cellModifier = { index -> when (index) { 0 -> Modifier.weight(1f); " +
                    "else -> Modifier.width(SampleTheme.size.cell) } },"
            )
    }

    @Test
    fun `the items of a row that hugs them share its width if its copies fill it 1`() {
        val fill: String = """"layoutItemHSizing": "fill""""
        val hugs: String = Row.replace(fill, """"layoutItemHSizing": "auto"""")
        val widths: Set<PenpotSizedList> =
            PenpotItemSizes.inScreens(
                screens = parsed(screens(fill, fill)),
                components = PenpotComponents.parse("""{ "components": { $hugs, $Cell } }"""),
            )
        widths.shouldBe(setOf(PenpotSizedList("Lists / row", "cells[]")))
        val components: PenpotGeneratedComponents = components(widths, row = hugs)
        with(components.files.single { it.fileName.endsWith("Row.kt") }.content) {
            shouldContain(
                "    cellModifier: (@Composable RowScope.(index: Int) -> Modifier)? = null,\n"
            )
            shouldContain(".then(if (cellModifier == null) Modifier else Modifier.weight(1f))")
            shouldContain(".then(cellModifier?.invoke(this, index) ?: Modifier)")
        }
        fun screen(sizing: String): String =
            PenpotScreensGenerator(
                    screens = parsed(screens(sizing, sizing)),
                    tokensJson = Tokens,
                    apis = components.apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
                .files
                .getValue("HomeScreen.kt")
        screen(fill).shouldContain("cellModifier = { Modifier.weight(1f) },")
        screen(""""layoutItemHSizing": "auto"""").shouldNotContain("cellModifier")
    }

    @Test
    fun `the items that a variant hugs and another fills have one modifier 1`() {
        fun variant(width: String, sizing: String): String =
            Row.substringAfter("[{")
                .substringBeforeLast("}]")
                .replace(""""properties": {}""", """"properties": { "width": "$width" }""")
                .replace(""""layoutItemHSizing": "fill"""", """"layoutItemHSizing": "$sizing"""")
                .let { "{$it}" }
        val row = """"Lists / row": [${variant("fill", "fill")}, ${variant("hug", "auto")}]"""
        val components: PenpotGeneratedComponents =
            components(setOf(PenpotSizedList("Lists / row", "cells[]")), row = row)
        with(components.files.single { it.fileName.endsWith("Row.kt") }.content) {
            shouldContain(
                "    cellModifier: (@Composable RowScope.(index: Int) -> Modifier)? = null,\n"
            )
            shouldContain(".then(cellModifier?.invoke(this, index) ?: Modifier)")
            shouldContain(".then(cellModifier?.invoke(this, index) ?: Modifier.weight(1f))")
        }
        fun screen(width: String, main: String, sizing: String): String {
            fun copy(sizing: String): String =
                row(List(3) { """"layoutItemHSizing": "$sizing"""" })
                    .replace(
                        """"component": "Lists / row",""",
                        """"component": "Lists / row", "properties": { "width": "$width" },""",
                    )
            return PenpotScreensGenerator(
                    screens =
                        parsed(
                            """
                        {
                          "screens": [{
                            "name": "Home [narrow]", "screen": "Home", "width": "narrow",
                            "root": {
                              "name": "Home [narrow]", "type": "frame", "width": 390, "height": 800,
                              "layout": "flex", "layoutFlexDir": "column",
                              "children": [${copy(sizing)}]
                            }
                          }],
                          "components": { "Lists / row": [${copy(main)}] }, "images": {}
                        }
                        """
                        ),
                    tokensJson = Tokens,
                    apis = components.apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
                .files
                .getValue("HomeScreen.kt")
        }
        // The widths of its variant, and others
        screen("fill", main = "fill", sizing = "fill").shouldNotContain("cellModifier")
        screen("hug", main = "auto", sizing = "auto").shouldNotContain("cellModifier")
        screen("fill", main = "fill", sizing = "auto").shouldContain("cellModifier = { Modifier },")
        screen("hug", main = "auto", sizing = "fill")
            .shouldContain("cellModifier = { Modifier.weight(1f) },")
    }

    private fun sized(vararg sizings: String): Set<PenpotSizedList> =
        PenpotItemSizes.inScreens(
            screens = parsed(screens(*sizings)),
            components = PenpotComponents.parse("""{ "components": { $Row, $Cell } }"""),
        )

    private fun components(
        widths: Set<PenpotSizedList>,
        row: String = Row,
    ): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources = PenpotComponents.parse("""{ "components": { $row, $Cell } }"""),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
                screenSizedLists = widths,
            )
            .generate()
            .also { it.drawingViolations.shouldBeEmpty() }

    /** A screen of each width with a copy of the row, whose cells have [sizings]. */
    private fun screens(vararg sizings: String): String {
        val copy: String = row(sizings.toList())
        val screens: List<String> =
            listOf("narrow" to 390, "wide" to 1440).map { (width, size) ->
                """
            {
              "name": "Home [$width]", "screen": "Home", "width": "$width",
              "root": {
                "name": "Home [$width]", "type": "frame", "width": $size, "height": 800,
                "layout": "flex", "layoutFlexDir": "column", "children": [$copy]
              }
            }
            """
            }
        // The mains of the screens file don't have the sizes of their layers
        val main: String = row(List(3) { """"width": 100""" })
        return """{ "screens": [${screens.joinToString()}], "components": { "Lists / row": [$main] }, "images": {} }"""
    }

    private fun row(sizings: List<String>): String {
        val cells: List<String> = sizings.mapIndexed { index, sizing ->
            """
            {
              "name": "cell ${index + 1}", "type": "frame", "layoutItemVSizing": "auto", $sizing,
              "copy": { "component": "Lists / cell", "group": "Lists" }
            }
            """
        }
        return """
            {
              "name": "row", "type": "frame",
              "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
              "copy": { "component": "Lists / row", "group": "Lists" },
              "children": [{
                "name": "cells[]", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                "children": [${cells.joinToString()}]
              }]
            }
            """
    }

    private companion object {
        const val Cell: String =
            """
            "Lists / cell": [{
              "properties": {},
              "root": {
                "name": "cell", "type": "frame", "width": 100, "height": 20,
                "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "auto"
              }
            }]
            """

        const val Row: String =
            """
            "Lists / row": [{
              "properties": {},
              "root": {
                "name": "row", "type": "frame", "width": 300, "height": 20,
                "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                "children": [{
                  "name": "cells[]", "type": "frame", "width": 300, "height": 20,
                  "layout": "flex", "layoutFlexDir": "row",
                  "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                  "children": [{
                    "name": "cell 1", "type": "frame", "component": "Lists / cell",
                    "componentKind": "component", "width": 300, "height": 20,
                    "layoutItemHSizing": "fill", "layoutItemVSizing": "auto"
                  }]
                }]
              }
            }]
            """

        const val Tokens: String =
            """
            {
              "base": {
                "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "768" } },
                "size": { "cell": { "${'$'}type": "sizing", "${'$'}value": "96" } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
