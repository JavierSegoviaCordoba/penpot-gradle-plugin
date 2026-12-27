package com.javiersc.penpot.gradle.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Penpot files of a design with the data of Penpot Blueprint. The tests write it with the short
 * words that the generation uses inside, as `title @lines: 2`, and this puts them as that data.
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
                    val room: Map<String, String> = room(components, id, layer as JsonObject)
                    layer(layer, ofMains[id].orEmpty() + more[id].orEmpty(), room)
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
        annotation.lines().map(::ofMark).fold(emptyMap()) { all, says -> all + says }

    private fun ofMark(mark: String): Map<String, String> =
        when (mark) {
            "@clickable: button" -> mapOf("click" to """{"kind": "undecided"}""")
            "@navigation" -> mapOf("navigation" to "true")
            "@under-construction" -> mapOf("notice" to "\"underConstruction\"")
            else -> emptyMap()
        }

    /** The [component] without the annotation that its main says now. */
    private fun bare(component: JsonElement): JsonObject {
        val json = component as JsonObject
        val annotation: String = json.getValue("annotation").jsonPrimitive.content
        return if (ofComponent(annotation).isEmpty()) json
        else JsonObject(json + ("annotation" to JsonPrimitive("")))
    }

    /**
     * The room of a text, which each one has to say: the smallest size that its component says in
     * its annotation, or what the text does in the design.
     */
    private fun room(components: JsonObject, id: String, text: JsonObject): Map<String, String> {
        val name: String = name(text)
        val smallest: String =
            components.values
                .filterIsInstance<JsonObject>()
                .firstOrNull {
                    id.startsWith("${it.getValue("mainInstanceId").jsonPrimitive.content}-")
                }
                ?.getValue("annotation")
                ?.jsonPrimitive
                ?.content
                ?.lines()
                ?.firstOrNull { it.startsWith("@shrink: ${name.substringBefore(" @")} = ") }
                ?.substringAfter(" = ") ?: return usualRoom(text)
        val lines: String = name.substringAfter("@lines: ", "1").substringBefore(" @")
        return mapOf(
            "room" to """{"lines": $lines, "tooLong": "shrink", "smallest": "$smallest"}"""
        )
    }

    private fun usualRoom(text: JsonObject): Map<String, String> =
        when {
            text["type"]?.jsonPrimitive?.contentOrNull != "text" -> emptyMap()
            "@lines" in name(text) -> emptyMap()
            text["growType"]?.jsonPrimitive?.contentOrNull == "auto-width" ->
                mapOf("room" to """{"lines": 1, "tooLong": "ellipsis"}""")
            else -> mapOf("room" to """{"tooLong": "wrap"}""")
        }

    private fun layer(
        layer: JsonObject,
        says: Map<String, String>,
        room: Map<String, String>,
    ): JsonObject {
        val id: String = layer["id"]?.jsonPrimitive?.contentOrNull ?: return layer
        val name: String = name(layer)
        val screen: String? = screen(name)
        val marks: List<String> = name.split(" @").drop(1)
        val parts: Map<String, String> =
            if (screen == null) says + partsOf(marks) + room else mapOf("screen" to screen)
        if (parts.isEmpty()) return layer
        val data: Map<String, String> = parts.mapValues { (_, value) ->
            """{"of": "$id", "value": $value}"""
        }
        val bare: String = if (screen == null) name.substringBefore(" @") else "Board $id"
        return JsonObject(
            layer + mapOf("name" to JsonPrimitive(bare), "pluginData" to pluginData(data))
        )
    }

    /** With `@data` next to its `@string`, the app chooses the string. */
    private fun partsOf(marks: List<String>): Map<String, String> {
        val parts: Map<String, String> = (marks - "data").associate(::part)
        val text: String = parts["text"]?.takeIf { "data" in marks } ?: return parts
        return parts + ("text" to text.replaceFirst("{", "{\"chosen\": true, "))
    }

    /** The part of Blueprint that says a [mark] of a layer. */
    private fun part(mark: String): Pair<String, String> {
        val value: String = mark.substringAfter(": ", "")
        return when (mark.substringBefore(":")) {
            "navigation" -> "navigation" to "true"
            "navigate" ->
                "click" to
                    """{"kind": "screen", "id": "${boards.getValue(value)}", "name": "$value"}"""
            "external" -> "click" to """{"kind": "outside", "name": "$value"}"""
            "missing" -> "click" to """{"kind": "missing", "name": "$value"}"""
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
                if ("@entry" in marks) {
                    val opener: String = marks.substringAfter("@entry: ", "").substringBefore(" @")
                    add("\"outside\": ${if (opener.isEmpty()) "true" else "\"$opener\""}")
                }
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
