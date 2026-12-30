package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A layer of a Penpot file, with its [properties] as Penpot has them and what Penpot Blueprint
 * [says] of it, the JSON of each part by its key.
 */
internal data class DesignLayer(
    val id: String,
    val name: String,
    val type: String,
    val properties: JsonObject,
    val says: Map<String, String> = emptyMap(),
    val layers: List<DesignLayer> = emptyList(),
) {

    /** This layer and the ones inside it, by their ids, as the objects of a page. */
    fun objects(): Map<String, JsonObject> =
        layers.fold(mapOf(id to json())) { all, layer -> all + layer.objects() }

    private fun json(): JsonObject =
        JsonObject(
            properties +
                mapOf(
                    "id" to JsonPrimitive(id),
                    "name" to JsonPrimitive(name),
                    "type" to JsonPrimitive(type),
                    // Penpot lists them from the bottom one
                    "shapes" to JsonArray(layers.reversed().map { JsonPrimitive(it.id) }),
                    "pluginData" to
                        blueprintData(
                            says.mapValues { (_, value) -> """{"of": "$id", "value": $value}""" }
                        ),
                )
        )
}

/** What Penpot Blueprint saves in a file or in a layer. */
internal fun blueprintData(data: Map<String, String>): JsonObject =
    JsonObject(mapOf("penpotBlueprint" to JsonObject(data.mapValues { JsonPrimitive(it.value) })))

internal fun properties(json: String): JsonObject = Json.parseToJsonElement("{$json}") as JsonObject

/** The size of a layer in its layout: what its parent leaves, or what it has inside. */
internal enum class Sizing(val value: String) {
    Fill("fill"),
    Fix("fix"),
    Hug("auto"),
}

/** A board that lays out its [layers] in a [direction], or without a layout if it is null. */
internal fun board(
    id: String,
    name: String,
    direction: String?,
    size: Pair<Int, Int>,
    vararg layers: DesignLayer,
    sizing: Pair<Sizing, Sizing> = Sizing.Hug to Sizing.Hug,
    says: Map<String, String> = emptyMap(),
    more: String = "",
): DesignLayer {
    val own: JsonObject =
        properties(
            """"x": 0, "y": 0, "width": ${size.first}, "height": ${size.second},
            "layoutItemHSizing": "${sizing.first.value}",
            "layoutItemVSizing": "${sizing.second.value}""""
        )
    val layout: JsonObject =
        properties(direction?.let { """"layout": "flex", "layoutFlexDir": "$it"""" }.orEmpty())
    return DesignLayer(
        id = id,
        name = name,
        type = "frame",
        properties = JsonObject(own + layout + properties(more)),
        says = says,
        layers = layers.toList(),
    )
}

/** A text of one line that ends with an ellipsis, unless Blueprint [says] another thing. */
internal fun text(
    id: String,
    name: String,
    words: String,
    typography: String = "type.body",
    fill: String = "color.ink",
    says: Map<String, String> = emptyMap(),
): DesignLayer =
    DesignLayer(
        id = id,
        name = name,
        type = "text",
        properties =
            JsonObject(
                properties(
                    """"growType": "auto-height", "width": 120, "height": 19,
                    "layoutItemHSizing": "fill", "layoutItemVSizing": "auto",
                    "appliedTokens": {"fill": "$fill", "typography": "$typography"}"""
                ) + ("content" to content(words))
            ),
        says = mapOf("room" to """{"lines": 1, "tooLong": "ellipsis"}""") + says,
    )

/** What a copy changes of a layer of its component. */
internal class Change(val words: String? = null, val says: Map<String, String> = emptyMap())

/** A copy of [main] as Penpot makes it, with the [changes] of its layers by their names. */
internal fun copy(
    id: String,
    name: String,
    main: DesignLayer,
    changes: Map<String, Change> = emptyMap(),
    says: Map<String, String> = emptyMap(),
    more: String = "",
): DesignLayer {
    fun of(layer: DesignLayer): DesignLayer {
        val change: Change = changes[layer.name] ?: Change()
        val content: Map<String, JsonElement> =
            change.words?.let { mapOf("content" to content(it)) }.orEmpty()
        return layer.copy(
            id = "$id-${layer.id}",
            properties =
                JsonObject(layer.properties + content + ("shapeRef" to JsonPrimitive(layer.id))),
            says = change.says,
            layers = layer.layers.map(::of),
        )
    }
    val root: DesignLayer = of(main)
    val component = "componentId" to JsonPrimitive("c-${main.id}")
    return root.copy(
        id = id,
        name = name,
        properties = JsonObject(root.properties + component + properties(more)),
        says = says,
    )
}

private fun content(words: String): JsonObject =
    properties(
        """"type": "root", "children": [{"type": "paragraph", "children": [{"text": "$words"}]}]"""
    )
