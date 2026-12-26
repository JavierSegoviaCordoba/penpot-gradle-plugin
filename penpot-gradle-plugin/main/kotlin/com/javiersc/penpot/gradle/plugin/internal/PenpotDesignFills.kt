package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * The shadow token [name] is the theme's `ShadowLayers`, with its `drop` and `inner` lists, and not
 * a single `Shadow`.
 */
internal fun PenpotComponentGenerator.isShadowLayers(name: String): Boolean =
    name in themes.layeredShadows

/** The [token] is other than [nothing] in some theme. A missing one is reported later. */
internal fun PenpotComponentGenerator.canDiffer(token: String?, nothing: Double = 0.0): Boolean =
    token != null && themes.canDiffer(token, nothing)

/**
 * The shadow token of [shape] has drop or [inner] layers in some theme, and the ones of the design
 * don't say it: it is a token of several layers, or the design has no shadow.
 */
internal fun PenpotComponentGenerator.hasTokenShadow(shape: PenpotShape, inner: Boolean): Boolean {
    val token: String = shape.tokens["shadow"] ?: return false
    return (shape.shadows.isEmpty() || isShadowLayers(token)) &&
        themes.hasShadowLayers(token, inner)
}

/**
 * The fill of [shape] lets what is under it show through in some theme: its color token is
 * translucent, or a color of its gradient.
 */
internal fun PenpotComponentGenerator.hasTranslucentFill(shape: PenpotShape): Boolean {
    val token: String? = shape.tokens["fill"]
    fun JsonObject.opacity(): Double = (get("opacity") as? JsonPrimitive)?.doubleOrNull ?: 1.0
    return (token != null && themes.canBeTranslucent(token)) ||
        shape.fills.any { fill ->
            val gradient: JsonObject? = fill["gradient"] as? JsonObject
            val stops: List<JsonObject> =
                (gradient?.get("stops") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            stops.any { it.opacity() * fill.opacity() < 1.0 }
        }
}
