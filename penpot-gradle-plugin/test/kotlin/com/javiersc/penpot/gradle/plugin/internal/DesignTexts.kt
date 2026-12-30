package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

// The tests write the parts of a design as texts, which are easier to read, and the generation
// carries them parsed

/** The JSON object that [text] is. */
internal fun parsed(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

internal fun PenpotComponents.parse(components: String): List<PenpotComponent> =
    parse(parsed(components))

internal fun PenpotComponents.parseDrawings(components: String): PenpotDrawings =
    parseDrawings(parsed(components))
