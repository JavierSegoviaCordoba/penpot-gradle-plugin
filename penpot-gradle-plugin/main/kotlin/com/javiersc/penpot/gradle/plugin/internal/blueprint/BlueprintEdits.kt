package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGroups
import com.javiersc.penpot.gradle.plugin.internal.PenpotLinkMarks
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The names of the layers and the annotations of the mains that change, and the files with them.
 */
internal class BlueprintEdits(
    private val reader: BlueprintReader,
    private val screens: BlueprintScreenName,
    /** The groups of the components that are icons and images. */
    val drawings: PenpotDrawingGroups,
) {
    private val names: MutableMap<BlueprintLayer, BlueprintEdit> = mutableMapOf()

    private val annotations: MutableMap<Pair<BlueprintFile, String>, BlueprintEdit> = mutableMapOf()

    /** The boards of the screens, whose whole name is the one of what Blueprint says. */
    private val boards: MutableSet<BlueprintLayer> = mutableSetOf()

    /** The boards that aren't screens. */
    private val skipped: MutableSet<BlueprintLayer> = mutableSetOf()

    /** How the name of [layer] changes. */
    fun name(layer: BlueprintLayer): BlueprintEdit = names.getOrPut(layer, ::BlueprintEdit)

    /** How the annotation of a [component] of [file], or of one of its variants, changes. */
    fun annotation(file: BlueprintFile, component: String): BlueprintEdit =
        annotations.getOrPut(file to component, ::BlueprintEdit)

    /**
     * How the ones of all the variants of [component] change: what an annotation says of a layer is
     * the same in all of them, also in the ones without that layer.
     */
    fun annotationOfAll(file: BlueprintFile, component: String): BlueprintAnnotations {
        val name: String = file.fullName(component)
        return BlueprintAnnotations(
            file.components.keys.filter { file.fullName(it) == name }.map { annotation(file, it) }
        )
    }

    fun screen(board: BlueprintLayer) {
        boards += board
    }

    /** Takes a [board] out of its page. Its layers stay, as it can have the mains of components. */
    fun skip(board: BlueprintLayer) {
        skipped += board
    }

    /** The JSON of [file] with its new names and annotations, or itself without them. */
    fun applied(file: BlueprintFile): JsonObject {
        val data: JsonObject = file.json.child("data") ?: return file.json
        val components: Map<String, JsonElement> =
            data.child("components").orEmpty().mapValues { (id, component) ->
                val edit: BlueprintEdit? = annotations[file to id]
                if (component !is JsonObject || edit == null || edit.isEmpty) component
                else {
                    val annotation: String =
                        edit.annotation(component.string("annotation").orEmpty())
                    JsonObject(component + ("annotation" to JsonPrimitive(annotation)))
                }
            }
        val pages: Map<String, JsonElement> =
            file.pages.mapValues { (_, page) ->
                val objects: Map<String, JsonElement> =
                    page.child("objects").orEmpty().mapValues { (id, json) ->
                        file.layers[id]?.let(::applied) ?: root(file, json)
                    }
                JsonObject(page + ("objects" to JsonObject(objects)))
            }
        val changed: Map<String, JsonElement> = buildMap {
            if ("components" in data) put("components", JsonObject(components))
            if ("pagesIndex" in data) put("pagesIndex", JsonObject(pages))
        }
        return JsonObject(file.json + ("data" to JsonObject(data + changed)))
    }

    /** The [root] of a page of [file], without the boards that aren't screens. */
    private fun root(file: BlueprintFile, root: JsonElement): JsonElement {
        val ids: Set<String> = skipped.filter { it.file == file }.map { it.id }.toSet()
        if (ids.isEmpty() || root !is JsonObject) return root
        val shapes: List<String> = root.strings("shapes") - ids
        return JsonObject(root + ("shapes" to JsonArray(shapes.map(::JsonPrimitive))))
    }

    private fun applied(layer: BlueprintLayer): JsonObject {
        val name: String = nameOf(layer)
        val isRenamed: Boolean = names[layer]?.isRenamed == true
        if (name == layer.name && !isRenamed) return layer.json
        val touched: List<String> = layer.json.strings("touched")
        return JsonObject(
            buildMap {
                putAll(layer.json)
                put("name", JsonPrimitive(name))
                if (isRenamed && NameGroup !in touched) {
                    put("touched", JsonArray((touched + NameGroup).map(::JsonPrimitive)))
                }
            }
        )
    }

    private val written: MutableMap<BlueprintLayer, String> = mutableMapOf()

    /** The new name of [layer]. A layer of a copy with the name of its main has the new one too. */
    private fun nameOf(layer: BlueprintLayer): String {
        written[layer]?.let {
            return it
        }
        // In a circle, which Penpot never writes, the name is the one that it has
        written[layer] = layer.name
        val origin: BlueprintLayer? = reader.origin(layer)?.takeIf { it.name == layer.name }
        val base: String = origin?.let(::nameOf) ?: layer.name
        val name: String =
            if (layer in boards) screens.of(layer)
            else names[layer]?.let { it.name(base, layer.isText) + linksOfMain(layer, it) } ?: base
        written[layer] = name
        return name
    }

    /**
     * The links of the main of [layer], which a renamed layer loses: a text that Penpot named after
     * its new words still has them, and it is the [edit] who renames it.
     */
    private fun linksOfMain(layer: BlueprintLayer, edit: BlueprintEdit): String {
        if (!edit.isRenamed || NameGroup in layer.json.strings("touched")) return ""
        val main: BlueprintLayer = reader.origin(layer) ?: return ""
        if (main.name == layer.name || PenpotLinkMarks(layer.name).marks.isNotEmpty()) return ""
        return PenpotLinkMarks(nameOf(main)).marks.joinToString("") { " $it" }
    }

    companion object {
        /** What Penpot says of a layer that a copy renames. */
        const val NameGroup: String = "name-group"
    }
}

/** The annotations of the variants of a component. */
internal class BlueprintAnnotations(private val edits: List<BlueprintEdit>) {

    fun add(mark: BlueprintMark): Unit = edits.forEach { it.add(mark) }

    fun drop(isDropped: (String) -> Boolean): Unit = edits.forEach { it.drop(isDropped) }
}
