package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The layer [name] in a copy, out of the copies inside it, or else inside them: the component draws
 * the layers of a copy inside it that isn't a slot as its own, as the icon of the box of a
 * checkbox, so they are its parameters too.
 */
internal fun findLayer(node: JsonObject, name: String): JsonObject? {
    // A layer with the name of others, with the one of its board, as `header › title`
    val board: String = name.substringBeforeLast(LayerPathSeparator, missingDelimiterValue = "")
    if (board.isNotEmpty()) {
        val layer: String = name.substringAfterLast(LayerPathSeparator)
        return findLayer(node, board)?.let { inside ->
            // Its own layer before the one with that name of a board inside it
            inside.objects("children").firstOrNull { it.string("name") == layer }
                ?: findLayer(inside, layer)
        }
    }
    return findLayer(node, name, intoCopies = false) ?: findLayer(node, name, intoCopies = true)
}

private fun findLayer(node: JsonObject, name: String, intoCopies: Boolean): JsonObject? {
    for (child: JsonObject in node.objects("children")) {
        if (child.string("name") == name) return child
        if (intoCopies || child.child("copy") == null)
            findLayer(child, name, intoCopies)?.let {
                return it
            }
    }
    return null
}

/** Between the name of a board and the one of a layer inside it: see [findLayer]. */
internal const val LayerPathSeparator: String = " › "
