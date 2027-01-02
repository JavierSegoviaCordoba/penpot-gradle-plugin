package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The styles that a [layer] of a copy doesn't have as its [main], its layer in the component: its
 * color, its other style groups, as `radius-group`, its opacity, its blur, and its size, the one of
 * its [slot] if it is a copy swapped for another one. The value counts, not what Penpot marks as
 * changed, which it does also with the value of the main.
 */
internal fun PenpotComponents.changedStyles(
    layer: JsonObject,
    main: JsonObject,
    slot: JsonObject = main,
): List<String> {
    if (layer.string("type") !in LayerTypes) return emptyList()
    val own: String? = fillColors(layer, byToken = true).distinct().singleOrNull()
    val inherited: String? = fillColors(main, byToken = true).distinct().singleOrNull()
    val hasColor: Boolean =
        own == inherited || (own?.startsWith("#") != false && fillColors(layer) == fillColors(main))
    val hasPhoto: Boolean =
        listOf(layer, main).any { shape ->
            shape.objects("fills").any { it.containsKey("fillImage") }
        }
    return listOfNotNull("fill-group".takeUnless { hasColor || hasPhoto }) +
        layerStyleGroups(layer).filterNot { sameLayerStyle(it, layer, main) } +
        PenpotLayerEffects.changes(layer, main) +
        listOfNotNull(
            SizeGroup.takeIf { resized(layer, slot) || leastSizes(layer, slot).isNotEmpty() }
        )
}

/** The color of the fill of a layer or of a text: its token, or its value without one. */
internal fun PenpotComponents.fillColors(
    shape: JsonObject,
    byToken: Boolean = false,
): List<String> {
    val token: String? = (shape["appliedTokens"] as? JsonObject)?.string("fill")
    if (byToken && token != null) return listOf(token)
    val content: JsonObject? = shape["content"] as? JsonObject
    return if (content != null) {
        textStyles(content).mapNotNull { it.string("fill")?.lowercase() }.distinct()
    } else {
        shape.objects("fills").mapNotNull { it.string("fillColor")?.lowercase() }
    }
}

/** The style groups of a [layer] of a copy, besides its color, size and visibility. */
internal fun PenpotComponents.layerStyleGroups(layer: JsonObject): List<String> =
    if (layer.string("type") == "text") listOf(TextStyleGroup)
    else OverridableTokens.keys.filter { it != "fill-group" }

/**
 * Whether a layer of a copy has the style [group] of its [main], and its token. The value of a
 * color or a shadow with the same token is the one of the theme that each file shows.
 */
internal fun PenpotComponents.sameLayerStyle(
    group: String,
    layer: JsonObject,
    main: JsonObject,
): Boolean {
    val keys: List<String> = OverridableTokens[group] ?: listOf("typography")
    val tokens: JsonObject? = layer["appliedTokens"] as? JsonObject
    val mainTokens: JsonObject? = main["appliedTokens"] as? JsonObject
    fun hasToken(key: String): Boolean =
        tokens?.string(key).let { it != null && it == mainTokens?.string(key) }
    if (group == "shadow-group" && hasToken("shadow")) return true
    // The color of the glow of a picture is the one of the picture, which a copy can swap
    val isGlow: Boolean = group == "shadow-group" && main.facts.glow != null
    fun JsonObject.withoutColor(): JsonElement? =
        when {
            isGlow ->
                JsonArray(
                        objects("shadow").map { shadow ->
                            val opacity: JsonElement? =
                                (shadow["color"] as? JsonObject)?.get("opacity")
                            JsonObject(
                                shadow.filterKeys { it != "id" && it != "color" } +
                                    ("opacity" to (opacity ?: JsonNull))
                            )
                        }
                    )
                    .sorted()
            group == TextStyleGroup ->
                JsonArray(
                    (this["content"] as? JsonObject)?.let(::textStyles).orEmpty().map {
                        JsonObject(it.filterKeys { key -> key != "fill" })
                    }
                )
            group == "stroke-group" && hasToken("strokeColor") ->
                style(
                    group,
                    JsonObject(
                        this +
                            ("strokes" to
                                JsonArray(
                                    objects("strokes").map { stroke ->
                                        JsonObject(stroke.filterKeys { it !in StrokeColorKeys })
                                    }
                                ))
                    ),
                )
            else -> style(group, this)
        }
    return (hasSameValues(group, layer, main) || layer.withoutColor() == main.withoutColor()) &&
        keys.none { key ->
            val token: String? = tokens?.string(key)
            val mainToken: String? = mainTokens?.string(key)
            token != null && mainToken != null && token != mainToken
        }
}

/**
 * Whether [layer] has the values of the style [group] just as its [main]. Most layers of a copy do,
 * and it takes much less than comparing them rounded and sorted.
 */
private fun hasSameValues(group: String, layer: JsonObject, main: JsonObject): Boolean =
    StyleKeys[group].orEmpty().let { keys ->
        keys.isNotEmpty() && keys.all { layer[it] == main[it] }
    }

/** The keys of a layer that [style] reads for each style group. */
private val StyleKeys: Map<String, List<String>> =
    mapOf(
        "stroke-group" to listOf("strokes"),
        "radius-group" to listOf("r1", "r2", "r3", "r4"),
        "shadow-group" to listOf("shadow"),
        "layout-gap" to listOf("layoutGap"),
        "layout-padding" to listOf("layoutPadding"),
        "text-font-group" to listOf("content"),
    )

internal fun PenpotComponents.resized(layer: JsonObject, main: JsonObject): Boolean =
    resizedAxes(layer, main).isNotEmpty()

/**
 * The `width` and the `height` that a [layer] of a copy fixes at another size than in its [main]:
 * the size of one that fills or hugs, or that is stretched by its constraints, follows the copy.
 * The size of a layer with `progress` is the one of its track, and the one of a text, its lines.
 * Another token with the size of the main draws the same, and so does the least size of a main that
 * hugs.
 */
internal fun PenpotComponents.resizedAxes(layer: JsonObject, main: JsonObject): Set<String> {
    if (layer.string("type") == "text") return emptySet()
    if (main.facts.progress != null) return emptySet()
    fun resized(size: String, sizing: String, constraint: String): Boolean {
        if ((layer.string(sizing) ?: "fix") != "fix") return false
        if (layer.string(constraint) in StretchConstraints) return false
        val token: String? = (layer["appliedTokens"] as? JsonObject)?.string(size)
        val mainTokens: JsonObject? = main["appliedTokens"] as? JsonObject
        val least: String? = mainTokens?.string("layoutItemMin${size.first().uppercase()}")
        val isHug: Boolean = main.string(sizing) == "auto"
        if (token != null && (token == mainTokens?.string(size) || isHug && token == least)) {
            return false
        }
        val own: Double = layer.double(size) ?: return false
        val value: Double = main.double(size) ?: return false
        return abs(own - value) > LayerSizeTolerance
    }
    return setOfNotNull(
        "width".takeIf { resized(it, "layoutItemHSizing", "constraintsH") },
        "height".takeIf { resized(it, "layoutItemVSizing", "constraintsV") },
    )
}

/**
 * The least sizes of [main], by key, that a [layer] of a copy that hugs its content changes for its
 * own, 0 for none.
 */
internal fun PenpotComponents.leastSizes(layer: JsonObject, main: JsonObject): Map<String, Double> =
    mapOf("layoutItemMinW" to "layoutItemHSizing", "layoutItemMinH" to "layoutItemVSizing")
        .filter { (least, sizing) ->
            val own: Double = layer.double(least) ?: 0.0
            layer.string(sizing) == "auto" &&
                main.string(sizing) == "auto" &&
                abs(own - (main.double(least) ?: 0.0)) > LayerSizeTolerance
        }
        .mapValues { (least) -> main.double(least) ?: 0.0 }

/** The size of [main], and its least ones that a [layer] of a copy changes. */
internal fun PenpotComponents.mainSize(layer: JsonObject, main: JsonObject): JsonObject =
    JsonObject(
        main.filterKeys { it == "width" || it == "height" } +
            leastSizes(layer, main).mapValues { JsonPrimitive(it.value) }
    )

/** The tokens of [shape] for the style [group], by property. */
internal fun PenpotComponents.groupTokens(group: String, shape: JsonObject): JsonObject {
    val keys: List<String> = OverridableTokens[group].orEmpty()
    val tokens: JsonObject? = shape["appliedTokens"] as? JsonObject
    return JsonObject(tokens.orEmpty().filterKeys { it in keys })
}

/**
 * Whether the copy [shape] has the style [group] of its [main] shape, by value: a copy without the
 * token of its main, or with a token of the same value, inherits it. False for the groups that are
 * not compared.
 */
internal fun PenpotComponents.sameStyle(
    group: String,
    shape: JsonObject,
    main: JsonObject,
): Boolean {
    val copyStyle: JsonElement = style(group, shape) ?: return false
    return copyStyle == style(group, main)
}

/** The values of a style group of [shape], or null if it is not compared. */
internal fun PenpotComponents.style(group: String, shape: JsonObject): JsonElement? {
    fun values(vararg keys: String): Map<String, JsonElement> = keys.associateWith { key ->
        shape[key] ?: JsonNull
    }
    val values: Map<String, JsonElement> =
        when (group) {
            "fill-group" -> mapOf("fills" to JsonArray(shape.objects("fills")))
            "stroke-group" ->
                mapOf("strokes" to JsonArray(shape.objects("strokes").map(::uniformStroke)))
            "radius-group" ->
                listOf("r1", "r2", "r3", "r4").associateWith {
                    JsonPrimitive(shape.double(it) ?: 0.0)
                }
            "shadow-group" -> mapOf("shadow" to JsonArray(shape.objects("shadow")))
            "layout-gap" -> values("layoutGap")
            "layout-padding" -> values("layoutPadding")
            "visibility-group" -> mapOf("hidden" to JsonPrimitive(shape.boolean("hidden") == true))
            "text-font-group",
            "text-content-attribute" ->
                mapOf(
                    "styles" to
                        JsonArray((shape["content"] as? JsonObject)?.let(::textStyles).orEmpty())
                )
            else -> return null
        }
    return JsonObject(values).withoutIds().sorted()
}

/** A stroke without the width of each side when they are its width. */
internal fun PenpotComponents.uniformStroke(stroke: JsonObject): JsonObject {
    val width: JsonElement? = stroke["strokeWidth"]
    val sides: List<JsonElement?> = StrokeWidthSides.map { stroke[it] }
    val uniform: Boolean = sides.all { it == null || it.sorted() == width?.sorted() }
    return if (uniform) JsonObject(stroke.filterKeys { it !in StrokeWidthSides }) else stroke
}

/**
 * The distinct styles of the text spans, as a text with one style has one, from the one of most of
 * the text. The alignment is the one of their paragraph, the one that Penpot draws: a span can keep
 * an old one.
 */
internal fun PenpotComponents.textStyles(content: JsonObject): List<JsonObject> {
    val styles: MutableList<Pair<JsonObject, Int>> = mutableListOf()
    fun walk(node: JsonObject, inherited: Map<String, JsonElement>) {
        val text: String? = node.string("text")
        val keys: List<String> =
            if (text == null) TextStyleKeys else TextStyleKeys - ParagraphStyleKey
        val own: Map<String, JsonElement> =
            inherited + keys.mapNotNull { key -> node[key]?.let { key to it } }
        if (text != null) {
            if (text.isNotEmpty()) {
                // Penpot leaves the default font style out until a text is retyped
                val styled: Map<String, JsonElement> =
                    if (own["fontStyle"].let { it != null && it !is JsonNull }) own
                    else own + ("fontStyle" to JsonPrimitive("normal"))
                val fill: JsonElement? = node.objects("fills").firstOrNull()?.get("fillColor")
                val style: Map<String, JsonElement> =
                    if (fill != null) styled + ("fill" to fill) else styled
                styles += JsonObject(style).sorted().asObject("a text style") to text.length
            }
            return
        }
        node.objects("children").forEach { walk(it, own) }
    }
    walk(content, emptyMap())
    return styles
        .groupBy({ (style, _) -> style }, { (_, length) -> length })
        .entries
        .sortedByDescending { (_, lengths) -> lengths.sum() }
        .map { it.key }
}
