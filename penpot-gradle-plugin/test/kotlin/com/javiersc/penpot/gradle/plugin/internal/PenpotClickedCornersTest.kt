package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Whose corners the effects of a click take, in a variant that draws none. */
class PenpotClickedCornersTest {

    @Test
    fun `a layer that is not chosen takes the corners of the chosen one 1`() {
        val tab: String =
            kotlin(property = "selected", drawn = "yes", bare = "no", isSelection = true)
        tab.shouldContain("shape: Shape = RoundedCornerShape(")
        tab.shouldNotContain("RectangleShape")
    }

    @Test
    fun `another kind of the component keeps its own corners 1`() {
        val checkbox: String =
            kotlin(property = "layout", drawn = "pill", bare = "plain", isSelection = false)
        checkbox.shouldContain("RectangleShape")
    }

    /**
     * A clicked component whose variant [drawn] of [property] is a pill and [bare] is nothing. With
     * [isSelection] the first one is the selected one.
     */
    private fun kotlin(
        property: String,
        drawn: String,
        bare: String,
        isSelection: Boolean,
    ): String {
        val facts: List<PenpotFact> =
            listOfNotNull(
                PenpotFact.Click(),
                PenpotFact.Variants(selected = PenpotStateVariant(property, drawn)).takeIf {
                    isSelection
                },
            )
        val json =
            """
            {
              "components": {
                "Inputs / option": [
                  ${variant(property, drawn, facts, Pill, PillTokens)},
                  ${variant(property, bare, facts, "", "")}
                ]
              },
              "images": {}
            }
            """
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                drawings = PenpotComponents.parseDrawings(json),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
            .files
            .single { it.fileName.endsWith("Option.kt") }
            .content
    }

    private fun variant(
        property: String,
        value: String,
        facts: List<PenpotFact>,
        decoration: String,
        tokens: String,
    ): String =
        """
        {
          "properties": { "$property": "$value" },
          ${says(PenpotFacts(facts))},
          "root": {
            "name": "root", "type": "frame", "width": 64, "height": 64, $decoration
            "appliedTokens": { "width": "size.md", "height": "size.md" $tokens }
          }
        }
        """

    private companion object {

        const val Pill: String =
            """
            "r1": 999, "r2": 999, "r3": 999, "r4": 999,
            "fills": [{ "fillColor": "#ffffff", "fillOpacity": 1 }],
            """

        const val PillTokens: String =
            """
            , "fill": "color.paper",
            "r1": "radius.full", "r2": "radius.full", "r3": "radius.full", "r4": "radius.full"
            """

        const val Tokens: String =
            """
            {
              "base": {
                "color": { "paper": { "${'$'}type": "color", "${'$'}value": "#ffffff" } },
                "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "64" } },
                "radius": { "full": { "${'$'}type": "borderRadius", "${'$'}value": "999" } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
