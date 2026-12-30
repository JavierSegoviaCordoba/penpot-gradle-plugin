package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A layer of a Penpot file, by its [id], with its [properties] in JSON, its [layers] and what
 * Penpot Blueprint [says] of it: the JSON of each part by its key, as `click`.
 */
internal class SampleLayer(
    val id: String,
    val name: String,
    val type: String,
    val properties: String,
    val layers: List<SampleLayer> = emptyList(),
    val says: Map<String, String> = emptyMap(),
) {
    /** This layer and the ones inside it, as the objects of a page. */
    fun objects(): List<String> {
        val shapes: String = layers.reversed().joinToString { "\"${it.id}\"" }
        val data: String =
            if (says.isEmpty()) "" else ", \"pluginData\": ${blueprintData(savedIn(id, says))}"
        val own =
            """"$id": {"id": "$id", "name": "$name", "type": "$type", "shapes": [$shapes]""" +
                "${if (properties.isBlank()) "" else ", $properties"}$data}"
        return listOf(own) + layers.flatMap(SampleLayer::objects)
    }
}

/** What the parts of [says] are in the data of the layer [id], as Blueprint saves them. */
internal fun savedIn(id: String, says: Map<String, String>): Map<String, String> =
    says.mapValues { (_, value) ->
        """{"of": "$id", "value": $value}"""
    }

/** The `pluginData` of a layer or of a file with the [data] of Blueprint. */
internal fun blueprintData(data: Map<String, String>): JsonObject =
    JsonObject(mapOf("penpotBlueprint" to JsonObject(data.mapValues { JsonPrimitive(it.value) })))
