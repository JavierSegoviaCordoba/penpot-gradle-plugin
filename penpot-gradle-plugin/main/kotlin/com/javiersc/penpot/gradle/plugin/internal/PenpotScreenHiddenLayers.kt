package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * A layer that a copy of [component] hides in a screen, as the trailing text of a row: in the
 * variant of [properties], by its name in the component.
 */
internal data class PenpotHiddenLayer(
    val component: String,
    val properties: Map<String, String>,
    val layer: String,
)

internal object PenpotScreenHiddenLayers {

    /**
     * The layers that the copies of the screens hide, from the JSON of
     * [PenpotScreensExtractor]. A layer inside a copy inside another copy is one of the inner
     * component, unless the inner copy itself is hidden.
     */
    fun of(screensJson: String): List<PenpotHiddenLayer> {
        val root: JsonObject = Json.parseToJsonElement(screensJson) as JsonObject
        val found: MutableSet<PenpotHiddenLayer> = linkedSetOf()
        fun inCopy(layer: JsonObject, copy: JsonObject) {
            for (child: JsonObject in layer.objects("children")) {
                val name: String = child.string("name").orEmpty().trim()
                if (child.flag("hidden") == true) {
                    found += hidden(copy, name)
                    continue
                }
                val inner: JsonObject? = child.child("copy")
                if (inner != null) inCopy(child, inner) else inCopy(child, copy)
            }
        }
        fun inScreen(layer: JsonObject) {
            val copy: JsonObject? = layer.child("copy")
            if (copy != null) inCopy(layer, copy) else layer.objects("children").forEach(::inScreen)
        }
        root.objects("screens").forEach { screen -> screen.child("root")?.let(::inScreen) }
        return found.toList()
    }

    private fun hidden(copy: JsonObject, layer: String): PenpotHiddenLayer =
        PenpotHiddenLayer(
            component = copy.string("component").orEmpty(),
            properties =
                copy.child("properties").orEmpty().mapValues { (key, _) ->
                    copy.child("properties")?.string(key).orEmpty()
                },
            layer = layer,
        )

    private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())
}
