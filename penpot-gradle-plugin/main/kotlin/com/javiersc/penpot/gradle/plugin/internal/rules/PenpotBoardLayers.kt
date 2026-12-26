package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** Calls [look] with [node] and every layer inside it, each one with its names from the board. */
internal fun visitLayers(
    node: JsonObject,
    path: List<String> = emptyList(),
    look: (JsonObject, List<String>) -> Unit,
) {
    val here: List<String> = path + node.string("name").orEmpty()
    look(node, here)
    node.objects("children").forEach { visitLayers(it, here, look) }
}
