package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class PenpotScreenShapeExtractor(
    val components: Map<String, JsonObject>,
    /** The shapes of the library and of the file, by id, to find the main of a layer. */
    val libraryObjects: Map<String, JsonObject>,
    val drawings: PenpotDrawingGroups,
    /** The layers of a copy take the names of their mains; the ones of a main keep theirs. */
    val resolvesNames: Boolean = true,
) {
    /** The interactions of the layers of the board that it extracts, by layer id. */
    var interactions: Map<String, List<JsonObject>> = emptyMap()

    /** The links of the prototype of a layer, and the ones of the [marks] in its name. */
    internal fun interactions(
        shape: JsonObject,
        marks: List<String>,
        out: MutableMap<String, JsonElement>,
    ) {
        val links: List<JsonObject> =
            shape.string("id")?.let(interactions::get).orEmpty() +
                if (resolvesNames) marks.map(PenpotScreenLinks::interaction) else emptyList()
        // Nobody clicks a layer that isn't drawn
        val key: String =
            if (shape.flag("hidden") == true) PenpotScreenNotes.HiddenLinksKey else "interactions"
        if (links.isNotEmpty()) out[key] = JsonArray(links)
    }

    /** A layer of a screen, out of the copies. */
    fun screen(objects: JsonObject, shape: JsonObject, isRoot: Boolean = false): JsonObject? {
        if (!isRoot && shape.flag("hidden") == true) return null
        val fullName: String = shape.string("name").orEmpty()
        if (fullName.startsWith("hotspot", ignoreCase = true)) return null
        if (shape.string("componentId") != null) return copy(objects, shape, isRoot = true)
        val out: MutableMap<String, JsonElement> = mutableMapOf()
        // A click goes to a screen, and not to the marks of the board of a screen
        val links: PenpotLinkMarks? = if (isRoot) null else PenpotLinkMarks(fullName)
        val name: String = links?.name ?: fullName
        // A board says what only it does with marks in its name, as `filters @scroll:
        // horizontal`, which aren't its name, and a text the most lines that it takes, as
        // `title @lines: 2`. The board of the screen keeps its suffix
        val board: PenpotCopyMarks? =
            if (!isRoot && shape.string("type") == "frame") PenpotCopyMarks(name) else null
        val written: PenpotTextMarks? =
            if (shape.string("type") == "text") PenpotTextMarks(name) else null
        out["name"] = JsonPrimitive(board?.name ?: written?.name ?: name)
        val marks: List<String> = board?.marks ?: written?.marks.orEmpty()
        if (marks.isNotEmpty()) out["marks"] = JsonArray(marks.map(::JsonPrimitive))
        out["type"] = JsonPrimitive(shape.string("type").orEmpty())
        layout(shape, out)
        shadows(objects, shape, out)
        out += PenpotLayerEffects.of(shape, main = null)
        interactions(shape, links?.marks.orEmpty(), out)
        (shape["content"] as? JsonObject)?.let { content ->
            out["text"] = JsonPrimitive(PenpotScreensExtractor.text(content))
            PenpotStrongWords.of(content)
                .ifEmpty { null }
                ?.let { words ->
                    out[PenpotStrongWords.Key] = JsonArray(words.map(::JsonPrimitive))
                }
            lines(shape, out)
            textAlign(content)?.let { out["textAlign"] = JsonPrimitive(it) }
        }
        val children: List<JsonObject> =
            shape.strings("shapes").reversed().mapNotNull { id ->
                (objects[id] as? JsonObject)?.let { child ->
                    screen(objects, child)?.let { offsets(it, child, shape) }
                }
            }
        if (children.isNotEmpty()) out["children"] = JsonArray(children)
        val hidden: List<String> =
            shape
                .strings("shapes")
                .mapNotNull { (objects[it] as? JsonObject) }
                .filter { it.flag("hidden") == true }
                .map { it.string("name").orEmpty().trim() }
        if (hidden.isNotEmpty()) {
            out[PenpotScreenNotes.HiddenLayersKey] =
                JsonArray(hidden.reversed().map(::JsonPrimitive))
        }
        return JsonObject(out)
    }

    /**
     * A layer with an absolute position, or in a board without a flex layout, with its distances to
     * the sides of its [parent], as `{"top": 0, "left": 0, "bottom": 763, "right": 0}`, which say
     * where it is pinned.
     */
    internal fun offsets(layer: JsonObject, shape: JsonObject, parent: JsonObject): JsonObject {
        val free: Boolean = parent.string("type") == "frame" && parent.string("layout") == null
        if (layer.flag("absolute") != true && !free) return layer
        val x: Double = shape.double("x") ?: return layer
        val y: Double = shape.double("y") ?: return layer
        val parentX: Double = parent.double("x") ?: return layer
        val parentY: Double = parent.double("y") ?: return layer
        val width: Double = shape.double("width") ?: 0.0
        val height: Double = shape.double("height") ?: 0.0
        val offsets =
            JsonObject(
                mapOf(
                    "top" to JsonPrimitive(y - parentY),
                    "left" to JsonPrimitive(x - parentX),
                    "bottom" to
                        JsonPrimitive((parentY + (parent.double("height") ?: 0.0)) - (y + height)),
                    "right" to
                        JsonPrimitive((parentX + (parent.double("width") ?: 0.0)) - (x + width)),
                )
            )
        return JsonObject(layer + ("offsets" to offsets))
    }
}
