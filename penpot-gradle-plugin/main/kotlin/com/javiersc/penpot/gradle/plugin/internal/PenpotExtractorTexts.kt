package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The texts inside of a [copy] that Penpot draws on more lines than in their main, by the name of
 * their layer in the component and variant of [componentId]. A copy inside of the copy has its own.
 */
internal fun PenpotShapeExtractor.wrappedTexts(
    objects: JsonObject,
    copy: JsonObject,
    componentId: String,
): List<JsonObject> =
    copy.strings("shapes").reversed().flatMap { id ->
        val layer: JsonObject = objects[id] as? JsonObject ?: return@flatMap emptyList()
        if (layer.boolean("hidden") == true) return@flatMap emptyList()
        val main: JsonObject? = layer.string("shapeRef")?.let(allObjects::get)
        val lines: Int? = PenpotTextLines.of(layer)
        val isWrapped: Boolean =
            main != null && lines != null && lines > (PenpotTextLines.of(main) ?: 1)
        val component: JsonObject? = components[componentId]
        val own: JsonObject? =
            if (!isWrapped || component == null) null
            else
                JsonObject(
                    mapOf(
                        "name" to JsonPrimitive(main?.string("name").orEmpty()),
                        "component" to JsonPrimitive(PenpotComponents.fullName(component)),
                        "properties" to
                            JsonObject(
                                PenpotComponents.properties(component).mapValues {
                                    JsonPrimitive(it.value)
                                }
                            ),
                        PenpotTextLines.Key to JsonPrimitive(lines),
                    )
                )
        listOfNotNull(own) +
            wrappedTexts(objects, layer, layer.string("componentId") ?: componentId)
    }

/**
 * The texts of the cells of the code [root] in the [EmptyCellStates], by their state: the ones of
 * its copies, or the one of the variant of the cell if no copy has that state. The character of a
 * filled cell is an example. Null if it has no board of cells.
 */
internal fun PenpotShapeExtractor.cellTexts(objects: JsonObject, root: JsonObject): JsonObject? {
    fun children(shape: JsonObject): List<JsonObject> =
        shape
            .strings("shapes")
            .mapNotNull { objects[it] as? JsonObject }
            .filter { it.boolean("hidden") != true }
    fun componentOf(shape: JsonObject): JsonObject? = components[shape.string("componentId")]
    fun cells(board: JsonObject): List<JsonObject> {
        val layers: List<JsonObject> = children(board)
        val names: List<String?> = layers.map { componentOf(it)?.let(PenpotComponents::fullName) }
        if (layers.size > 1 && names.distinct().singleOrNull() != null) return layers
        return layers
            .filter { it.string("componentId") == null }
            .firstNotNullOfOrNull { layer -> cells(layer).takeIf { it.isNotEmpty() } }
            .orEmpty()
    }
    fun state(component: JsonObject?): String? = component?.let {
        PenpotComponents.properties(it).values.singleOrNull()?.trim()?.lowercase()
    }
    val copies: List<JsonObject> = cells(root)
    val cell: String =
        copies.firstOrNull()?.let(::componentOf)?.let(PenpotComponents::fullName) ?: return null
    val texts: Map<String, JsonElement> =
        PenpotComponents.EmptyCellStates.mapNotNull { state ->
                val own: List<JsonObject> = copies.filter {
                    state(componentOf(it)) == state
                }
                val shapes: List<JsonObject> = own.ifEmpty {
                    components.values
                        .filter { PenpotComponents.fullName(it) == cell && state(it) == state }
                        .mapNotNull { allObjects[it.string("mainInstanceId")] }
                }
                val found: List<String> = shapes.map { text(it) }.distinct().sorted()
                if (found.isEmpty()) null else state to JsonArray(found.map(::JsonPrimitive))
            }
            .toMap()
    return JsonObject(texts)
}

/** What the [content] of a text says. */
internal fun PenpotShapeExtractor.texts(content: JsonObject): String =
    content.string("text") ?: content.objects("children").joinToString("", transform = ::texts)

/** The text in [shape], empty if it is blank, as Penpot has no empty texts. */
internal fun PenpotShapeExtractor.text(shape: JsonObject): String {
    fun all(layer: JsonObject): String =
        if (layer.boolean("hidden") == true) ""
        else
            (layer["content"] as? JsonObject)?.let(::texts).orEmpty() +
                layer.strings("shapes").joinToString("") { id ->
                    allObjects[id]?.let(::all).orEmpty()
                }
    return all(shape).ifBlank { "" }
}

/** If each layer of the drawing of an icon has a fill and a stroke, in its order. */
internal fun PenpotShapeExtractor.paints(
    objects: Map<String, JsonElement>,
    shape: JsonObject,
): List<Pair<Boolean, Boolean>> =
    if (shape.boolean("hidden") == true) emptyList()
    else if (shape.strings("shapes").isEmpty())
        listOf(shape.objects("fills").isNotEmpty() to shape.objects("strokes").isNotEmpty())
    else
        shape.strings("shapes").flatMap { id ->
            (objects[id] as? JsonObject)?.let { paints(objects, it) }.orEmpty()
        }

/** A stroke of a path of an icon. */
internal class IconStroke(shape: JsonObject, stroke: JsonObject) {
    val width: Double = stroke.double("strokeWidth") ?: 1.0
    val alignment: String = stroke.string("strokeAlignment") ?: "center"
    val token: String? =
        (shape["appliedTokens"] as? JsonObject)?.let { tokens ->
            tokens.string("strokeWidth")
                ?: PenpotComponents.StrokeWidthSides.map(tokens::string).distinct().singleOrNull()
        }
}

/** The strokes of the paths of an icon, in its order. */
internal fun PenpotShapeExtractor.iconStrokes(
    objects: Map<String, JsonElement>,
    shape: JsonObject,
): List<IconStroke> =
    if (shape.boolean("hidden") == true) emptyList()
    else
        shape.objects("strokes").map { IconStroke(shape, it) } +
            shape.strings("shapes").flatMap { id ->
                (objects[id] as? JsonObject)?.let { iconStrokes(objects, it) }.orEmpty()
            }

/**
 * The stroke of the copy of an icon, [shape]: Penpot keeps its width when the copy is resized, and
 * the code scales the [drawing] of its component with its strokes. Null if both are the same, or
 * without strokes.
 */
internal fun PenpotShapeExtractor.iconStroke(
    objects: JsonObject,
    shape: JsonObject,
    drawing: JsonObject?,
): JsonObject? {
    val strokes: List<IconStroke> = iconStrokes(objects, shape)
    val width: Double = strokes.maxOfOrNull { it.width } ?: return null
    val tokens: List<String?> = strokes.map { it.token }.distinct()
    val main: List<IconStroke> = drawing?.let { iconStrokes(allObjects, it) }.orEmpty()
    val isSameDrawing: Boolean = drawing == null || main.size == strokes.size
    val mainWidth: Double = main.maxOfOrNull { it.width } ?: 0.0
    fun scale(key: String): Double? {
        val own: Double = shape.double(key) ?: return null
        return drawing?.double(key)?.takeIf { it > 0.0 }?.let { own / it }
    }
    val scale: Double? = listOfNotNull(scale("width"), scale("height")).minOrNull()
    fun isScaledBy(factor: Double): Boolean =
        isSameDrawing &&
            strokes.zip(main).all { (own, main) ->
                abs(own.width - main.width * factor) <= PenpotComponents.StrokeTolerance
            }
    val isProportional: Boolean =
        drawing != null && scale != null && isScaledBy(scale) && tokens == listOf(null)
    if (isProportional) return null
    val unsupported: String? =
        when {
            width <= 0.0 -> "a stroke without width"
            !isSameDrawing -> "another number of strokes than the icon"
            strokes.any { it.alignment != "center" } -> "a stroke that isn't centered"
            tokens.size > 1 -> "strokes with different width tokens"
            drawing != null && !isScaledBy(width / mainWidth) ->
                "strokes that don't have the proportion of the ones of the icon"
            else -> null
        }
    return JsonObject(
        buildMap {
            put("width", JsonPrimitive(width))
            tokens.singleOrNull()?.let { put("token", JsonPrimitive(it)) }
            unsupported?.let { put("unsupported", JsonPrimitive(it)) }
        }
    )
}

/** The stroke of an icon inside a copy, [layer], if it isn't the one of its [main]. */
internal fun PenpotShapeExtractor.strokeOverride(
    objects: JsonObject,
    layer: JsonObject,
    main: JsonObject,
    isResized: Boolean,
): JsonObject? {
    val strokes: List<IconStroke> = iconStrokes(objects, layer)
    val own: List<Double> = strokes.map { it.width }
    val mains: List<Double> = iconStrokes(allObjects, main).map { it.width }
    fun of(objects: JsonObject, shape: JsonObject): JsonObject? {
        val component: JsonObject? = components[shape.string("componentId")]
        val drawing: JsonObject? = component?.string("mainInstanceId")?.let(allObjects::get)
        return iconStroke(objects, shape, drawing)
    }
    if (isResized) {
        // The code scales its stroke with its size, unless one of them has its own
        val stroke: JsonObject? = of(objects, layer)
        val isScaled: Boolean = stroke == null
        if (isScaled && of(JsonObject(allObjects), main) == null) return null
        return JsonObject(
            mapOf(
                "width" to JsonPrimitive(own.maxOrNull() ?: return null),
                "mainWidth" to JsonPrimitive(mains.maxOrNull() ?: return null),
            ) +
                if (stroke == null) mapOf("scaled" to JsonPrimitive(true))
                else stroke.filterKeys { it == "token" }
        )
    }
    // A filled icon instead of one with strokes is the caller's, as any icon
    val width: Double = own.maxOrNull() ?: return null
    val mainWidth: Double = mains.maxOrNull() ?: return null
    if (abs(width - mainWidth) <= PenpotComponents.StrokeTolerance) return null
    val token: String? = strokes.map { it.token }.distinct().singleOrNull()
    return JsonObject(
        mapOf("width" to JsonPrimitive(width), "mainWidth" to JsonPrimitive(mainWidth)) +
            listOfNotNull(token?.let { "token" to JsonPrimitive(it) })
    )
}
