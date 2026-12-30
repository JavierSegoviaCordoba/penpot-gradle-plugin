package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The component of [main], in its [group], with its [variant] as `state` and `hover`. */
internal class DesignComponent(
    val main: DesignLayer,
    val group: String,
    val variant: Pair<String, String>? = null,
)

/**
 * The Penpot file [name] as `get-file` answers it, with the mains of its [components] and its
 * [boards]; [tokens] are the ones that it has, and [data] what Penpot Blueprint saves in it.
 */
internal fun designFile(
    name: String,
    boards: List<DesignLayer> = emptyList(),
    components: List<DesignComponent> = emptyList(),
    tokens: JsonObject? = null,
    data: Map<String, String> = emptyMap(),
): JsonObject {
    // A main is the first copy of its component
    val mains: List<DesignLayer> = components.map { component ->
        val main: DesignLayer = component.main
        val instance: JsonObject =
            properties(""""componentId": "c-${main.id}", "mainInstance": true""")
        main.copy(properties = JsonObject(main.properties + instance))
    }
    val root = DesignLayer(RootId, "Root", "frame", properties(""), layers = mains + boards)
    val page = JsonObject(mapOf("name" to JsonPrimitive("Page"), "objects" to root.page()))
    val inFile: Map<String, JsonObject?> =
        mapOf(
            "pagesIndex" to JsonObject(mapOf("page" to page)),
            "components" to JsonObject(components.associate { "c-${it.main.id}" to it.json() }),
            "pluginData" to blueprintData(data),
            "tokensLib" to tokens,
        )
    return JsonObject(
        mapOf(
            "name" to JsonPrimitive(name),
            "data" to
                JsonObject(inFile.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()),
        )
    )
}

/** The root of every page of Penpot has the same id. */
private const val RootId: String = "00000000-0000-0000-0000-000000000000"

private fun DesignLayer.page(): JsonObject = JsonObject(objects())

private fun DesignComponent.json(): JsonObject {
    val properties: List<JsonObject> =
        listOfNotNull(variant).map { (name, value) ->
            JsonObject(mapOf("name" to JsonPrimitive(name), "value" to JsonPrimitive(value)))
        }
    return JsonObject(
        mapOf(
            "id" to JsonPrimitive("c-${main.id}"),
            "name" to JsonPrimitive(main.name),
            "path" to JsonPrimitive(group),
            "mainInstanceId" to JsonPrimitive(main.id),
            "mainInstancePage" to JsonPrimitive("page"),
            "annotation" to JsonPrimitive(""),
            "variantProperties" to JsonArray(properties),
        )
    )
}
