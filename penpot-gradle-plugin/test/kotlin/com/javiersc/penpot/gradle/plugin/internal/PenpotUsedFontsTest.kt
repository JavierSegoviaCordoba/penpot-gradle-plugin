package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** When the texts of a design need another font. */
internal class PenpotUsedFontsTest {

    private fun fonts(text: String, font: String = "sans", weight: String = "400") =
        PenpotUsedFonts.ofFile(
            Json.parseToJsonElement(
                """
                {"data":{"objects":{"a":{"content":{"children":[
                  {"text":"$text","fontId":"$font","fontWeight":"$weight","fontStyle":"normal"}
                ]}}}}}
                """
            )
        )

    @Test
    fun `other words with the same letters need no other font 1`() {
        fonts("stone").has(fonts("notes")).shouldBe(true)
        fonts("stone").has(fonts("ten")).shouldBe(true)
    }

    @Test
    fun `a weight, a font or a character that was not there needs one 1`() {
        fonts("stone").has(fonts("stone", weight = "700")).shouldBe(false)
        fonts("stone").has(fonts("stone", font = "serif")).shouldBe(false)
        // Penpot draws it with a font of its own
        fonts("stone").has(fonts("stone →")).shouldBe(false)
        (fonts("stone") + fonts(" →")).has(fonts("stone →")).shouldBe(true)
    }

    @Test
    fun `only the uploaded fonts are told apart 1`() {
        fonts("a", font = "gfont-example").hasUploaded.shouldBe(false)
        fonts("a", font = "custom-1").hasUploaded.shouldBe(true)
    }

    @Test
    fun `they are the same ones after their JSON 1`() {
        val fonts: PenpotUsedFonts = fonts("a → 😀") + fonts("b", weight = "700")
        val json: String = fonts.json().toString()
        PenpotUsedFonts.of(Json.parseToJsonElement(json).jsonObject).shouldBe(fonts)
        // Half of an emoji can't be written
        fonts("a\\ud83d").characters.shouldBe(setOf('a'.code))
    }
}
