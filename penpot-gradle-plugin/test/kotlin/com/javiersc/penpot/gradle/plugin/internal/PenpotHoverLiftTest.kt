package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.ComponentPicturesFixture.collapsed
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** A layer that the `hover` variant draws out of its layout goes there under the pointer. */
class PenpotHoverLiftTest {

    @Test
    fun `an absolute layer of the hover variant goes up and grows 1`() {
        val generated: PenpotGeneratedComponents =
            generate(
                variant("default", y = 0, height = 64, absolute = false),
                variant("hover", y = -32, height = 80, absolute = true),
            )
        generated.violations.map { it.toString() }.shouldBeEmpty()
        val trip: String = generated.files.single { it.fileName.endsWith("Trip.kt") }.content
        trip.collapsed().shouldContain(".sampleHoverLift(hoverSource,up=32.dp,down=(-16).dp)")
        trip.shouldContain(".sampleHoverArea(hoverSource)")
    }

    @Test
    fun `a layer of a board without a layout that the hover variant draws higher goes up 2`() {
        val generated: PenpotGeneratedComponents =
            generate(
                loose(state = "default", y = 0, height = 64),
                loose(state = "hover", y = -32, height = 80),
            )
        generated.violations.map { it.toString() }.shouldBeEmpty()
        val trip: String = generated.files.single { it.fileName.endsWith("Trip.kt") }.content
        trip.collapsed().shouldContain(".sampleHoverLift(hoverSource,up=32.dp,down=(-16).dp)")
    }

    private fun generate(default: String, hover: String): PenpotGeneratedComponents {
        val json = """{ "components": { "Cards / trip": [$default, $hover] }, "images": {} }"""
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

    private fun loose(state: String, y: Int, height: Int): String =
        """
        {
          "properties": { "state": "$state" },
          "root": {
            "name": "root", "type": "frame", "width": 64, "height": 64, "x": 0, "y": 0,
            "layout": "flex", "layoutFlexDir": "column",
            "appliedTokens": { "width": "size.md", "height": "size.md" },
            "children": [{
              "name": "media", "type": "frame", "width": 64, "height": 64, "x": 0, "y": 0,
              "appliedTokens": { "width": "size.md", "height": "size.md" },
              "children": [{
                "name": "cover", "type": "frame", "width": 64, "height": $height, "x": 0, "y": $y,
                "fills": [{ "fillColor": "#000000", "fillOpacity": 1 }],
                "appliedTokens": { "width": "size.md", "height": "size.md", "fill": "color.ink" }
              }]
            }]
          }
        }
        """

    private fun variant(state: String, y: Int, height: Int, absolute: Boolean): String =
        """
        {
          "properties": { "state": "$state" },
          "root": {
            "name": "root", "type": "frame", "width": 64, "height": 64, "x": 0, "y": 0,
            "layout": "flex", "layoutFlexDir": "column",
            "appliedTokens": { "width": "size.md", "height": "size.md" },
            "children": [{
              "name": "cover", "type": "frame", "width": 64, "height": $height, "x": 0, "y": $y,
              "layoutItemAbsolute": $absolute,
              "fills": [{ "fillColor": "#000000", "fillOpacity": 1 }],
              "appliedTokens": { "width": "size.md", "height": "size.md", "fill": "color.ink" }
            }]
          }
        }
        """

    private companion object {

        const val Tokens: String =
            """
            {
              "base": {
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#000000" } },
                "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "64" } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
