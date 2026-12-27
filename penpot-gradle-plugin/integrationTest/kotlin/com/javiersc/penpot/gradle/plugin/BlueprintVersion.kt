package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Penpot files of a design with marks as they are once Penpot Blueprint says the same: its data
 * in the layers and no marks, but the ones that Blueprint doesn't have.
 */
internal class BlueprintVersion(files: Map<String, String>) {

    private val marked: Map<String, JsonObject> = files.mapValues { (_, json) ->
        Json.parseToJsonElement(json) as JsonObject
    }

    /** The id of a board of each screen. */
    private val boards: Map<String, String> =
        marked.values
            .flatMap { objects(it).values }
            .filterIsInstance<JsonObject>()
            .filter { Suffix.containsMatchIn(name(it)) }
            .associate { name(it).replace(Suffix, "") to it.getValue("id").jsonPrimitive.content }

    /**
     * The files; [data] is what Blueprint saves in each one, and [more] what else it says of a
     * layer, by its id.
     */
    fun files(
        data: Map<String, String> = emptyMap(),
        more: Map<String, Map<String, String>> = emptyMap(),
    ): Map<String, String> = marked.mapValues { (_, file) ->
        val inFile = file.getValue("data") as JsonObject
        val components = inFile.getValue("components") as JsonObject
        val ofMains: Map<String, Map<String, String>> =
            components.values.filterIsInstance<JsonObject>().associate {
                it.getValue("mainInstanceId").jsonPrimitive.content to
                    ofComponent(it.getValue("annotation").jsonPrimitive.content)
            }
        val layers =
            JsonObject(
                objects(file).mapValues { (id, layer) ->
                    layer(layer as JsonObject, ofMains[id].orEmpty() + more[id].orEmpty())
                }
            )
        val page = JsonObject(mapOf("objects" to layers))
        JsonObject(
                file +
                    ("data" to
                        JsonObject(
                            inFile +
                                mapOf(
                                    "components" to
                                        JsonObject(components.mapValues { bare(it.value) }),
                                    "pagesIndex" to JsonObject(mapOf("page" to page)),
                                    "pluginData" to pluginData(data),
                                )
                        ))
            )
            .toString()
    }

    private fun ofComponent(annotation: String): Map<String, String> =
        when (annotation) {
            "@clickable: button" -> mapOf("click" to """{"kind": "undecided"}""")
            "@navigation" -> mapOf("navigation" to "true")
            else -> emptyMap()
        }

    /** The [component] without the annotation that its main says now. */
    private fun bare(component: JsonElement): JsonObject {
        val json = component as JsonObject
        val annotation: String = json.getValue("annotation").jsonPrimitive.content
        return if (ofComponent(annotation).isEmpty()) json
        else JsonObject(json + ("annotation" to JsonPrimitive("")))
    }

    private fun layer(layer: JsonObject, says: Map<String, String>): JsonObject {
        val id: String = layer["id"]?.jsonPrimitive?.contentOrNull ?: return layer
        val name: String = name(layer)
        val screen: String? = screen(name)
        val marks: List<String> = name.split(" @").drop(1)
        val parts: Map<String, String> =
            if (screen == null) says + marks.associate(::part) else mapOf("screen" to screen)
        if (parts.isEmpty()) return layer
        val data: Map<String, String> = parts.mapValues { (_, value) ->
            """{"of": "$id", "value": $value}"""
        }
        val bare: String = if (screen == null) name.substringBefore(" @") else "Board $id"
        return JsonObject(
            layer + mapOf("name" to JsonPrimitive(bare), "pluginData" to pluginData(data))
        )
    }

    /** The part of Blueprint that says a [mark] of a layer. */
    private fun part(mark: String): Pair<String, String> {
        val value: String = mark.substringAfter(": ", "")
        return when (mark.substringBefore(":")) {
            "navigation" -> "navigation" to "true"
            "navigate" ->
                "click" to
                    """{"kind": "screen", "id": "${boards.getValue(value)}", "name": "$value"}"""
            "string" -> "text" to """{"kind": "fixed", "key": "$value", "pieces": []}"""
            "lines" -> "room" to """{"lines": $value, "tooLong": "ellipsis"}"""
            else -> error("Blueprint has nothing for `@$mark` in this test")
        }
    }

    private fun screen(name: String): String? {
        val (screen: String, kind: String, width: String, marks: String) =
            Board.matchEntire(name)?.destructured ?: return null
        return buildList {
                add(
                    """"name": "$screen", "size": "$width", "opens": "${kind.ifEmpty { "page" }}""""
                )
                if ("@entry" in marks) add(""""outside": true""")
                if ("@under-construction" in marks) add(""""underConstruction": true""")
            }
            .joinToString(prefix = "{", postfix = "}")
    }

    private companion object {
        val Suffix: Regex = Regex(""" \[(wide|narrow)].*""")
        val Board: Regex = Regex("""(.+?)(?: \((\w+)\))? \[(wide|narrow)](.*)""")

        fun objects(file: JsonObject): JsonObject {
            val pages = (file.getValue("data") as JsonObject).getValue("pagesIndex") as JsonObject
            return (pages.getValue("page") as JsonObject).getValue("objects") as JsonObject
        }

        fun name(layer: JsonObject): String = layer["name"]?.jsonPrimitive?.contentOrNull.orEmpty()

        fun pluginData(data: Map<String, String>): JsonObject =
            JsonObject(
                mapOf("penpotBlueprint" to JsonObject(data.mapValues { JsonPrimitive(it.value) }))
            )
    }
}
