package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal fun PenpotScreensGenerator.literal(text: String): String =
    "\"" +
        text.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n") +
        "\""

internal fun PenpotScreensGenerator.tokenNames(tokens: JsonObject): Set<String> {
    val names: MutableSet<String> = mutableSetOf()
    fun walk(node: JsonObject, prefix: String) {
        if (node.containsKey("\$value")) {
            names += prefix
            return
        }
        node.forEach { (key, value) ->
            if (!key.startsWith("$") && value is JsonObject) {
                walk(value, if (prefix.isEmpty()) key else "$prefix.$key")
            }
        }
    }
    tokens.forEach { (set, value) ->
        if (!set.startsWith("$") && value is JsonObject) walk(value, "")
    }
    return names
}

internal fun PenpotScreensGenerator.shadowLayers(tokens: JsonObject): Map<String, Int> {
    val layers: MutableMap<String, Int> = mutableMapOf()
    fun walk(node: JsonObject, prefix: String) {
        if (node.containsKey("\$value")) {
            val value = node["\$value"]
            if (node.string("\$type") == "shadow" && value is JsonArray) {
                layers[prefix] = value.size
            }
            return
        }
        node.forEach { (key, value) ->
            if (!key.startsWith("$") && value is JsonObject) {
                walk(value, if (prefix.isEmpty()) key else "$prefix.$key")
            }
        }
    }
    tokens.forEach { (set, value) ->
        if (!set.startsWith("$") && value is JsonObject) walk(value, "")
    }
    return layers
}
