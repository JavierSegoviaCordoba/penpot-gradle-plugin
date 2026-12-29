package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** A `hover` variant of a clicked component is the fill that it has under the pointer. */
class PenpotHoverVariantTest {

    @Test
    fun `the fill of the hover variant is the one under the pointer 1`() {
        val generated: PenpotGeneratedComponents = generated(hover = "color.faded")
        generated.violations.shouldBeEmpty()
        val button: String = generated.button()
        button.shouldContain("hoverColor(clickSource, ")
        button.shouldContain("color.faded")
        // The default of a parameter has no hover: it is out of the click
        button.shouldNotContain("Color = hoverColor")
        button.shouldNotContain("enum class")
    }

    @Test
    fun `without another fill there is nothing to change 1`() {
        generated(hover = "color.ink").button().shouldNotContain("hoverColor")
    }

    private fun PenpotGeneratedComponents.button(): String =
        files.single { it.fileName.endsWith("Button.kt") }.content

    private fun generated(hover: String): PenpotGeneratedComponents {
        val json =
            """
            {
              "components": {
                "Inputs / button": [
                  ${variant("default", "color.ink")},
                  ${variant("hover", hover)}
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
    }

    private fun variant(state: String, fill: String): String =
        """
        {
          "properties": { "state": "$state" },
          "annotation": "@clickable: button",
          "root": {
            "name": "root", "type": "frame", "width": 64, "height": 64,
            "fills": [{ "fillColor": "#000000", "fillOpacity": 1 }],
            "appliedTokens": { "width": "size.md", "height": "size.md", "fill": "$fill" }
          }
        }
        """

    private companion object {

        const val Tokens: String =
            """
            {
              "base": {
                "color": {
                  "ink": { "${'$'}type": "color", "${'$'}value": "#000000" },
                  "faded": { "${'$'}type": "color", "${'$'}value": "#666666" }
                },
                "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "64" } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
