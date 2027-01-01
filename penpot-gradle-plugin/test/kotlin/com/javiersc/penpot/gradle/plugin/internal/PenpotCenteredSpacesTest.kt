package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** What is free around a clicked icon that is in the middle of a higher box. */
internal class PenpotCenteredSpacesTest {

    /** An icon of 20 in a field of 48 has 14 free above and below, as much as its click needs. */
    @Test
    fun `the circle of an icon in a field has all the height of the field 1`() {
        code(field(text("value", "fill"), icon("calendar"))).shouldNotContain("sampleClickSpace(")
        code(field(icon("calendar"), text("value", "fill"))).shouldNotContain("sampleClickSpace(")
    }

    @Test
    fun `a lower field gives the icon what is left of it 1`() {
        code(field(text("value", "fill"), icon("calendar"), height = 32, token = "size.sm"))
            .shouldContain(
                ".sampleClickSpace(top = (SampleTheme.size.sm - SampleTheme.size.icon) / 2, " +
                    "bottom = (SampleTheme.size.sm - SampleTheme.size.icon) / 2)"
            )
    }

    @Test
    fun `an icon that is not in the middle has the padding 1`() {
        code(field(text("value", "fill"), icon("calendar"), align = "start"))
            .shouldContain("top = 0.dp, bottom = 0.dp")
    }

    @Test
    fun `a field as high as its layers has the padding 1`() {
        code(field(text("value", "fill"), icon("calendar"), height = 20, token = null))
            .shouldContain("top = 0.dp, bottom = 0.dp")
    }

    @Test
    fun `two clicked icons of a field share the gap between them 1`() {
        val code: String = code(field(text("value", "fill"), icon("clear"), icon("calendar")))
        code.shouldContain(".sampleClickSpace(end = SampleTheme.space.xs / 2)")
        code.shouldContain(".sampleClickSpace(start = SampleTheme.space.xs / 2)")
    }

    @Test
    fun `the circles of a stepper do not cover its number 1`() {
        val code: String = code(field(icon("minus"), text("value", "auto"), icon("plus")))
        code.shouldContain(".sampleClickSpace(nearEnd = SampleTheme.space.xs)")
        code.shouldContain(".sampleClickSpace(nearStart = SampleTheme.space.xs)")
    }

    /** As `box`, a board with a background that only has the icon in its middle. */
    @Test
    fun `an icon alone in the middle of a box has it free at its sides too 1`() {
        code(
                field(
                    icon("open"),
                    height = 48,
                    more = """"layoutJustifyContent": "center", "width": 48,""",
                    width = "size.md",
                    horizontal = "fix",
                ),
                PenpotFacts.None,
            )
            .shouldNotContain("sampleClickSpace(")
    }

    private fun icon(name: String): String =
        """
        {
          "name": "$name", "type": "frame", "width": 20.0003, "height": 20.0003,
          "layout": "flex", "layoutFlexDir": "row", "interactions": ["click"],
          "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
          "children": [{
            "name": "dot", "type": "frame", "width": 20, "height": 20,
            "layoutItemHSizing": "fix", "layoutItemVSizing": "fix",
            "fills": [{ "fillColor": "#111111" }],
            "appliedTokens": { "width": "size.icon", "height": "size.icon", "fill": "color.ink" }
          }]
        }
        """

    private fun text(name: String, sizing: String): String =
        """
        {
          "name": "$name", "type": "text", "text": "Words", "width": 80, "height": 17,
          "growType": "auto-${if (sizing == "fill") "height" else "width"}",
          "layoutItemHSizing": "$sizing", "layoutItemVSizing": "auto",
          "appliedTokens": { "typography": "type.body", "fill": "color.ink" }
        }
        """

    private fun field(
        vararg layers: String,
        height: Int = 48,
        token: String? = "size.md",
        align: String = "center",
        more: String = "",
        width: String? = null,
        horizontal: String = "fill",
    ): String =
        """
        {
          "name": "box", "type": "frame", $more "height": $height, "layout": "flex",
          "layoutFlexDir": "row", "layoutAlignItems": "$align",
          "layoutItemHSizing": "$horizontal",
          "layoutItemVSizing": "${if (token == null) "auto" else "fix"}",
          "layoutGap": { "columnGap": 8 }, "layoutPadding": { "p2": 14, "p4": 14 }, "fills": [{ "fillColor": "#FFFFFF" }],
          "appliedTokens": {
            ${token?.let { """"height": "$it",""" }.orEmpty()}
            ${width?.let { """"width": "$it",""" }.orEmpty()}
            "columnGap": "space.xs", "p2": "space.md", "p4": "space.md", "fill": "color.paper"
          },
          "children": [${layers.joinToString()}]
        }
        """

    private fun code(
        box: String,
        says: PenpotFacts = PenpotFacts(listOf(PenpotFact.Field(PenpotTextField.Plain))),
    ): String =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """
                        { "components": { "Inputs / field": [{
                          "properties": {}, ${says(says)},
                          "root": {
                            "name": "field", "type": "frame", "layout": "flex",
                            "layoutFlexDir": "column", "width": 200, "height": 48,
                            "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                            "children": [$box]
                          }
                        }] } }
                        """
                    ),
                tokens = PenpotTokens.parse(Tokens),
                config =
                    PenpotComponentsConfig(
                        packageName = "com.example.design",
                        themeName = "Sample",
                    ),
            )
            .generate()
            .also { it.violations.shouldBeEmpty() }
            .files
            .single { it.fileName == "Field.kt" }
            .content

    private companion object {
        const val Tokens: String =
            """
            {
              "base": {
                "color": {
                  "ink": { "${'$'}type": "color", "${'$'}value": "#111111" },
                  "paper": { "${'$'}type": "color", "${'$'}value": "#FFFFFF" }
                },
                "size": {
                  "icon": { "${'$'}type": "sizing", "${'$'}value": "20" },
                  "sm": { "${'$'}type": "sizing", "${'$'}value": "32" },
                  "md": { "${'$'}type": "sizing", "${'$'}value": "48" }
                },
                "space": {
                  "xs": { "${'$'}type": "spacing", "${'$'}value": "8" },
                  "md": { "${'$'}type": "spacing", "${'$'}value": "14" }
                },
                "type": { "body": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Inter"], "fontSizes": "14", "fontWeights": "400",
                  "lineHeights": "1.2"
                } } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
