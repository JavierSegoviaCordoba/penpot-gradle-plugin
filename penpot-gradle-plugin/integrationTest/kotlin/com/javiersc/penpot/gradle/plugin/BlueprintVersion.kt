package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Penpot [files] of a design by their ids, whose texts say what happens when they don't fit, as
 * Penpot Blueprint asks for. The names of the boards of the screens are only the ones of Blueprint.
 */
internal class BlueprintVersion(files: Map<String, String>) {

    private val designs: Map<String, JsonObject> = files.mapValues { (_, json) ->
        Json.parseToJsonElement(json) as JsonObject
    }

    /** The ids of the layers of any file with this [name]. */
    fun ids(name: String): List<String> =
        designs.values.flatMap { file ->
            objects(file).filterValues { it.text("name") == name }.keys
        }

    /**
     * The files; [data] is what Blueprint saves in each one, and [more] what else it says of a
     * layer, by its id.
     */
    fun files(
        data: Map<String, String> = emptyMap(),
        more: Map<String, Map<String, String>> = emptyMap(),
    ): Map<String, String> = designs.mapValues { (_, file) ->
        val layers: Map<String, JsonObject> =
            objects(file).mapValues { (id, layer) ->
                layer(id, layer, more[id].orEmpty())
            }
        val page = JsonObject(mapOf("objects" to JsonObject(layers)))
        val inFile: Map<String, JsonElement> =
            file.child("data") +
                mapOf(
                    "pagesIndex" to JsonObject(mapOf("page" to page)),
                    "pluginData" to blueprintData(data),
                )
        JsonObject(file + ("data" to JsonObject(inFile))).toString()
    }

    private fun layer(id: String, layer: JsonObject, more: Map<String, String>): JsonObject {
        val own: Map<String, String> =
            (layer["pluginData"] as? JsonObject)?.child("penpotBlueprint").orEmpty().mapValues {
                it.value.jsonPrimitive.content
            }
        val data: Map<String, String> = own + savedIn(id, room(layer) + more)
        if (data.isEmpty()) return layer
        val name: Map<String, JsonElement> =
            if ("screen" in own) mapOf("name" to JsonPrimitive("Board $id")) else emptyMap()
        return JsonObject(layer + name + ("pluginData" to blueprintData(data)))
    }

    /** What a [layer] does in the design when it doesn't fit, if it is a text. */
    private fun room(layer: JsonObject): Map<String, String> =
        when {
            layer.text("type") != "text" -> emptyMap()
            layer.text("growType") == "auto-width" ->
                mapOf("room" to """{"lines": 1, "tooLong": "ellipsis"}""")
            else -> mapOf("room" to """{"tooLong": "wrap"}""")
        }

    private fun objects(file: JsonObject): Map<String, JsonObject> =
        file.child("data").child("pagesIndex").child("page").child("objects").mapValues {
            it.value as JsonObject
        }

    private fun JsonObject.child(key: String): JsonObject = getValue(key) as JsonObject

    private fun JsonObject.text(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
}
