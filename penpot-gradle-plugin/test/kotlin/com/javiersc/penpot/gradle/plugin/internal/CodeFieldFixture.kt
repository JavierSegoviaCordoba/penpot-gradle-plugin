package com.javiersc.penpot.gradle.plugin.internal

/** The design of a code, one text field with a cell for each character. */
internal object CodeFieldFixture {

    /** A code whose cells have the [states]. */
    fun generated(vararg states: String): PenpotGeneratedComponents =
        generated(states.toList(), variants = listOf(emptyMap()))

    /** A code with these [variants], which says the [facts] too, and whose cells have [states]. */
    fun generated(
        states: List<String>,
        variants: List<Map<String, String>>,
        vararg facts: PenpotFact,
    ): PenpotGeneratedComponents {
        val field: PenpotFact = PenpotFact.Field(PenpotTextField.Code)
        val codes: String = variants.joinToString { properties ->
            code(properties, says(field, *facts))
        }
        val json =
            """
            {
              "components": {
                "Inputs / cell": [${states.joinToString { cell(it) }}],
                "Inputs / code": [
                  $codes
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

    private fun code(properties: Map<String, String>, says: String): String =
        """
        {
          "properties": {${properties.entries.joinToString { (name, value) -> "\"$name\": \"$value\"" }}},
          $says,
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
        """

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

    private const val Tokens: String =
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
