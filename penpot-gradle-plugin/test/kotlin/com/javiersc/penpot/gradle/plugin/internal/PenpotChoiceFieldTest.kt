package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** A field to choose from: nothing is written in it, and all of it opens its list. */
internal class PenpotChoiceFieldTest {

    private val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "768" } },
            "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } },
            "type": {
              "body": {
                "${'$'}type": "typography",
                "${'$'}value": {
                  "fontFamilies": ["Roboto"], "fontSizes": "14", "fontWeights": "400",
                  "lineHeight": "1.4", "letterSpacing": "0"
                }
              }
            }
          },
          "${'$'}themes": [],
          "${'$'}metadata": { "tokenSetOrder": ["base"] }
        }
        """

    private val value: String =
        """
        {
          "name": "value", "type": "text", "growType": "auto-height", "width": 160, "height": 20,
          "text": "Spain", "layoutItemHSizing": "fill",
          "appliedTokens": { "fill": "color.ink", "typography": "type.body" }
        }
        """

    private fun arrow(click: String): String =
        """
        {
          "name": "arrow", "type": "frame", "width": 24, "height": 24, "layout": "flex",
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto" $click, "children": []
        }
        """

    private fun generate(click: String): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """
                        { "components": { "Inputs / select": [{
                          "properties": {}, ${says(PenpotFact.Field(PenpotTextField.Choice))},
                          "root": {
                            "name": "select", "type": "frame", "width": 200, "height": 48,
                            "layout": "flex", "layoutFlexDir": "row",
                            "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                            "fills": [{ "fillColor": "#FFFFFF" }],
                            "appliedTokens": { "fill": "color.ink" },
                            "children": [$value, ${arrow(click)}]
                          }
                        }] } }
                        """
                    ),
                tokens = PenpotTokens.parse(tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()

    @Test
    fun `all of a field to choose from opens its list 1`() {
        val generated: PenpotGeneratedComponents = generate(""", "interactions": ["click"]""")
        generated.drawingViolations.shouldBeEmpty()
        generated.files
            .single { it.fileName == "Select.kt" }
            .content
            .run {
                shouldContain(
                    "choiceArea(isText = false, enabled = enabled, onOpen = onArrowClick)"
                )
                shouldContain("choiceArea(isText = true, enabled = enabled, onOpen = onArrowClick)")
                shouldContain("readOnly: Boolean = true,")
                shouldContain("selectOnFocus: Boolean = false,")
                shouldContain("private fun Modifier.choiceArea(")
            }
    }

    @Test
    fun `a field to choose from without a click to its list is a violation 1`() {
        generate("")
            .drawingViolations
            .map { it.component }
            .distinct()
            .shouldContainExactly("Inputs / select")
    }
}
