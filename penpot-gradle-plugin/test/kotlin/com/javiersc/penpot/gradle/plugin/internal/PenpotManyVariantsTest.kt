package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** A component with many variants says what changes, and not a line for each variant. */
internal class PenpotManyVariantsTest {

    private val tones: List<String> = listOf("calm", "bright", "dark", "soft", "strong")
    private val shapes: List<String> = listOf("round", "square", "pill", "flat", "leaf")
    private val places: List<String> = listOf("start", "center", "end", "top", "bottom")

    /** The color is of the tone, but in the variants `flat`, which are all `ink`. */
    private fun variant(tone: String, shape: String, place: String): String =
        """
        {
          "properties": { "tone": "$tone", "shape": "$shape", "place": "$place" },
          "root": {
            "name": "badge", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
            "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 60, "height": 20,
            "children": [{
              "name": "label", "type": "text", "growType": "auto-width", "width": 60, "height": 20,
              "appliedTokens": {
                "fill": "color.${if (shape == "flat") "ink" else tone}", "typography": "type.body"
              }
            }]
          }
        }
        """

    @Test
    fun `the values of many variants are a when of each property 1`() {
        val variants: List<String> = tones.flatMap { tone ->
            shapes.flatMap { shape -> places.map { place -> variant(tone, shape, place) } }
        }
        val generated: PenpotGeneratedComponents =
            PenpotComponentGenerator(
                    sources =
                        PenpotComponents.parse(
                            """{ "components": { "Cards / badge": [${variants.joinToString()}] } }"""
                        ),
                    tokens = PenpotTokens.parse(Tokens),
                    config =
                        PenpotComponentsConfig(
                            packageName = "com.example.design",
                            themeName = "Sample",
                        ),
                )
                .generate()
        generated.violations.shouldBeEmpty()
        val code: String = generated.files.single { it.fileName == "Badge.kt" }.content
        code.shouldContain("when (tone) {")
        code.shouldContain("when (shape) {")
        // 125 variants, whose color has 6 values
        Regex("SampleTheme\\.color\\.").findAll(code).count().shouldBeLessThan(20)
    }

    private companion object {
        const val Tokens: String =
            """
            {
              "base": {
                "color": {
                  "ink": { "${'$'}type": "color", "${'$'}value": "#1C2B33" },
                  "calm": { "${'$'}type": "color", "${'$'}value": "#2C5B73" },
                  "bright": { "${'$'}type": "color", "${'$'}value": "#F2C14E" },
                  "dark": { "${'$'}type": "color", "${'$'}value": "#101820" },
                  "soft": { "${'$'}type": "color", "${'$'}value": "#D8E2DC" },
                  "strong": { "${'$'}type": "color", "${'$'}value": "#C8323C" }
                },
                "type": { "body": { "${'$'}type": "typography", "${'$'}value": {
                  "fontFamilies": ["Roboto"], "fontSizes": "14", "fontWeights": "400",
                  "lineHeight": "1.4", "letterSpacing": "0"
                } } }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
