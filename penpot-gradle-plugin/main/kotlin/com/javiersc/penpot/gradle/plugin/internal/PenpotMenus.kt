package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The floating menus that the design draws in a board without the suffix `(menu)`: no window is as
 * narrow as them, so they can't be screens.
 */
internal object PenpotMenus {

    /** The key of a board that is a menu for its size, as its name doesn't say it. */
    const val UnnamedKey: String = "unnamedMenu"

    /** The width of the narrowest window, a small phone. */
    private const val NarrowestWindow: Double = 320.0

    /**
     * The screens file [screensJson] with the suffix `(menu)` in the boards of the screens that are
     * menus for their size, and in the links to them.
     */
    fun named(screensJson: String): String {
        val root: JsonObject = Json.parseToJsonElement(screensJson) as JsonObject
        val screens: List<JsonObject> = root.objects("screens")
        val names: Set<String> =
            screens
                .groupBy { it.string("screen").orEmpty() }
                .filter { (name, boards) ->
                    PenpotOverlayKind.of(name) == null &&
                        boards.any(::isUnderAnyWindow) &&
                        boards.all { it.child("root")?.string("layoutItemVSizing") == "auto" }
                }
                .keys
        if (names.isEmpty()) return screensJson
        val out: List<JsonObject> = screens.map { screen ->
            val board: JsonObject = screen.child("root") ?: return@map screen
            val linked = JsonObject(screen + ("root" to linked(board, names)))
            val name: String = screen.string("screen").orEmpty()
            if (name !in names) linked
            else
                JsonObject(
                    linked +
                        ("screen" to JsonPrimitive(menu(name))) +
                        (UnnamedKey to JsonPrimitive(true))
                )
        }
        return JsonObject(root + ("screens" to JsonArray(out))).toString()
    }

    private fun menu(name: String): String = "$name (${PenpotOverlayKind.Menu.suffix})"

    private fun isUnderAnyWindow(board: JsonObject): Boolean =
        board.child("root")?.double("width")?.let { it < NarrowestWindow } == true

    /** The [layer] with the links to the menus [names] with their new name. */
    private fun linked(layer: JsonObject, names: Set<String>): JsonObject {
        val children: List<JsonObject> = layer.objects("children")
        val drawn: List<JsonObject> = children.map { linked(it, names) }
        val links: List<JsonObject> = layer.objects("interactions")
        val named: List<JsonObject> = links.map { link ->
            val screen: String? = link.string("screen")?.takeIf { it in names }
            if (screen == null) link
            else JsonObject(link + ("screen" to JsonPrimitive(menu(screen))))
        }
        val changed: Map<String, JsonElement> = buildMap {
            if (named != links) put("interactions", JsonArray(named))
            // A big design is not copied: most of its layers have no link to a menu
            if (children.zip(drawn).any { (old, new) -> old !== new }) {
                put("children", JsonArray(drawn))
            }
        }
        return if (changed.isEmpty()) layer else JsonObject(layer + changed)
    }
}
