package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun PenpotShapeExtractor.size(shape: JsonObject): JsonObject =
    JsonObject(
        listOf("width", "height").mapNotNull { key -> shape[key]?.let { key to it } }.toMap()
    )

/**
 * The size that [main] has in the place of a [layer] of a copy: the one of the layer along the axis
 * that it only fills, hugs or is stretched along.
 */
internal fun PenpotShapeExtractor.sizeIn(layer: JsonObject, main: JsonObject): JsonObject {
    val axes: Set<String> = PenpotComponents.resizedAxes(layer, main)
    return JsonObject(size(layer) + size(main).filterKeys { it in axes })
}

/**
 * The `color` of a layer of a copy that isn't the one of its [main], by tokens and by values, with
 * the token of the main as `mainColor`; null if it inherits it: a layer without the token of its
 * main has its color.
 */
internal fun PenpotShapeExtractor.colorOverride(
    own: Pair<List<String>, List<String>>,
    main: Pair<List<String>, List<String>>,
): JsonObject? {
    val (tokens: List<String>, values: List<String>) = own
    val color: String = tokens.distinct().singleOrNull() ?: return null
    val mainColor: String? = main.first.distinct().singleOrNull()
    val inherits: Boolean = color == mainColor || (color.startsWith("#") && values == main.second)
    if (inherits) return null
    return JsonObject(
        buildMap {
            put("color", JsonPrimitive(color))
            mainColor?.let { put("mainColor", JsonPrimitive(it)) }
        }
    )
}

/**
 * The values of the [touched] style groups of the copy [shape] that a component takes as
 * parameters, its fills, strokes, corners, shadows, gap and padding, with their tokens; null if it
 * touches none of them.
 */
internal fun PenpotShapeExtractor.overrides(
    shape: JsonObject,
    touched: List<String>,
    isResized: Boolean = false,
): JsonObject? {
    val groups: List<String> = touched.filter { it in PenpotComponents.OverridableGroups }
    val tokens: JsonObject? = shape["appliedTokens"] as? JsonObject
    val others: List<String> =
        listOf("width", "height").filter { isResized } +
            listOf("typography").filter { PenpotComponents.TextStyleGroup in touched }
    val otherTokens: Map<String, JsonElement> = tokens.orEmpty().filterKeys { it in others }
    if (groups.isEmpty() && otherTokens.isEmpty()) return null
    val out: MutableMap<String, JsonElement> = mutableMapOf()
    out["name"] = JsonPrimitive(shape.string("name").orEmpty())
    out["type"] = JsonPrimitive(shape.string("type").orEmpty())
    val overriddenTokens: MutableMap<String, JsonElement> = otherTokens.toMutableMap()
    groups.forEach { group ->
        when (group) {
            "fill-group" -> out["fills"] = JsonArray(shape.objects("fills").map(::fill))
            "stroke-group" -> out["strokes"] = JsonArray(shape.objects("strokes").map(::stroke))
            "radius-group" ->
                listOf("r1", "r2", "r3", "r4").forEach { key ->
                    shape[key]?.let { out[key] = it }
                }
            "shadow-group" ->
                out["shadows"] =
                    JsonArray(
                        shape
                            .objects("shadow")
                            .filter { it.boolean("hidden") != true }
                            .map(::shadow)
                    )
            "layout-gap" -> {
                out["layout"] = JsonPrimitive("flex")
                shape["layoutGap"]?.let { out["layoutGap"] = it }
            }
            "layout-padding" -> {
                out["layout"] = JsonPrimitive("flex")
                shape["layoutPadding"]?.let { out["layoutPadding"] = it }
            }
        }
        if (group != "shadow-group" || !hidesShadow(shape)) {
            overriddenTokens += PenpotComponents.groupTokens(group, shape)
        }
    }
    if (PenpotComponents.TextStyleGroup in touched) {
        (shape["content"] as? JsonObject)?.let {
            out["textStyles"] = JsonArray(PenpotComponents.textStyles(it))
        }
    }
    if (overriddenTokens.isNotEmpty()) out["appliedTokens"] = JsonObject(overriddenTokens)
    return JsonObject(out)
}

/** The shadows of [shape] are hidden, so its shadow token isn't drawn in any theme. */
internal fun PenpotShapeExtractor.hidesShadow(shape: JsonObject): Boolean =
    shape.objects("shadow").let { shadows ->
        shadows.isNotEmpty() && shadows.all { it.boolean("hidden") == true }
    }

internal fun PenpotShapeExtractor.fill(fill: JsonObject): JsonObject =
    JsonObject(
        buildMap {
            val gradient: JsonObject? = fill["fillColorGradient"] as? JsonObject
            when {
                fill.containsKey("fillImage") -> put("image", JsonPrimitive(true))
                gradient != null -> put("gradient", gradient(gradient))
                else -> fill["fillColor"]?.let { put("color", it) }
            }
            fill["fillOpacity"]?.let { put("opacity", it) }
        }
    )

/** A gradient: its type, its ends as fractions of the shape, and its color stops. */
internal fun PenpotShapeExtractor.gradient(gradient: JsonObject): JsonObject =
    JsonObject(
        buildMap {
            PenpotComponents.GradientKeys.forEach { key -> gradient[key]?.let { put(key, it) } }
            put(
                "stops",
                JsonArray(
                    gradient.objects("stops").map { stop ->
                        JsonObject(
                            listOf("color", "offset", "opacity")
                                .mapNotNull { key -> stop[key]?.let { key to it } }
                                .toMap()
                        )
                    }
                ),
            )
        }
    )

/** A shadow layer: its style, offset, blur, spread, color and opacity. */
internal fun PenpotShapeExtractor.shadow(shadow: JsonObject): JsonObject =
    JsonObject(
        buildMap {
            listOf("style", "offsetX", "offsetY", "blur", "spread").forEach { key ->
                shadow[key]?.let { put(key, it) }
            }
            (shadow["color"] as? JsonObject)?.let { color ->
                color["color"]?.let { put("color", it) }
                color["opacity"]?.let { put("opacity", it) }
            }
        }
    )

internal fun PenpotShapeExtractor.stroke(stroke: JsonObject): JsonObject =
    JsonObject(
        buildMap {
            stroke["strokeColor"]?.let { put("color", it) }
            if (stroke.containsKey("strokeColorGradient")) {
                put("gradient", JsonPrimitive(true))
            }
            stroke["strokeOpacity"]?.let { put("opacity", it) }
            stroke["strokeWidth"]?.let { put("width", it) }
            PenpotSideBorder.of(stroke)?.let { put(PenpotSideBorder.Key, it) }
            stroke["strokeAlignment"]?.let { put("alignment", it) }
            stroke["strokeStyle"]?.let { put("style", it) }
        }
    )

/**
 * The color token of each fill and stroke of [shape], or its value without one or if it is not
 * [byToken].
 */
internal fun PenpotShapeExtractor.colors(
    objects: Map<String, JsonElement>,
    shape: JsonObject,
    byToken: Boolean = true,
): List<String> {
    if (shape.boolean("hidden") == true) return emptyList()
    val tokens: JsonObject? = (shape["appliedTokens"] as? JsonObject)?.takeIf { byToken }
    val fills: List<String> =
        shape.objects("fills").mapNotNull { fill ->
            tokens?.string("fill") ?: fill.string("fillColor")?.lowercase()
        }
    val strokes: List<String> =
        shape.objects("strokes").mapNotNull { stroke ->
            tokens?.string("strokeColor") ?: stroke.string("strokeColor")?.lowercase()
        }
    return fills +
        strokes +
        shape.strings("shapes").flatMap { id ->
            (objects[id] as? JsonObject)?.let { colors(objects, it, byToken) }.orEmpty()
        }
}
