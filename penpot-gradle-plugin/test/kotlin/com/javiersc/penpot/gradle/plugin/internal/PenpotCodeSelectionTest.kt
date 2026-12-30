package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** A `selected` state of the cells of a code lets a written character be chosen and replaced. */
class PenpotCodeSelectionTest {

    @Test
    fun `a selected cell is chosen by a press or the arrows 1`() {
        val generated: PenpotGeneratedComponents =
            generated("filled", "active", "empty", "selected")
        generated.violations.map { it.toString() }.shouldBeEmpty()
        val code: String = generated.code()
        code.shouldContain("CellState.Selected")
        code.shouldContain(".choosesCell(index, choose)")
        code.shouldContain("Key.DirectionLeft")
        code.shouldContain("TextRange(position, position + 1)")
    }

    @Test
    fun `without a selected state the cursor stays at the end 1`() {
        val code: String = generated("filled", "active", "empty").code()
        code.shouldContain("selection = TextRange(value.length)")
        code.shouldNotContain("choosesCell")
    }

    private fun PenpotGeneratedComponents.code(): String =
        files.single { it.fileName.endsWith("Code.kt") }.content

    private fun generated(vararg states: String): PenpotGeneratedComponents {
        val json =
            """
            {
              "components": {
                "Inputs / cell": [${states.joinToString { cell(it) }}],
                "Inputs / code": [
                  {
                    "properties": {},
                    ${says(PenpotFact.Field(PenpotTextField.Code))},
                    "root": {
                      "name": "root", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                      "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                      "children": [{
                        "name": "cells", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                        "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                        "children": [${copy("filled")}, ${copy("active")}, ${copy("empty")}]
                      }]
                    }
                  }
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

    private fun cell(state: String): String =
        """
        {
          "properties": { "state": "$state" },
          "root": {
            "name": "root", "type": "frame", "width": 64, "height": 64,
            "appliedTokens": { "width": "size.md", "height": "size.md" },
            "children": [{ "name": "digit", "type": "text", "text": "4", "width": 64, "height": 64,
              "appliedTokens": { "width": "size.md", "height": "size.md", "typography": "typography.body", "fill": "color.ink" } }]
          }
        }
        """

    private fun copy(state: String): String =
        """
        {
          "name": "cell", "type": "frame", "width": 64, "height": 64,
          "appliedTokens": { "width": "size.md", "height": "size.md" },
          "component": "Inputs / cell", "componentKind": "component",
          "children": [{ "name": "digit", "type": "text", "text": "4", "width": 64, "height": 64,
              "appliedTokens": { "width": "size.md", "height": "size.md", "typography": "typography.body", "fill": "color.ink" } }]
        }
        """

    private companion object {

        const val Tokens: String =
            """
            {
              "base": {
                "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "64" } },
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#000000" } },
                "typography": {
                  "body": {
                    "${'$'}type": "typography",
                    "${'$'}value": { "fontFamilies": ["Sans"], "fontSizes": "16", "fontWeights": "400" }
                  }
                }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
