package com.javiersc.penpot.gradle.plugin.internal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class PenpotStrongWordsTest {

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `the bold words of a text are the ones heavier than most of it`() {
        val content: JsonObject =
            json(
                """{"type":"root","children":[{"type":"paragraph","fontWeight":"500","children":[
                {"text":"Hello, ","fontWeight":"500"},{"text":"na","fontWeight":"700"},
                {"text":"me","fontWeight":"700"},{"text":". See you at ","fontWeight":"500"},
                {"text":"noon ","fontWeight":"700"},{"text":"then."}]}]}"""
            )
        assertEquals(listOf("name", "noon"), PenpotStrongWords.of(content))
        assertEquals(
            emptyList(),
            PenpotStrongWords.of(json("""{"children":[{"text":"Hello","fontWeight":"700"}]}""")),
        )
    }

    @Test
    fun `only the weight can be of some words`() {
        fun text(strong: String): JsonObject =
            json(
                """{"type":"text","name":"value","textStyles":[
                {"fontSize":"14","fontWeight":"500"},$strong]}"""
            )
        assertTrue(PenpotStrongWords.isIn(text("""{"fontSize":"14","fontWeight":"700"}""")))
        assertFalse(PenpotStrongWords.isIn(text("""{"fontSize":"16","fontWeight":"700"}""")))
        assertFalse(PenpotStrongWords.isIn(text("""{"fontSize":"14","fontWeight":"400"}""")))
    }

    @Test
    fun `each style has the typography token with its values`() {
        val text: JsonObject =
            json(
                """{"type":"text","name":"value",
                "appliedTokens":{"fill":"color.text","fontSize":"size.md","fontFamily":"family"},
                "textStyles":[{"fontWeight":"500"},{"fontWeight":"700"}]}"""
            )
        val split: JsonObject =
            PenpotStrongWords.split(text) { "type.w${it.string("fontWeight")}" }
        val part: JsonObject = split.objects(PenpotStyledValues.Parts).single()
        assertEquals(
            json("""{"fill":"color.text","typography":"type.w500"}"""),
            split.child("appliedTokens"),
        )
        assertEquals(
            json("""{"fill":"color.text","typography":"type.w700"}"""),
            part.child("appliedTokens"),
        )
        assertEquals("strong", part.string("name"))
    }
}
