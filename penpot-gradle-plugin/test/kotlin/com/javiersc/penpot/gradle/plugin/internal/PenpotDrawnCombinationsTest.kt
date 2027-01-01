package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** What a component does with a combination of variants that Penpot doesn't draw. */
internal class PenpotDrawnCombinationsTest {

    @Test
    fun `the drawn combinations are as few lines as they can be 1`() {
        val combinations =
            PenpotDrawnCombinations(
                listOf("tone", "size"),
                variants("calm" to "small", "calm" to "large", "dark" to "small"),
            )
        combinations.hasMissing.shouldBe(true)
        combinations.boxes.shouldHaveSize(2)
        combinations.boxes
            .flatMap { (tones, sizes) -> tones.flatMap { tone -> sizes.map { tone to it } } }
            .sortedBy { it.toString() }
            .shouldContainExactly("calm" to "large", "calm" to "small", "dark" to "small")
    }

    @Test
    fun `with every combination drawn nothing is missing 1`() {
        val combinations =
            PenpotDrawnCombinations(
                listOf("tone", "size"),
                variants(
                    "calm" to "small",
                    "calm" to "large",
                    "dark" to "small",
                    "dark" to "large",
                ),
            )
        combinations.hasMissing.shouldBe(false)
        combinations.boxes.shouldContainExactly(
            listOf(listOf(listOf("calm", "dark"), listOf("small", "large")))
        )
    }

    /** As a day, whose first property says which ones the others can have. */
    @Test
    fun `a call for a combination that is not drawn fails with the ones that are 1`() {
        val generated: PenpotGeneratedComponents = generated(Missing)
        val code: String = generated.code()
        code.shouldContain(
            """
            |    requireDrawn(
            |        component = "Cards / badge",
            |        asked =
            |            listOf(
            |                "tone" to tone,
            |                "shape" to shape,
            |                "place" to place,
            |            ),
            |        drawn = BadgeDrawn,
            |    )
            |"""
                .trimMargin()
        )
        code.shouldContain("private val BadgeDrawn: List<List<Set<Enum<*>>>> =")
        code.shouldContain("private fun requireDrawn(")
        generated.warnings.single().shouldContain("so a call with one of them fails: ")
    }

    @Test
    fun `without a missing combination nothing is asked 1`() {
        generated(Missing + Triple("dark", "square", "end")).run {
            code().shouldNotContain("requireDrawn")
            warnings.shouldBeEmpty()
        }
    }

    /** Every variant is equal at any `place`, so the one that is not drawn is known too. */
    @Test
    fun `a value that changes nothing is never missing 1`() {
        generated(Missing, paddingOfEnd = "space.sm").run {
            code().shouldNotContain("requireDrawn")
            warnings.shouldBeEmpty()
        }
    }

    /** No two variants only differ in their `place`, so nobody knows that it changes nothing. */
    @Test
    fun `a value that never changes alone is missing in the other variants 1`() {
        val drawn: List<Triple<String, String, String>> =
            listOf(
                Triple("calm", "round", "start"),
                Triple("calm", "square", "end"),
                Triple("dark", "round", "end"),
                Triple("dark", "square", "start"),
            )
        generated(drawn, paddingOfEnd = "space.sm").code().shouldContain("requireDrawn(")
    }

    private fun variants(vararg values: Pair<String, String>): List<PenpotVariant> =
        values.map { (tone, size) ->
            PenpotVariant(
                properties = mapOf("tone" to tone, "size" to size),
                root = PenpotShape(kotlinx.serialization.json.JsonObject(emptyMap())),
            )
        }

    private fun PenpotGeneratedComponents.code(): String =
        files.single { it.fileName == "Badge.kt" }.content

    private fun generated(
        drawn: List<Triple<String, String, String>>,
        paddingOfEnd: String = "space.md",
    ): PenpotGeneratedComponents {
        val variants: List<String> = drawn.map { (tone, shape, place) ->
            val padding: String = if (place == "end") paddingOfEnd else "space.sm"
            val value: Int = if (padding == "space.md") 16 else 12
            val sides: List<String> = listOf("p1", "p2", "p3", "p4")
            """
            {
              "properties": { "tone": "$tone", "shape": "$shape", "place": "$place" },
              "root": {
                "name": "badge", "type": "frame", "layout": "flex", "layoutFlexDir": "row",
                "layoutItemHSizing": "auto", "layoutItemVSizing": "auto", "width": 60, "height": 20,
                "layoutPadding": { ${sides.joinToString { "\"$it\": $value" }} },
                "appliedTokens": { ${sides.joinToString { "\"$it\": \"$padding\"" }} },
                "children": [{
                  "name": "label", "type": "text", "growType": "auto-width", "width": 60,
                  "height": 20,
                  "appliedTokens": {
                    "fill": "color.$tone",
                    "typography": "type.${if (shape == "round") "body" else "title"}"
                  }
                }]
              }
            }
            """
        }
        return PenpotComponentGenerator(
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
            .also { it.violations.shouldBeEmpty() }
    }

    private companion object {
        /** Every pair of values is drawn, so no property can hold the gap. */
        val Missing: List<Triple<String, String, String>> =
            listOf("calm", "dark")
                .flatMap { tone ->
                    listOf("round", "square").flatMap { shape ->
                        listOf("start", "end").map { place -> Triple(tone, shape, place) }
                    }
                }
                .dropLast(1)

        const val Typography: String =
            """
            "${'$'}type": "typography", "${'$'}value": {
              "fontFamilies": ["Roboto"], "fontWeights": "400", "lineHeight": "1.4",
              "letterSpacing": "0", "fontSizes":
            """

        const val Tokens: String =
            """
            {
              "base": {
                "color": {
                  "calm": { "${'$'}type": "color", "${'$'}value": "#2C5B73" },
                  "dark": { "${'$'}type": "color", "${'$'}value": "#101820" }
                },
                "space": {
                  "sm": { "${'$'}type": "spacing", "${'$'}value": "12" },
                  "md": { "${'$'}type": "spacing", "${'$'}value": "16" }
                },
                "type": {
                  "body": { $Typography "14" } },
                  "title": { $Typography "18" } }
                }
              },
              "${'$'}themes": [],
              "${'$'}metadata": { "tokenSetOrder": ["base"] }
            }
            """
    }
}
