package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The minimum sizes that Penpot doesn't apply: a board that hugs its layers is as large as they
 * are, whatever its minimum says. The code applies them, so the app has it larger than the design.
 */
internal object PenpotIgnoredLimits {

    /** The layers of [board], out of the copies, that are under their minimum, and what to do. */
    fun messages(board: JsonObject): List<Pair<List<String>, String>> {
        val found: MutableList<Pair<List<String>, String>> = mutableListOf()
        fun visit(layer: JsonObject, path: List<String>) {
            if (layer.flag("hidden") == true) return
            // The ones of a copy are of its component
            if (path.isNotEmpty() && ("copy" in layer || "component" in layer)) return
            Sizes.mapNotNullTo(found) { size -> size.message(layer)?.let { path to it } }
            layer.objects("children").forEach { visit(it, path + it.string("name").orEmpty()) }
        }
        visit(board, emptyList())
        return found
    }

    private class Size(
        val dimension: String,
        val sizing: String,
        val minimum: String,
        val adjective: String,
    ) {
        fun message(layer: JsonObject): String? {
            if (layer.string(sizing) != "auto") return null
            val least: Double = layer.double(minimum) ?: return null
            val drawn: Double = layer.double(dimension) ?: return null
            if (least - drawn <= Tolerance) return null
            val token: String? = layer.child("appliedTokens")?.string(minimum)
            val name: String =
                token?.let { "`$it` (${least.penpotFormat()})" } ?: least.penpotFormat()
            return "it is drawn ${drawn.penpotFormat()} $adjective, under its minimum $dimension, " +
                "$name: Penpot ignores the minimum of a board that hugs its layers, and the app " +
                "doesn't. Fix its $dimension with that token too, and the app will still make it " +
                "larger if its layers don't fit, or remove the minimum"
        }
    }

    private val Sizes: List<Size> =
        listOf(
            Size("width", "layoutItemHSizing", "layoutItemMinW", "wide"),
            Size("height", "layoutItemVSizing", "layoutItemMinH", "high"),
        )

    private const val Tolerance: Double = 0.5
}
