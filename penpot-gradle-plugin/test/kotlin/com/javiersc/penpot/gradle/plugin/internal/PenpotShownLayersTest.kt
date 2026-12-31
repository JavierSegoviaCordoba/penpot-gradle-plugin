package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class PenpotShownLayersTest {

    @Test
    fun `a copy that shows a layer that its variant hides is reported with the variant that has it 1`() {
        mismatches(detail = "no", isShown = false).shouldBeEmpty()
        mismatches(detail = "yes", isShown = true).shouldBeEmpty()
        mismatches(detail = "no", isShown = true)
            .distinct()
            .shouldContainExactly(
                "`alerts › caption` is hidden in its variant of `Lists / row`, so the code doesn't " +
                    "draw it: use the variant `detail=yes`, which has it"
            )
    }

    @Test
    fun `a text drawn on more lines than its component has is reported 1`() {
        mismatches(detail = "yes", isShown = true, lines = 1).shouldBeEmpty()
        mismatches(detail = "yes", isShown = true, lines = 2)
            .distinct()
            .shouldContainExactly(
                "`alerts › title` is drawn on 2 lines, and it has 1 at most in `Lists / " +
                    "row`, so the code cuts it: write less, or give more lines to that text of " +
                    "the copy, as `room.lines: 2`"
            )
    }

    @Test
    fun `a text has the lines of its own variant, and not the ones of another one 1`() {
        fun most(detail: String): Int = if (detail == "yes") 1 else 3
        mismatches(detail = "no", isShown = false, lines = 3, most = ::most).shouldBeEmpty()
        mismatches(detail = "yes", isShown = true, lines = 3, most = ::most)
            .distinct()
            .single()
            .shouldContain("is drawn on 3 lines, and it has 1 at most")
    }

    /** [most] is the most lines of the title of the variant of a `detail`. */
    private fun mismatches(
        detail: String,
        isShown: Boolean,
        lines: Int = 1,
        most: (String) -> Int = { 1 },
    ): List<String> {
        val components: PenpotGeneratedComponents =
            PenpotComponentGenerator(
                    sources =
                        PenpotComponents.parse(
                            """{ "components": { "Lists / row": [${main("no", most)}, ${main("yes", most)}] } }"""
                        ),
                    tokens = PenpotTokens.parse(Tokens),
                    config =
                        PenpotComponentsConfig(
                            packageName = "com.example.design",
                            themeName = "Sample",
                        ),
                )
                .generate()
        components.drawingViolations.shouldBeEmpty()
        val copy: String =
            row("alerts", detail, isShown, """"layoutItemHSizing": "fill"""", lines = lines)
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
        val mains: List<String> =
            listOf("no", "yes").map { row("Lists / row", it, it == "yes", """"width": 300""") }
        return PenpotScreensGenerator(
                screens =
                    parsed(
                        """{ "screens": [${screens.joinToString()}], "components": { "Lists / row": [${mains.joinToString()}] }, "images": {} }"""
                    ),
                tokensJson = Tokens,
                apis = components.apis,
                packageName = "com.example.design",
                themeName = "Sample",
            )
            .generate()
            .also { it.drawingViolations.shouldBeEmpty() }
            .mismatches
            .map { it.message }
    }

    private fun main(detail: String, most: (String) -> Int): String =
        """{ "properties": { "detail": "$detail" }, "root": ${row("row", detail, detail == "yes", Sizes, most = most(detail))} }"""

    private fun row(
        name: String,
        detail: String,
        isShown: Boolean,
        sizes: String,
        /** The most lines of the title of a main, null for a copy. */
        most: Int? = null,
        lines: Int = 1,
    ): String {
        val copy: String =
            if (most != null) ""
            else
                """"copy": { "component": "Lists / row", "group": "Lists", "properties": { "detail": "$detail" } },"""
        fun text(
            name: String,
            isHidden: Boolean,
            lines: Int = 1,
            says: PenpotFacts = PenpotFacts.None,
        ): String =
            """
            {
              ${if (lines > 1) """"lines": $lines,""" else ""}
              "name": "$name", ${says(says)}, "type": "text", "text": "Some $name", "hidden": $isHidden,
              "width": 300, "height": 20, "growType": "auto-height",
              "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
              "appliedTokens": { "fill": "color.text", "typography": "type.body" }
            }
            """
        val title: PenpotFacts =
            if (most == null) PenpotFacts.None else PenpotFacts(PenpotFact.Lines(most))
        return """
            {
              "name": "$name", "type": "frame", "height": 40, $copy $sizes,
              "layout": "flex", "layoutFlexDir": "column", "layoutItemVSizing": "auto",
              "children": [${text("title", false, lines, title)}, ${text("caption", !isShown)}]
            }
            """
    }

    internal companion object {
        const val Sizes: String = """"width": 300, "layoutItemHSizing": "fill""""

        const val Tokens: String =
            """
            {
              "base": {
                "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "768" } },
                "color": { "text": { "${'$'}type": "color", "${'$'}value": "#102030" } },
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
