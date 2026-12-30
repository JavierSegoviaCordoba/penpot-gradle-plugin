package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotLines
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.facts
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Penpot files as `get-file` answers them, with what Penpot Blueprint saves in their layers. */
internal object BlueprintFiles {

    /** A layer, with the [data] of Blueprint, the JSON of each part by its key. */
    class Layer(
        val id: String,
        val name: String,
        val type: String,
        val data: Map<String, String>,
        val properties: Map<String, JsonElement>,
        val layers: List<Layer>,
    ) {
        fun json(): JsonObject =
            JsonObject(
                buildMap {
                    put("id", JsonPrimitive(id))
                    put("name", JsonPrimitive(name))
                    put("type", JsonPrimitive(type))
                    // Penpot lists them from the bottom one
                    put("shapes", JsonArray(layers.reversed().map { JsonPrimitive(it.id) }))
                    if (data.isNotEmpty()) put("pluginData", pluginData(data))
                    putAll(properties)
                }
            )

        fun all(): List<Layer> = listOf(this) + layers.flatMap(Layer::all)
    }

    private fun pluginData(data: Map<String, String>): JsonObject =
        JsonObject(
            mapOf("penpotBlueprint" to JsonObject(data.mapValues { JsonPrimitive(it.value) }))
        )

    /** What [parts] say, as Blueprint saves it in the layer [id]. */
    private fun saved(id: String, parts: Map<String, String>): Map<String, String> =
        parts.mapValues { (_, value) ->
            """{"of": "$id", "value": $value}"""
        }

    /** A board; [more] are its other properties, in JSON. */
    fun board(
        id: String,
        name: String,
        vararg layers: Layer,
        says: Map<String, String> = emptyMap(),
        more: String = "{}",
    ): Layer = Layer(id, name, "frame", saved(id, says), properties(more), layers.toList())

    /** A text that takes all its lines, as each one has to say its room, unless [says] has it. */
    fun text(
        id: String,
        name: String,
        words: String,
        says: Map<String, String> = emptyMap(),
    ): Layer = textWithoutRoom(id, name, words, mapOf("room" to Wraps) + says)

    fun textWithoutRoom(
        id: String,
        name: String,
        words: String,
        says: Map<String, String> = emptyMap(),
    ): Layer =
        Layer(id, name, "text", saved(id, says), mapOf("content" to content(words)), emptyList())

    private const val Wraps: String = """{"tooLong": "wrap"}"""

    private fun content(words: String): JsonObject =
        JsonObject(
            mapOf(
                "type" to JsonPrimitive("root"),
                "children" to
                    JsonArray(
                        listOf(
                            JsonObject(
                                mapOf(
                                    "type" to JsonPrimitive("paragraph"),
                                    "children" to
                                        JsonArray(
                                            listOf(
                                                JsonObject(mapOf("text" to JsonPrimitive(words)))
                                            )
                                        ),
                                )
                            )
                        )
                    ),
            )
        )

    private fun properties(json: String): Map<String, JsonElement> =
        Json.parseToJsonElement(json) as JsonObject

    /** What a copy changes of a layer of its component. */
    class Change(
        val name: String? = null,
        val words: String? = null,
        val says: Map<String, String> = emptyMap(),
    )

    /**
     * A copy of [main] as Penpot makes it, with its data: the copy says [says], and its layers what
     * [changes] has by their names.
     */
    fun copy(
        id: String,
        name: String,
        main: Layer,
        says: Map<String, String> = emptyMap(),
        changes: Map<String, Change> = emptyMap(),
        more: String = "{}",
    ): Layer {
        fun of(layer: Layer): Layer {
            val isRoot: Boolean = layer === main
            val own: String = if (isRoot) id else "$id-${layer.id}"
            val change: Change = (if (isRoot) null else changes[layer.name]) ?: Change()
            val words: Map<String, JsonElement> =
                change.words?.let { mapOf("content" to content(it)) }.orEmpty()
            val component: Map<String, JsonElement> =
                if (isRoot && "componentId" !in main.properties) {
                    mapOf("componentId" to JsonPrimitive("c-${main.id}"))
                } else emptyMap()
            return Layer(
                id = own,
                name = if (isRoot) name else change.name ?: layer.name,
                type = layer.type,
                data = layer.data + saved(own, if (isRoot) says else change.says),
                properties =
                    layer.properties +
                        words +
                        component +
                        ("shapeRef" to JsonPrimitive(layer.id)) +
                        if (isRoot) properties(more) else emptyMap(),
                layers = layer.layers.map(::of),
            )
        }
        return of(main)
    }

    /** The component of [main], with its [variant] as `state=focused`. */
    class Component(
        val main: Layer,
        val name: String,
        val group: String = "Forms",
        val annotation: String = "",
        val variant: String? = null,
    )

    /**
     * A file with [boards] and the mains of [components]; [data] is what Blueprint saves in it. It
     * has another page for each one of [otherPages], with its boards.
     */
    fun file(
        name: String,
        boards: List<Layer>,
        components: List<Component> = emptyList(),
        data: Map<String, String> = emptyMap(),
        otherPages: List<List<Layer>> = emptyList(),
    ): JsonObject {
        val mains: List<Layer> = components.map { component ->
            val main: Layer = component.main
            Layer(
                main.id,
                main.name,
                main.type,
                main.data,
                main.properties + ("componentId" to JsonPrimitive("c-${main.id}")),
                main.layers,
            )
        }
        val pages: Map<String, JsonObject> =
            mapOf("page" to page("Page", boards + mains)) +
                otherPages.withIndex().associate { (index, others) ->
                    "page-${index + 2}" to page("Page ${index + 2}", others)
                }
        return JsonObject(
            mapOf(
                "name" to JsonPrimitive(name),
                "data" to
                    JsonObject(
                        buildMap {
                            put("pagesIndex", JsonObject(pages))
                            put("components", JsonObject(components.associate { json(it) }))
                            if (data.isNotEmpty()) put("pluginData", pluginData(data))
                        }
                    ),
            )
        )
    }

    /** The root of every page of Penpot has the same id. */
    private fun page(name: String, layers: List<Layer>): JsonObject {
        val root =
            Layer(
                PenpotScreensExtractor.RootId,
                "Root",
                "frame",
                emptyMap(),
                emptyMap(),
                layers,
            )
        val objects = JsonObject(root.all().associate { it.id to it.json() })
        return JsonObject(mapOf("name" to JsonPrimitive(name), "objects" to objects))
    }

    private fun json(component: Component): Pair<String, JsonObject> {
        val id = "c-${component.main.id}"
        val properties: List<JsonObject> =
            component.variant
                ?.split(", ")
                ?.map { it.split("=") }
                .orEmpty()
                .map { (name, value) ->
                    JsonObject(
                        mapOf("name" to JsonPrimitive(name), "value" to JsonPrimitive(value))
                    )
                }
        return id to
            JsonObject(
                mapOf(
                    "id" to JsonPrimitive(id),
                    "name" to JsonPrimitive(component.name),
                    "path" to JsonPrimitive(component.group),
                    "mainInstanceId" to JsonPrimitive(component.main.id),
                    "mainInstancePage" to JsonPrimitive("page"),
                    "annotation" to JsonPrimitive(component.annotation),
                    "variantProperties" to JsonArray(properties),
                )
            )
    }
}

/** The design of some files, by their ids. */
internal fun design(
    vararg files: Pair<String, JsonObject>,
    tokens: String = "{}",
): BlueprintDesign = BlueprintDesign.read(files.toMap(), tokens = { tokens })

private fun BlueprintDesign.layer(id: String): JsonObject =
    files.values
        .flatMap { file ->
            file.child("data")?.child("pagesIndex").orEmpty().values.mapNotNull {
                (it as? JsonObject)?.child("objects")?.child(id)
            }
        }
        .first()

/** The name that the generation reads in the layer [id]. */
internal fun BlueprintDesign.name(id: String): String = layer(id).string("name").orEmpty()

/** What the layer [id] says, but the room of a text that takes all its lines. */
internal fun BlueprintDesign.says(id: String): List<PenpotFact> =
    allSays(id) - PenpotFact.Lines(PenpotLines.All)

internal fun BlueprintDesign.allSays(id: String): List<PenpotFact> = layer(id).facts.all

/** The ids of the boards of the pages of [file]. */
internal fun BlueprintDesign.tops(file: String): List<String> =
    files.getValue(file).child("data")?.child("pagesIndex").orEmpty().values.flatMap { page ->
        (page as JsonObject)
            .child("objects")
            ?.child(PenpotScreensExtractor.RootId)
            ?.strings("shapes")
            .orEmpty()
    }

/** What the component of the main [id] says. */
internal fun BlueprintDesign.componentSays(id: String): List<PenpotFact> =
    files.values.firstNotNullOf { it.child("data")?.child("components")?.child("c-$id") }.facts.all
