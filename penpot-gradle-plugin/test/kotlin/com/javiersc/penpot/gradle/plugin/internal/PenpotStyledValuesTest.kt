package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** A field whose value has words in another style is still a field that is written in. */
internal class PenpotStyledValuesTest {

    private val tokens: String =
        """
        {
          "base": {
            "breakpoint": { "wide": { "${'$'}type": "sizing", "${'$'}value": "768" } },
            "color": {
              "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" },
              "accent": { "${'$'}type": "color", "${'$'}value": "#C8323C" }
            },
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

    private fun word(name: String, text: String, color: String, copy: Boolean): String {
        val content: String = if (copy) """, "text": "$text"""" else ""
        return """
            {
              "name": "$name", "type": "text", "growType": "auto-width", "width": ${text.length * 7},
              "height": 20, "appliedTokens": { "fill": "color.$color", "typography": "type.body" } $content
            }
            """
    }

    private fun frame(name: String, more: String, vararg layers: String): String =
        """
        {
          "name": "$name", "type": "frame", "width": 200, "height": 20, "layout": "flex",
          "layoutFlexDir": "row", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto" $more,
          "children": [${layers.joinToString()}]
        }
        """

    /** The value `Hello Jane, welcome`, with the name in another color. */
    private fun value(copy: Boolean, highlight: String = "client"): String =
        frame(
            "value",
            "",
            word("word", "Hello ", "ink", copy),
            frame(
                "word",
                "",
                word(highlight, "Jane", "accent", copy),
                word("stop", ", ", "ink", copy),
            ),
            word("word", "welcome", "ink", copy),
        )

    private fun components(
        highlight: String = "client",
        value: String = value(copy = false, highlight),
    ): PenpotGeneratedComponents {
        val json: String =
            """
            { "components": { "Inputs / message": [{
              "properties": {}, ${says(PenpotFact.Field(PenpotTextField.Multiline))},
              "root": ${frame("message", "", value)}
            }] } }
            """
        return PenpotComponentGenerator(
                sources = PenpotComponents.parse(json),
                tokens = PenpotTokens.parse(tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
    }

    @Test
    fun `the words in another style of the value of a field are drawn in it while it is edited 1`() {
        val generated: PenpotGeneratedComponents = components()
        generated.drawingViolations.shouldBeEmpty()
        generated.files
            .single { it.fileName == "Message.kt" }
            .content
            .run {
                shouldContain("    value: String,\n")
                shouldContain("    onValueChange: (String) -> Unit,\n")
                shouldContain("    client: List<String> = emptyList(),\n")
                shouldContain("value = value,")
                shouldContain("StyledWords(")
                shouldContain("words = client")
                shouldContain("SampleTheme.color.accent")
                // It is a field that is written in, and not a text
                shouldNotContain("readOnly = true")
            }
        generated.apis
            .getValue("Inputs / message")
            .parameters
            .map { it.name }
            .run {
                filter { it == "client" }.shouldContainExactly("client")
                filter { it == "word" || it == "stop" }.shouldBeEmpty()
            }
    }

    @Test
    fun `a name for words in two styles is a violation 1`() {
        components(highlight = "word")
            .drawingViolations
            .map { it.rule to it.component }
            .distinct()
            .shouldContainExactly(PenpotComponentRule.Names to "Inputs / message")
    }

    @Test
    fun `the alignment of a word in a line is not another style 1`() {
        fun client(align: String): String =
            word("client", "Jane", "accent", copy = false)
                .replaceFirst("{", "{ \"textStyles\": [{ \"textAlign\": \"$align\" }],")
        val generated: PenpotGeneratedComponents =
            components(
                value =
                    frame(
                        "value",
                        "",
                        word("word", "Welcome, ", "ink", copy = false),
                        client("right"),
                        client("left"),
                    )
            )
        generated.drawingViolations.shouldBeEmpty()
        generated.files
            .single { it.fileName == "Message.kt" }
            .content
            .substringAfter("StyledWords(")
            .substringBefore("),\n")
            .shouldNotContain("TextAlign")
    }

    @Test
    fun `a copy gives its text and its words in another style 1`() {
        fun screen(width: String): String =
            """
            {
              "screen": "Home", "width": "$width",
              "root": {
                "name": "Home [$width]", "type": "frame", "layout": "flex", "layoutFlexDir": "column",
                "children": [{
                  "name": "note", "type": "frame", "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
                  "copy": {
                    "component": "Inputs / message", "group": "Inputs",
                    ${says(PenpotFact.Field(PenpotTextField.Multiline))}
                  },
                  "children": [${value(copy = true)}]
                }]
              }
            }
            """
        val generated: PenpotGeneratedScreens =
            PenpotScreensGenerator(
                    screens =
                        parsed(
                            """{ "screens": [${screen("narrow")}, ${screen("wide")}], "components": {}, "images": {} }"""
                        ),
                    tokensJson = tokens,
                    apis = components().apis,
                    packageName = "com.example.design",
                    themeName = "Sample",
                )
                .generate()
        generated.drawingViolations.shouldBeEmpty()
        generated.files.getValue("HomeScreen.kt").run {
            shouldContain("    value: String,\n")
            shouldContain("    client: List<String>,\n")
        }
        generated.files.getValue("HomeScreenSample.kt").run {
            shouldContain("\"Hello Jane, welcome\"")
            shouldContain("listOf(\"Jane\")")
        }
    }

    @Test
    fun `the words of a board with a gap have a space and the ones of a column their line 1`() {
        fun joined(layout: String): String? {
            val board =
                """
                { "name": "field", "type": "frame", "children": [{
                  "name": "value", "type": "frame", "layout": "flex", $layout,
                  "children": [
                    ${word("word", "Hello", "ink", copy = true)}, ${word("word", "Jane", "ink", copy = true)}
                  ]
                }] }
                """
            val field: JsonObject =
                PenpotStyledValues.joined(Json.parseToJsonElement(board) as JsonObject)
            return field.objects("children").single().string("text")
        }
        joined(""""layoutFlexDir": "row", "layoutGap": { "columnGap": 4, "rowGap": 0 }""")
            .shouldBe("Hello Jane")
        joined(""""layoutFlexDir": "row", "layoutGap": { "columnGap": 0, "rowGap": 0 }""")
            .shouldBe("HelloJane")
        joined(""""layoutFlexDir": "column", "layoutGap": { "columnGap": 0, "rowGap": 0 }""")
            .shouldBe("Hello\nJane")
    }
}
