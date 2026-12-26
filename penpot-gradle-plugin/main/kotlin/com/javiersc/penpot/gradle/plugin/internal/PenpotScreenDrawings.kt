package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The icons and the images that are straight in a screen, out of any component. */
internal object PenpotScreenDrawings {

    /** If a board of the [screens] has an icon out of its components, which draws it itself. */
    fun hasIcons(screens: String): Boolean {
        fun isIn(layer: JsonObject): Boolean {
            val copy: JsonObject =
                layer.child("copy") ?: return layer.objects("children").any(::isIn)
            return copy.string("group") == PenpotComponents.DefaultIconsGroup
        }
        return (Json.parseToJsonElement(screens) as JsonObject).objects("screens").any { board ->
            board.child("root")?.let(::isIn) == true
        }
    }

    /**
     * The tokens of the [paint] of the drawing of an [icon], as `strokes`, by the first of the
     * [keys] that each one of its layers has: null for a layer without a token.
     */
    fun tokens(icon: JsonObject, paint: String, keys: List<String>): Set<String?> {
        val layers: List<JsonObject> = icon.objects("children").filter { it.flag("hidden") != true }
        return layers.flatMapTo(linkedSetOf()) { layer ->
            val tokens: JsonObject = layer.child("appliedTokens") ?: JsonObject(emptyMap())
            val own: List<String?> =
                if ((layer.double(paint) ?: 0.0) == 0.0) emptyList()
                else listOf(keys.firstNotNullOfOrNull(tokens::string))
            own + tokens(layer, paint, keys)
        }
    }

    /** The tokens of the colors of the drawing of an [icon], null for a color without one. */
    fun colors(icon: JsonObject): Set<String?> =
        tokens(icon, "strokes", listOf("strokeColor")) + tokens(icon, "fills", listOf("fill"))

    /** The keys of the token of the width of a stroke, for all of its sides or for each one. */
    val StrokeWidthKeys: List<String> =
        listOf(
            "strokeWidth",
            "strokeWidthTop",
            "strokeWidthRight",
            "strokeWidthBottom",
            "strokeWidthLeft",
        )
}
