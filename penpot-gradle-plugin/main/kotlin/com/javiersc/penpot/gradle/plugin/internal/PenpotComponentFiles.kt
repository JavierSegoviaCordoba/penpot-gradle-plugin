package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The names of the components of a design, as the groups of a report, and their mains. */
internal object PenpotComponentFiles {

    /** The key of the components with the mains that the screens copy, by component. */
    const val Copies: String = "copies"

    /** The mains of the [components], as [PenpotComponents.extract] gives them. */
    fun mains(components: JsonObject): Map<String, List<JsonObject>> =
        components.child(Copies).orEmpty().keys.associateWith {
            components.child(Copies)!!.objects(it)
        }

    /** The main of [mains] of a component and its variant. */
    fun finder(
        mains: Map<String, List<JsonObject>>
    ): (component: String, properties: JsonElement?) -> JsonObject? = { component, properties ->
        mains[component].orEmpty().variant(properties)
    }

    private fun List<JsonObject>.variant(properties: JsonElement?): JsonObject? = firstOrNull {
        it.child("copy")?.get("properties") == properties
    }

    /**
     * The directory of the file of the component [name], as `actions`, empty without a group.
     */
    fun group(name: String): String = path(name).substringBeforeLast("/", "")

    /** The path of the file of the component [name], as `actions/button.json`. */
    fun path(name: String): String =
        name
            .split("/")
            .map(PenpotDesignJson::slug)
            .filter(String::isNotEmpty)
            .ifEmpty { listOf("component") }
            .joinToString("/", postfix = ".json")
}
