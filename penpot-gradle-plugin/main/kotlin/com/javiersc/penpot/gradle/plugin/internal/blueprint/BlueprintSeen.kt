package com.javiersc.penpot.gradle.plugin.internal.blueprint

import kotlinx.serialization.json.JsonObject

/** What a layer is: what somebody said of it, over what the layers that it copies say. */
internal class BlueprintSeen(
    /** What somebody said of this layer; null is what it takes away. */
    val own: Map<BlueprintKey, BlueprintPart?>,
    /** What it would be if nobody had said anything of it. */
    val inherited: Map<BlueprintKey, BlueprintPart>,
    /** The layer that says each part. */
    val sayers: Map<BlueprintKey, BlueprintLayer>,
) {
    /** All that it is. */
    val all: Map<BlueprintKey, BlueprintPart> = buildMap {
        putAll(inherited)
        own.forEach { (key, part) -> if (part == null) remove(key) else put(key, part) }
    }

    inline fun <reified T : BlueprintPart> find(): T? = all.values.firstNotNullOfOrNull { it as? T }

    inline fun <reified T : BlueprintPart> findInherited(): T? =
        inherited.values.firstNotNullOfOrNull { it as? T }

    val isEmpty: Boolean = own.isEmpty() && inherited.isEmpty()

    /** Somebody said that this board isn't a screen, as a sheet of icons or a page of notes. */
    val isNotScreen: Boolean = BlueprintKey.Screen in own && own[BlueprintKey.Screen] == null
}

/** Finds what each layer of the [files] is, with the rules of Blueprint for the copies. */
internal class BlueprintReader(
    private val files: List<BlueprintFile>,
    private val problems: BlueprintProblems,
) {
    private class Saved(val writtenFor: String, val part: BlueprintPart?)

    private val saved: MutableMap<BlueprintLayer, Map<BlueprintKey, Saved>> = mutableMapOf()

    private val seen: MutableMap<BlueprintLayer, BlueprintSeen> = mutableMapOf()

    /** The layer that [layer] copies, or null without it in the design. */
    fun origin(layer: BlueprintLayer): BlueprintLayer? = layer.origin?.let { find(it, layer.file) }

    /** The layer with this [id], first the one of [file]. */
    fun find(id: String, file: BlueprintFile): BlueprintLayer? =
        file.layers[id] ?: files.firstNotNullOfOrNull { it.layers[id] }

    /** The component with this [id], first the one of [file]. */
    fun component(id: String, file: BlueprintFile): JsonObject? =
        file.components[id] ?: files.firstNotNullOfOrNull { it.components[id] }

    /** The ids of the layers that [layer] copies, the nearest one first. */
    private fun origins(layer: BlueprintLayer): List<String> {
        val ids: MutableSet<String> = linkedSetOf()
        var next: BlueprintLayer? = layer
        while (next != null) {
            // A circle, which Penpot never writes, has an end too
            val id: String = next.origin?.takeIf(ids::add) ?: break
            next = find(id, next.file)
        }
        return ids.toList()
    }

    fun see(layer: BlueprintLayer): BlueprintSeen =
        seen.getOrPut(layer) {
            val origins: List<String> = origins(layer)
            val inherited: MutableMap<BlueprintKey, BlueprintPart?> = mutableMapOf()
            val sayers: MutableMap<BlueprintKey, BlueprintLayer> = mutableMapOf()
            fun say(
                sayer: BlueprintLayer,
                copied: List<String>,
            ): Map<BlueprintKey, BlueprintPart?> {
                // Penpot copies the data of a layer to its copies, which didn't say it
                val own =
                    saved(sayer)
                        .filterValues { it.writtenFor !in copied }
                        .mapValues { it.value.part }
                own.keys.forEach { sayers[it] = sayer }
                return own
            }
            origins.withIndex().reversed().forEach { (index, id) ->
                find(id, layer.file)?.let { inherited += say(it, origins.drop(index + 1)) }
            }
            BlueprintSeen(
                own = say(layer, origins),
                inherited =
                    inherited.entries.mapNotNull { (key, part) -> part?.let { key to it } }.toMap(),
                sayers = sayers,
            )
        }

    private fun saved(layer: BlueprintLayer): Map<BlueprintKey, Saved> =
        saved.getOrPut(layer) {
            if (layer.data.isEmpty()) return@getOrPut emptyMap()
            val copied: Map<String, String> = origin(layer)?.data.orEmpty()
            layer.data.entries
                .mapNotNull { (name, text) ->
                    try {
                        val key: BlueprintKey =
                            BlueprintKey.entries.firstOrNull { it.key == name }
                                ?: throw BlueprintValueException(
                                    "this version of the plugin doesn't know it"
                                )
                        key to read(key, text)
                    } catch (exception: BlueprintValueException) {
                        // The copies of a layer have its data, and its fault is told once
                        if (copied[name] != text) {
                            problems.unreadable(where(layer), name, exception.message)
                        }
                        null
                    }
                }
                .toMap()
        }

    private fun read(key: BlueprintKey, text: String): Saved =
        BlueprintValue.parse(text).fields().run {
            val writtenFor: String = get("of").string()
            val value: BlueprintValue = get("value")
            only(
                Saved(writtenFor, if (value.isNull) null else BlueprintPartReader.read(key, value))
            )
        }

    /** Where [layer] is, to find it in Penpot. */
    private fun where(layer: BlueprintLayer): String {
        val around: MutableList<String> = mutableListOf(layer.name)
        val visited: MutableSet<String> = mutableSetOf(layer.id)
        var parent: BlueprintLayer? = layer.parent()
        while (parent != null && visited.add(parent.id)) {
            around += parent.name
            parent = parent.parent()
        }
        return "`${around.reversed().joinToString(" > ")}` of the Penpot file `${layer.file.name}`"
    }

    private fun BlueprintLayer.parent(): BlueprintLayer? = parents(file)[id]

    private val parentsOf: MutableMap<BlueprintFile, Map<String, BlueprintLayer>> = mutableMapOf()

    /** The parent of each layer of [file], but the ones out of any board. */
    private fun parents(file: BlueprintFile): Map<String, BlueprintLayer> =
        parentsOf.getOrPut(file) {
            val tops: Set<String> = file.tops.map { it.id }.toSet()
            file.layers.values
                .flatMap { parent -> parent.children.map { it to parent } }
                .filter { (child, _) -> child !in tops }
                .toMap()
        }
}
