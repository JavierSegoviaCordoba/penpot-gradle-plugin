package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** A component with a `hover` variant is an area where its pictures react to the pointer. */
class PenpotPictureHoverTest {

    @Test
    fun `a picture reacts anywhere over its area 1`() {
        val generated: PenpotGeneratedComponents = generated(hover = "color.faded")
        generated.violations.map { it.toString() }.shouldBeEmpty()
        val button: String = generated.button()
        button.shouldContain(".sampleHoverArea(clickSource)")
        button.shouldContain(".samplePictureHover(shines = true, zooms = true)")
        generated.files
            .single { it.fileName == "SampleDesignHover.kt" }
            .content
            .shouldContain("internal fun Modifier.samplePictureHover")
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
            "appliedTokens": { "width": "size.md", "height": "size.md", "fill": "$fill" },
            "children": [${ComponentPicturesFixture.picture("photo @picture-hover: shine, zoom")}]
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
