package com.javiersc.penpot.gradle.plugin.internal

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.round
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * What the screens file has, with its keys sorted and its numbers with two decimals. The layers of
 * a big design repeat the same values, as their tokens and their paddings, which are only once in
 * memory. Two equal layers are still two, as the generation tells them apart. Several files can be
 * read at the same time with the same one.
 */
internal class PenpotSortedValues {

    private val values: MutableMap<JsonElement, JsonElement> = ConcurrentHashMap()

    /** A [layer], or a board with its root, and all the layers inside it. */
    fun layer(layer: JsonObject): JsonObject =
        sorted(layer) { key, value ->
            when {
                key !in LayerKeys -> value(value)
                value is JsonObject -> layer(value)
                value is JsonArray ->
                    JsonArray(value.map { if (it is JsonObject) layer(it) else value(it) })
                else -> value(value)
            }
        }

    /** A [value] without layers. */
    fun value(value: JsonElement): JsonElement {
        val sorted: JsonElement =
            when (value) {
                is JsonObject -> sorted(value) { _, inside -> value(inside) }
                is JsonArray -> JsonArray(value.map(::value))
                is JsonPrimitive -> rounded(value)
            }
        return values.getOrPut(sorted) { sorted }
    }

    private fun sorted(
        json: JsonObject,
        change: (key: String, value: JsonElement) -> JsonElement,
    ): JsonObject =
        JsonObject(
            buildMap(json.size) {
                json.entries
                    .sortedBy { it.key }
                    .forEach { (key, value) ->
                        put(key, change(key, value))
                    }
            }
        )

    private fun rounded(primitive: JsonPrimitive): JsonPrimitive {
        if (primitive.isString) return primitive
        val number: Double = primitive.doubleOrNull ?: return primitive
        val value: Double = round(number * Precision) / Precision
        return if (value == round(value)) JsonPrimitive(value.toLong()) else JsonPrimitive(value)
    }

    private companion object {

        /** The keys whose value is a layer, or several ones. */
        val LayerKeys: Set<String> = setOf("root", "children")

        const val Precision: Int = 100
    }
}
