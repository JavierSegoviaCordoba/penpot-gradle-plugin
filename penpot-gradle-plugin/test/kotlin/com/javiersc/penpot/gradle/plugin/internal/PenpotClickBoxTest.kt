package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** The box that the hover of a clicked component without a background covers. */
internal class PenpotClickBoxTest {

    @Test
    fun `a clicked component without a box of its own is told 1`() {
        generated(Bare)
            .boxWarnings()
            .shouldContainExactly(
                "`Inputs / link` is clicked and has neither a background nor space around its content, so the code makes up the size of its hover: give it a padding at both sides and the height of a sizing token"
            )
    }

    @Test
    fun `the hover of one with a height and a padding is its box 1`() {
        val generated: PenpotGeneratedComponents = generated(Boxed)
        generated.boxWarnings().shouldBeEmpty()
        val code: String = generated.files.single { it.fileName.endsWith("Link.kt") }.content
        code.shouldContain("kind = SampleClickKind.Around,")
        code.shouldContain("hasSides = true,")
        code.shouldContain("hasTops = true,")
    }

    @Test
    fun `a row with its own tops is not made as high as the area of its click 1`() {
        PenpotClickEffectsNodesCode.shouldContain(
            "look.isRow && !look.hasTops -> around(x, max(y, missingY))"
        )
    }

    @Test
    fun `the box of a row that hugs a label that fills it is as wide as its layers 1`() {
        fun code(size: String, label: String): String =
            generated(size, label = label).files.single { it.fileName.endsWith("Link.kt") }.content
        code(Boxed, label = "fill").shouldContain(".width(IntrinsicSize.Max)")
        code(Boxed, label = "auto").shouldNotContain("IntrinsicSize")
        code(Boxed.replace("\"auto\"", "\"fill\""), label = "fill")
            .shouldNotContain("IntrinsicSize")
    }

    @Test
    fun `one that is not clicked says nothing 1`() {
        generated(Bare, PenpotFacts.None).run {
            boxWarnings().shouldBeEmpty()
            files.joinToString { it.content }.shouldNotContain("ClickKind.Around")
        }
    }

    private fun PenpotGeneratedComponents.boxWarnings(): List<String> = warnings.filter {
        "its hover" in it
    }

    private fun generated(
        size: String,
        says: PenpotFacts = PenpotFacts(listOf(PenpotFact.Click())),
        label: String = "auto",
    ): PenpotGeneratedComponents =
        PenpotComponentGenerator(
                sources =
                    PenpotComponents.parse(
                        """
                        { "components": { "Inputs / link": [{
                          "properties": {}, ${says(says)},
                          "root": {
                            "name": "link", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                            "layoutAlignItems": "center", $size
                            "children": [{
                              "name": "label", "type": "text", "text": "Open", "width": 40,
                              "height": 20, "growType": "auto-${if (label == "fill") "height" else "width"}",
                              "layoutItemHSizing": "$label",
                              "appliedTokens": { "typography": "type.body", "fill": "color.ink" }
                            }]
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
            .also { it.drawingViolations.shouldBeEmpty() }

    private companion object {
        const val Bare: String =
            """
            "width": 40, "height": 20, "layoutItemHSizing": "auto", "layoutItemVSizing": "auto",
            """

        const val Boxed: String =
            """
            "width": 64, "height": 48, "layoutItemHSizing": "auto", "layoutItemVSizing": "fix",
            "layoutPadding": { "p1": 0, "p2": 12, "p3": 0, "p4": 12 },
            "appliedTokens": { "height": "size.md", "p2": "space.sm", "p4": "space.sm" },
            """

        const val Tokens: String =
            """
            {
              "base": {
                "color": { "ink": { "${'$'}type": "color", "${'$'}value": "#111111" } },
                "size": { "md": { "${'$'}type": "sizing", "${'$'}value": "48" } },
                "space": { "sm": { "${'$'}type": "spacing", "${'$'}value": "12" } },
                "type": { "body": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Inter"], "fontSizes": "14", "fontWeights": "400",
                  "lineHeights": "1.4"
                } } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
