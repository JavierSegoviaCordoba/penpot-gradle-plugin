package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ComponentPicturesFixture.saying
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

    @Test
    fun `a copy that says it reacts inside its corners 2`() {
        val json =
            """
            {
              "components": {
                "Media / thumb": [{ "properties": {}, "root": $Thumb }],
                "Cards / trip": [{
                  "properties": {},
                  "root": {
                    "name": "root", "type": "frame", "width": 64, "height": 64,
                    "layout": "flex", "layoutFlexDir": "column",
                    "appliedTokens": { "width": "size.md", "height": "size.md" },
                    "children": [${Copy}]
                  }
                }]
              },
              "images": {}
            }
            """
        val trip: String =
            PenpotComponentGenerator(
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
                .single { it.fileName.endsWith("Trip.kt") }
                .content
        trip.shouldContain(".samplePictureHover(shines = true, zooms = true)")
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
          ${says(PenpotFact.Click())},
          "root": {
            "name": "root", "type": "frame", "width": 64, "height": 64,
            "fills": [{ "fillColor": "#000000", "fillOpacity": 1 }],
            "appliedTokens": { "width": "size.md", "height": "size.md", "fill": "$fill" },
            "children": [${ComponentPicturesFixture.picture("photo").saying(PenpotFact.Hover(listOf(PenpotPictureHover.Shine, PenpotPictureHover.Zoom)))}]
          }
        }
        """

    private companion object {

        const val Thumb: String =
            """
            { "name": "root", "type": "frame", "width": 64, "height": 64,
              "fills": [{ "fillColor": "#000000", "fillOpacity": 1 }],
              "appliedTokens": { "width": "size.md", "height": "size.md", "fill": "color.ink" } }
            """

        val Copy: String =
            """
            { "name": "cover", ${says(PenpotFact.Hover(listOf(PenpotPictureHover.Shine, PenpotPictureHover.Zoom)))}, "type": "frame", "width": 64,
              "height": 64, "component": "Media / thumb", "componentKind": "component",
              "appliedTokens": { "width": "size.md", "height": "size.md" } }
            """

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
