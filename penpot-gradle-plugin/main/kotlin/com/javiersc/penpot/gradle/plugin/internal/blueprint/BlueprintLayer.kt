package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreensExtractor
import com.javiersc.penpot.gradle.plugin.internal.asObject
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.flag
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The shared plugin data of Penpot Blueprint, as `get-file` answers it. */
internal object BlueprintData {

    /**
     * The namespace. The API writes the keys of its JSON in camel case, so `penpot-blueprint` is
     * `penpotBlueprint` there, but a file can have it as Penpot keeps it.
     */
    private val Namespaces: Set<String> =
        setOf("penpotBlueprint", "penpot-blueprint", "shared/penpot-blueprint")

    /** What [owner], a file or a layer, has, by key. Without a text a key is as if it wasn't. */
    fun of(owner: JsonObject): Map<String, String> {
        val all: JsonObject = owner.child("pluginData") ?: return emptyMap()
        val found: JsonObject = Namespaces.firstNotNullOfOrNull(all::child) ?: return emptyMap()
        return found
            .mapValues { (_, value) ->
                // It is always a text. Another thing is told as what can't be read
                (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: value.toString()
            }
            .filterValues(String::isNotEmpty)
    }
}

/** A layer of a Penpot [file] of the design. */
internal class BlueprintLayer(val file: BlueprintFile, val id: String, val json: JsonObject) {

    val name: String = json.string("name").orEmpty()

    /** The name that the generation reads: an `@` in it says nothing. */
    val plainName: String = name.plain()

    val type: String = json.string("type").orEmpty()

    val isText: Boolean = type == "text"

    val isFrame: Boolean = type == "frame"

    /** The component that it is a copy of, or the one whose main it is. */
    val component: String? = json.string("componentId")

    /** The layer that it copies. */
    val origin: String? = json.string("shapeRef")

    val children: List<String> = json.strings("shapes")

    /** What it says, if it is a text. */
    val words: String by lazy { json.child("content")?.let(PenpotScreensExtractor::text).orEmpty() }

    /** What Blueprint has saved in it, by key. */
    val data: Map<String, String> = BlueprintData.of(json)
}

/** A Penpot file of the design. */
internal class BlueprintFile(val id: String, val json: JsonObject) {

    val name: String = json.string("name").orEmpty().ifEmpty { id }

    private val content: JsonObject = json.child("data") ?: JsonObject(emptyMap())

    val pages: Map<String, JsonObject> =
        content.child("pagesIndex").orEmpty().mapValues { (id, page) ->
            page.asObject("the page $id of the Penpot file $name")
        }

    /** The layers of all of its pages, by id, without the root of each page, which has the same. */
    val layers: Map<String, BlueprintLayer> = buildMap {
        pages.values.forEach { page ->
            (page.child("objects").orEmpty() - PenpotScreensExtractor.RootId).forEach { (id, layer)
                ->
                put(id, BlueprintLayer(this@BlueprintFile, id, layer.asObject("the layer $id")))
            }
        }
    }

    /** The boards of its pages, and the other layers that are out of any board. */
    val tops: List<BlueprintLayer> =
        pages.values
            .flatMap { page ->
                page
                    .child("objects")
                    ?.child(PenpotScreensExtractor.RootId)
                    ?.strings("shapes")
                    .orEmpty()
            }
            .mapNotNull(layers::get)

    /** Its components by id, without the deleted ones. */
    val components: Map<String, JsonObject> =
        content
            .child("components")
            .orEmpty()
            .mapValues { (id, component) -> component.asObject("the component $id") }
            .filterValues { it.flag("deleted") != true }

    /** The component of each main, by the id of the layer. */
    val mains: Map<String, String> =
        components.entries
            .mapNotNull { (id, component) -> component.string("mainInstanceId")?.let { it to id } }
            .toMap()

    /** What Blueprint has saved in the file, by key. */
    val data: Map<String, String> = BlueprintData.of(content)
}
