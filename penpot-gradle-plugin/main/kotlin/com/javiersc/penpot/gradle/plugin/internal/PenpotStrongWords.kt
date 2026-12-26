package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The value of a text field in one text layer, with some of its words in bold, as the ones that a
 * message template fills in. A token of Penpot is of a whole text, and it writes its value again in
 * all the words with a change of theme, so the typography token would take the bold away. That text
 * has the tokens of its size and its family, and its typography token is the one with its values.
 */
internal object PenpotStrongWords {

    /** The key of the bold words of a text, in the screens. */
    const val Key: String = "strong"

    /** The words of [content] heavier than most of it, in their order. */
    fun of(content: JsonObject): List<String> {
        val runs: MutableList<Run> = mutableListOf()
        fun walk(node: JsonObject, weight: Int?) {
            val own: Int? = node.string("fontWeight")?.toIntOrNull() ?: weight
            val text: String? = node.string("text")
            if (text == null) {
                node.objects("children").forEach { walk(it, own) }
                // The words of two paragraphs aren't together
                if (node.string("type") == "paragraph") runs += Run("", null)
            } else {
                val last: Run? = runs.lastOrNull()
                if (last != null && last.weight == own && last.weight != null) {
                    runs[runs.lastIndex] = last.copy(text = last.text + text)
                } else {
                    runs += Run(text, own)
                }
            }
        }
        walk(content, null)
        val base: Int =
            runs
                .filter { it.weight != null }
                .groupBy { it.weight }
                .maxByOrNull { (_, same) -> same.sumOf { it.text.length } }
                ?.key ?: return emptyList()
        return runs
            .filter { it.weight != null && it.weight > base }
            .map { it.text.trim() }
            .filter(String::isNotEmpty)
            .distinct()
    }

    /** If [text], the layer of a value, has some words in bold and nothing else of its own. */
    fun isIn(text: JsonObject): Boolean {
        if (text.string("type") != "text") return false
        if (Key in text) return true
        val (base: JsonObject, strong: JsonObject) =
            text.objects("textStyles").takeIf { it.size == 2 } ?: return false
        val differences: Set<String> =
            (base.keys + strong.keys).filter { base[it] != strong[it] }.toSet()
        return "fontWeight" in differences &&
            WeightKeys.containsAll(differences) &&
            weight(strong) > weight(base)
    }

    /**
     * The [text] of a value in the style of most of its words, with the bold ones as its
     * [PenpotStyledValues.Parts]. [typography] gives the typography token with a style.
     */
    fun split(text: JsonObject, typography: (JsonObject) -> String?): JsonObject {
        val styles: List<JsonObject> = text.objects("textStyles")
        val part: Map<String, JsonElement> =
            mapOf("name" to JsonPrimitive(Key), "type" to JsonPrimitive("text"))
        val parts: List<JsonObject> =
            if (Key in text) {
                text.strings(Key).map { JsonObject(part + ("text" to JsonPrimitive(it))) }
            } else {
                listOf(JsonObject(part + style(text, styles.last(), typography)))
            }
        val base: Map<String, JsonElement> =
            styles.firstOrNull()?.let { style(text, it, typography) }.orEmpty()
        return JsonObject(text - Key + base + (PenpotStyledValues.Parts to JsonArray(parts)))
    }

    /** What a layer with the color of [text] has with a [style]. */
    private fun style(
        text: JsonObject,
        style: JsonObject,
        typography: (JsonObject) -> String?,
    ): Map<String, JsonElement> {
        val tokens: Map<String, JsonElement> = text.child("appliedTokens").orEmpty()
        val token: Map<String, JsonElement> =
            if ("typography" in tokens) emptyMap()
            else typography(style)?.let { mapOf("typography" to JsonPrimitive(it)) }.orEmpty()
        return mapOf(
            "appliedTokens" to JsonObject(tokens - FontTokens + token),
            "textStyles" to JsonArray(listOf(style)),
        )
    }

    private fun weight(style: JsonObject): Int = style.string("fontWeight")?.toIntOrNull() ?: 0

    private data class Run(val text: String, val weight: Int?)

    private val WeightKeys: Set<String> = setOf("fontWeight", "fontVariantId", "weight")

    /** The tokens of a part of the style of a text, which its typography token has. */
    private val FontTokens: Set<String> =
        setOf("fontSize", "fontFamily", "fontFamilies", "fontWeight", "letterSpacing", "lineHeight")
}
