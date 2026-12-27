package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The components with texts of [PenpotTextLinesTest]. */
internal object TextLinesFixture {

    fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    val PenpotGeneratedComponents.code: String
        get() = files.single { it.fileName == "Check.kt" }.content

    /** How many times the file of the component limits its texts to one line, with an ellipsis. */
    fun PenpotGeneratedComponents.lineArguments(): Map<String, Int> {
        return listOf("maxLines = 1,", Ellipsis).associateWith { code.split(it).size - 1 }
    }

    fun wrapped(
        layer: String,
        vararg properties: Pair<String, String>,
        lines: Int = 2,
    ): PenpotWrappedText =
        PenpotWrappedText(Component, properties.toMap(), layer, lines, "Home [narrow]")

    fun check(checked: String): String = component(text("label"), "\"checked\": \"$checked\"")

    /** A variant of the component, a row with these [layers]. */
    fun component(
        layers: String,
        properties: String = "",
        annotation: String = "",
        root: String = "\"layoutItemVSizing\": \"auto\",",
        tokens: String = "",
    ): String =
        """
        , {
          "annotation": "$annotation",
          "properties": { $properties },
          "root": {
            "name": "check", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
            "layoutItemHSizing": "auto", $root
            "appliedTokens": { $tokens },
            "children": [$layers]
          }
        }
        """

    fun text(
        name: String,
        growType: String = "auto-width",
        height: Number = 14.4,
        more: String = "",
    ): String =
        """{
          "name": "$name", "type": "text", "growType": "$growType", "height": $height, $more
          "textStyles": [{ "fontSize": "12", "lineHeight": "1.2" }],
          "appliedTokens": { "fill": "color.ink", "typography": "type.body" }
        }"""

    fun generate(
        variants: String,
        vararg wrapped: PenpotWrappedText,
        limited: List<PenpotLimitedText> = emptyList(),
        others: String = "",
    ): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """{ "components": { "$Component": [${variants.trim().removePrefix(",")}] $others } }"""
                    ),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
                screenWrappedTexts = wrapped.toList(),
                screenLimitedTexts = limited,
            )
            .generate()

    const val Component: String = "Inputs / check"

    const val Ellipsis: String = "overflow = TextOverflow.Ellipsis,"

    const val Tokens: String =
        """
        {
          "base": {
            "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" } },
            "size": {
              "sm": { "${'$'}type": "sizing", "${'$'}value": "20" },
              "md": { "${'$'}type": "sizing", "${'$'}value": "30" },
              "lg": { "${'$'}type": "sizing", "${'$'}value": "40" }
            },
            "space": { "md": { "${'$'}type": "spacing", "${'$'}value": "16" } },
            "type": { "body": { "${'$'}type": "typography", "${'$'}value": {
              "fontFamilies": ["Roboto"], "fontSizes": "12", "fontWeights": "500", "lineHeights": "1.2"
            } }, "cancelled": { "${'$'}type": "typography", "${'$'}value": {
              "fontFamilies": ["Roboto"], "fontSizes": "12", "fontWeights": "500", "lineHeights": "1.2",
              "textDecoration": "line-through"
            } }, "struck": { "${'$'}type": "typography", "${'$'}value": {
              "fontFamilies": ["Roboto"], "fontSizes": "12", "fontWeights": "500", "lineHeights": "1.2",
              "textDecoration": "strike-through"
            } } }
          },
          "${'$'}themes": [],
          "${'$'}metadata": { "tokenSetOrder": ["base"] }
        }
        """
}
