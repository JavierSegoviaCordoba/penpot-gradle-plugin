package com.javiersc.penpot.gradle.plugin.internal.blueprint

import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingGroups
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.facts
import com.javiersc.penpot.gradle.plugin.internal.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What the layers and the components of the files say, and the files with it. */
internal class BlueprintEdits(
    private val reader: BlueprintReader,
    private val screens: BlueprintScreenName,
    /** The groups of the components that are icons and images. */
    val drawings: PenpotDrawingGroups,
) {
    private val layers: MutableMap<BlueprintLayer, BlueprintEdit> = mutableMapOf()

    private val components: MutableMap<Pair<BlueprintFile, String>, BlueprintEdit> = mutableMapOf()

    /** The boards of the screens, whose whole name is the one of what Blueprint says. */
    private val boards: MutableSet<BlueprintLayer> = mutableSetOf()

    /** The boards that aren't screens. */
    private val skipped: MutableSet<BlueprintLayer> = mutableSetOf()

    /** What [layer] says. */
    fun layer(layer: BlueprintLayer): BlueprintEdit = layers.getOrPut(layer, ::BlueprintEdit)

    /** What a [component] of [file], or one of its variants, says. */
    fun component(file: BlueprintFile, component: String): BlueprintEdit =
        components.getOrPut(file to component, ::BlueprintEdit)

    /**
     * What all the variants of [component] say: what a component says of one of its layers is the
     * same in all of them, also in the ones without that layer.
     */
    fun variants(file: BlueprintFile, component: String): BlueprintVariants {
        val name: String = file.fullName(component)
        return BlueprintVariants(
            file.components.keys.filter { file.fullName(it) == name }.map { component(file, it) }
        )
    }

    fun screen(board: BlueprintLayer) {
        boards += board
    }

    /** Takes a [board] out of its page. Its layers stay, as it can have the mains of components. */
    fun skip(board: BlueprintLayer) {
        skipped += board
    }

    /** The JSON of [file], whose layers and components have what they say. */
    fun applied(file: BlueprintFile): JsonObject {
        val data: JsonObject = file.json.child("data") ?: return file.json
        val written: Map<String, JsonElement> =
            data.child("components").orEmpty().mapValues { (id, component) ->
                val facts: JsonElement? = components[file to id]?.facts()?.json()
                if (component !is JsonObject || facts == null) component
                else JsonObject(component + (PenpotFacts.Key to facts))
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
            if ("components" in data) put("components", JsonObject(written))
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
        val facts: JsonElement? = factsOf(layer).json()
        if (name == layer.name && facts == null) return layer.json
        return JsonObject(
            layer.json +
                ("name" to JsonPrimitive(name)) +
                facts?.let { mapOf(PenpotFacts.Key to it) }.orEmpty()
        )
    }

    private val names: MutableMap<BlueprintLayer, String> = mutableMapOf()

    /** The new name of [layer]. A layer of a copy with the name of its main has the new one too. */
    private fun nameOf(layer: BlueprintLayer): String {
        names[layer]?.let {
            return it
        }
        // In a circle, which Penpot never writes, the name is the one that it has
        names[layer] = layer.name
        val origin: BlueprintLayer? = reader.origin(layer)?.takeIf { it.name == layer.name }
        val base: String = origin?.let(::nameOf) ?: layer.name
        val name: String =
            if (layer in boards) screens.of(layer) else layers[layer]?.name(base) ?: base
        names[layer] = name
        return name
    }

    private val facts: MutableMap<BlueprintLayer, PenpotFacts> = mutableMapOf()

    /** What [layer] says, over what the layer that it copies says. */
    private fun factsOf(layer: BlueprintLayer): PenpotFacts {
        facts[layer]?.let {
            return it
        }
        // In a circle, which Penpot never writes, it says nothing
        facts[layer] = PenpotFacts.None
        val said: PenpotFacts =
            if (layer in boards) screens.facts(layer)
            else {
                val origin: PenpotFacts = reader.origin(layer)?.let(::factsOf) ?: PenpotFacts.None
                layers[layer]?.facts(origin) ?: origin
            }
        facts[layer] = said
        return said
    }
}

/** The variants of a component, which say something together. */
internal class BlueprintVariants(private val edits: List<BlueprintEdit>) {

    fun add(fact: PenpotFact): Unit = edits.forEach { it.add(fact) }
}
