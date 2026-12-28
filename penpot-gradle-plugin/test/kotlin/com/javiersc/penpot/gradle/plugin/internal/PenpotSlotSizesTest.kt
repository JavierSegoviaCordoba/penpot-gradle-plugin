package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class PenpotSlotSizesTest {

    @Test
    fun `a slot does not repeat the size that its component has by itself`() {
        val card: String = card(copyHeight = "size.line")

        card.shouldContain("fillMaxWidth()")
        card.shouldNotContain(".height(")
    }

    @Test
    fun `a slot keeps a size that is not the one of its component`() {
        card(copyHeight = "size.bar").shouldContain(".height(SampleTheme.size.bar)")
    }

    /** The card with a copy of the divider of [copyHeight] in it. */
    private fun card(copyHeight: String): String =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """{ "components": { $Divider, ${main(Copy.replace("size.line", copyHeight))} } }"""
                    ),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
            .also { it.drawingViolations.shouldBeEmpty() }
            .files
            .single { it.fileName.endsWith("Card.kt") }
            .content

    private fun main(child: String): String =
        """
        "Cards / card": [{
          "properties": {},
          "root": {
            "name": "card", "type": "frame", "width": 300, "height": 40,
            "layout": "flex", "layoutFlexDir": "column",
            "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
            "children": [$child]
          }
        }]
        """

    private companion object {
        const val Copy: String =
            """
            {
              "name": "divider", "type": "frame", "component": "Foundations / divider",
              "componentKind": "component", "width": 300, "height": 1,
              "layoutItemHSizing": "fill", "layoutItemVSizing": "fix",
              "appliedTokens": { "height": "size.line" }
            }
            """

        const val Divider: String =
            """
            "Foundations / divider": [{
              "properties": {},
              "root": {
                "name": "divider", "type": "frame", "width": 300, "height": 1,
                "layoutItemHSizing": "auto", "layoutItemVSizing": "fix",
                "appliedTokens": { "height": "size.line" }
              }
            }]
            """

        const val Tokens: String =
            """
            {
              "base": {
                "size": {
                  "line": { "${'$'}type": "sizing", "${'$'}value": "1" },
                  "bar": { "${'$'}type": "sizing", "${'$'}value": "8" }
                }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
