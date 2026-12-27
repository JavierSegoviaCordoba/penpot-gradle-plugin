package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Draws a component of Penpot, the shape [rootId] of [objects], as the paths of an `ImageVector`
 * from its top left corner, in the units of its size: its boards, rectangles, ellipses and groups
 * are paths too, and the gradients are in the units of the drawing. What an `ImageVector` can't
 * draw, as a blur or a photo, is in [PenpotDrawing.unsupported].
 *
 * The drop shadow of the board of an image, [isImage], isn't part of its drawing: it is around it,
 * and each copy of the image has it and draws it, or its `@glow`.
 */
internal class PenpotDrawingExtractor(
    internal val objects: JsonObject,
    internal val rootId: String,
    internal val isImage: Boolean = false,
) {

    internal val unsupported: MutableList<String> = mutableListOf()

    internal var origin = PenpotPoint(0.0, 0.0)

    /** The fills of the group that is being read, for its shapes without one. */
    internal var inheritedFills: List<JsonObject> = emptyList()

    fun extract(): PenpotReadDrawing? {
        val root: JsonObject = objects[rootId] as? JsonObject ?: return null
        origin = PenpotPoint(root.double("x") ?: 0.0, root.double("y") ?: 0.0)
        val layers: List<PenpotReadLayer> = layers(root, isRoot = true)
        return PenpotReadDrawing(
            width = root.double("width") ?: 0.0,
            height = root.double("height") ?: 0.0,
            layers = layers,
            unsupported = unsupported.distinct(),
        )
    }

    internal fun unsupported(shape: JsonObject, what: String) {
        unsupported += "layer `${shape.string("name").orEmpty().trim()}` $what"
    }

    internal fun layers(shape: JsonObject, isRoot: Boolean = false): List<PenpotReadLayer> {
        if (shape.isTrue("hidden")) return emptyList()
        checkEffects(shape, isRoot)
        val attributes: JsonObject = shape["svgAttrs"] as? JsonObject ?: JsonObject(emptyMap())
        val layers: List<PenpotReadLayer> =
            when (shape.string("type")) {
                "frame" -> inside(emptyList()) { board(shape, attributes, isRoot) }
                "group" -> inside(groupFills(shape)) { group(shape) }
                "path",
                "bool" -> path(shape, attributes)
                "rect",
                "circle" -> leaf(shape, outline(shape), attributes)
                "svg-raw" -> svg(shape)
                "text" -> {
                    unsupported(shape, "is a text: convert it to a path")
                    emptyList()
                }
                else -> {
                    unsupported(shape, Photo)
                    emptyList()
                }
            }
        val opacity: Double =
            (shape.double("opacity") ?: 1.0) *
                (attributes.string("opacity")?.toDoubleOrNull() ?: 1.0)
        return withOpacity(shape, layers, opacity)
    }

    internal fun checkEffects(shape: JsonObject, isRoot: Boolean) {
        val effects: List<String> = buildList {
            val blur: JsonObject? = shape["blur"] as? JsonObject
            if (blur != null && !blur.isTrue("hidden")) add("a blur")
            val shadows: List<JsonObject> =
                shape.objects("shadow").filter { shadow ->
                    val isOfCopies: Boolean =
                        isImage && isRoot && shadow.string("style") == DropShadow
                    !shadow.isTrue("hidden") && !isOfCopies
                }
            if (shadows.isNotEmpty()) add("a shadow")
            val blendMode: String = shape.string("blendMode") ?: "normal"
            if (blendMode != "normal") add("the blend mode `$blendMode`")
        }
        effects.forEach { unsupported(shape, "has $it, which a vector can't draw: remove it") }
        val attributes: Set<String> =
            (shape["svgAttrs"] as? JsonObject).orEmpty().keys - SvgAttributes
        if (attributes.isNotEmpty()) {
            unsupported(
                shape,
                "has the SVG attributes ${attributes.joinToString { "`$it`" }}, which are not " +
                    "supported yet",
            )
        }
    }

    /**
     * The opacity of a layer is the one of its paint if it has one; with several, they would be
     * seen through each other.
     */
    internal fun withOpacity(
        shape: JsonObject,
        layers: List<PenpotReadLayer>,
        opacity: Double,
    ): List<PenpotReadLayer> {
        if (opacity == 1.0) return layers
        if (layers.sumOf { it.paints.size } > 1) {
            unsupported(
                shape,
                "has an opacity over several fills or strokes: apply it to each one instead",
            )
            return layers
        }
        return layers.map { layer ->
            layer.mapPaints { it.copy(opacity = it.opacity * opacity) }
        }
    }

    /** The fills of a board, its layers, clipped to it unless it shows them, and its strokes. */
    internal fun board(
        shape: JsonObject,
        attributes: JsonObject,
        isRoot: Boolean,
    ): List<PenpotReadLayer> {
        val outline: PenpotPath = outline(shape)
        val (fills: List<PenpotReadLayer>, strokes: List<PenpotReadLayer>) =
            fills(shape, outline, attributes) to strokes(shape, outline, attributes)
        val children: List<PenpotReadLayer> = children(shape).flatMap { layers(it) }
        // The vector clips its layers to its own size
        val clips: Boolean =
            !shape.isTrue("showContent") && (!isRoot || radii(shape).any { it > 0.0 })
        val content: List<PenpotReadLayer> =
            if (clips && children.isNotEmpty()) listOf(PenpotReadClip(outline, children))
            else children
        if (!isRoot) return fills + content + strokes
        fun List<PenpotReadLayer>.ofRoot(): List<PenpotReadLayer> = map {
            (it as? PenpotReadPath)?.copy(isRoot = true) ?: it
        }
        return fills.ofRoot() + content + strokes.ofRoot()
    }

    /** The layers of a group; the first one of a mask is the shape that clips the others. */
    internal fun group(shape: JsonObject): List<PenpotReadLayer> {
        val children: List<JsonObject> = children(shape)
        if (!shape.isTrue("maskedGroup")) return children.flatMap { layers(it) }
        val mask: PenpotReadPath? =
            children.firstOrNull()?.let { layers(it) }?.singleOrNull() as? PenpotReadPath
        val fill: PenpotPaint? = mask?.fill
        if (mask == null || mask.stroke != null || fill?.color == null || fill.opacity != 1.0) {
            unsupported(shape, "is a mask, and its shape isn't one path with an opaque fill")
            return emptyList()
        }
        return listOf(PenpotReadClip(mask.path, children.drop(1).flatMap { layers(it) }))
    }

    /** The layers of [shape], from the bottom to the top. */
    internal fun children(shape: JsonObject): List<JsonObject> {
        val children: List<JsonObject> =
            shape.strings("shapes").mapNotNull { objects[it] as? JsonObject }
        val layout: String? = shape.string("layout")
        fun zIndex(layer: JsonObject): Double = layer.double("layoutItemZIndex") ?: 0.0
        val visible: List<JsonObject> = children.filterNot { it.isTrue("hidden") }
        visible
            .filter { it.isTrue("layoutItemAbsolute") }
            .filter { isPaintOrderAmbiguous(layout, it, visible, ::zIndex) }
            .forEach { unsupported(it, AmbiguousPaintOrder) }
        return children.inPaintOrder(layout, shape.string("layoutFlexDir"), ::zIndex)
    }

    /** An element of an imported SVG that isn't a shape, as the definitions of its gradients. */
    internal fun svg(shape: JsonObject): List<PenpotReadLayer> {
        val tag: String? = (shape["content"] as? JsonObject)?.string("tag")
        if (tag !in IgnoredTags) {
            unsupported(shape, "is the SVG element `$tag`, which is not supported yet")
        }
        return emptyList()
    }

    internal fun path(shape: JsonObject, attributes: JsonObject): List<PenpotReadLayer> {
        val path: PenpotPath? = shape.string("content")?.let(PenpotPath::parseOrNull)
        if (path == null) {
            unsupported(shape, "has a path with commands that are not supported yet")
            return emptyList()
        }
        // Penpot's paths have the coordinates of the page
        val toOrigin: PenpotMatrix = PenpotMatrix.translation(-origin.x, -origin.y)
        return leaf(shape, path.map(toOrigin), attributes)
    }

    internal fun radii(shape: JsonObject): List<Double> =
        listOf("r1", "r2", "r3", "r4").map { shape.double(it) ?: 0.0 }

    /** The bounds of a board, a rectangle or an ellipse, before it is rotated. */
    internal fun box(shape: JsonObject): PenpotBounds {
        val box: JsonObject = shape["selrect"] as? JsonObject ?: JsonObject(emptyMap())
        fun value(key: String): Double = box.double(key) ?: shape.double(key) ?: 0.0
        val x: Double = value("x") - origin.x
        val y: Double = value("y") - origin.y
        return PenpotBounds(x, y, right = x + value("width"), bottom = y + value("height"))
    }

    /**
     * The outline of a board, a rectangle or an ellipse, [outset] from it, with its rotation, which
     * Penpot keeps as a matrix around its center.
     */
    internal fun outline(shape: JsonObject, outset: Double = 0.0): PenpotPath {
        val box: PenpotBounds = box(shape)
        val bounds =
            PenpotBounds(
                left = box.left - outset,
                top = box.top - outset,
                right = box.right + outset,
                bottom = box.bottom + outset,
            )
        val path: PenpotPath =
            if (shape.string("type") == "circle") PenpotPath.ellipse(bounds)
            else
                PenpotPath.rectangle(
                    bounds = bounds,
                    radii = radii(shape).map { if (it > 0.0) it + outset else 0.0 },
                )
        val matrix: PenpotMatrix = matrix(shape) ?: return path
        val centerX: Double = (box.left + box.right) / 2
        val centerY: Double = (box.top + box.bottom) / 2
        return path
            .map(PenpotMatrix.translation(-centerX, -centerY))
            .map(matrix)
            .map(PenpotMatrix.translation(centerX, centerY))
    }

    /** The rotation of [shape], or null without one. */
    internal fun matrix(shape: JsonObject): PenpotMatrix? {
        val json: JsonObject = shape["transform"] as? JsonObject ?: return null
        val matrix =
            PenpotMatrix(
                a = json.double("a") ?: 1.0,
                b = json.double("b") ?: 0.0,
                c = json.double("c") ?: 0.0,
                d = json.double("d") ?: 1.0,
                e = json.double("e") ?: 0.0,
                f = json.double("f") ?: 0.0,
            )
        val distances: List<Double> = listOf(matrix.a - 1, matrix.b, matrix.c, matrix.d - 1)
        return matrix.takeIf { distances.any { abs(it) > Tiny } }
    }

    internal fun leaf(
        shape: JsonObject,
        path: PenpotPath,
        attributes: JsonObject,
    ): List<PenpotReadLayer> = fills(shape, path, attributes) + strokes(shape, path, attributes)

    /** The fills of a shape: Penpot's first one is on top. */
    internal fun fills(
        shape: JsonObject,
        path: PenpotPath,
        attributes: JsonObject,
    ): List<PenpotReadLayer> {
        val opacity: Double = attributes.string("fillOpacity")?.toDoubleOrNull() ?: 1.0
        val own: List<JsonObject> = shape.objects("fills")
        val isInherited: Boolean =
            own.isEmpty() && shape.string("type") != "frame" && attributes.string("fill") == null
        val fills: List<JsonObject> = if (isInherited) inheritedFills else own
        val paints: List<PenpotPaint> =
            if (fills.isEmpty()) {
                listOfNotNull(svgFill(shape, path, attributes, opacity))
            } else {
                fills.reversed().mapNotNull { fill ->
                    if (fill.containsKey("fillImage")) {
                        unsupported(shape, Photo)
                        return@mapNotNull null
                    }
                    paint(
                            shape = shape,
                            path = path,
                            color = fill.string("fillColor"),
                            gradient = fill["fillColorGradient"] as? JsonObject,
                            opacity = fill.double("fillOpacity") ?: opacity,
                        )
                        ?.copy(token = colorToken(shape, "fill", fills.size))
                }
            }
        val isEvenOdd: Boolean = attributes.string("fillRule") == "evenodd"
        return paints.map { PenpotReadPath(path, isEvenOdd, fill = it) }
    }

    /** The [layers] of a board or a group whose shapes without a fill take [fills]. */
    internal fun inside(
        fills: List<JsonObject>,
        layers: () -> List<PenpotReadLayer>,
    ): List<PenpotReadLayer> {
        val outer: List<JsonObject> = inheritedFills
        inheritedFills = fills
        return layers().also { inheritedFills = outer }
    }

    /**
     * What the shapes without a fill in the group [shape] are painted with: its fills or, as Penpot
     * does in the group of an imported SVG without them, its SVG fill or an opaque black.
     */
    internal fun groupFills(shape: JsonObject): List<JsonObject> {
        val attributes: JsonObject? = shape["svgAttrs"] as? JsonObject
        val fills: List<JsonObject> = shape.objects("fills")
        if (fills.isNotEmpty() || attributes == null) return fills
        val color: String? = attributes.string("fill")?.trim()?.takeUnless { it == "none" }
        if (color != null && Reference.containsMatchIn(color)) return emptyList()
        val opacity: String? = attributes.string("fillOpacity").takeIf { color != null }
        return listOf(
            JsonObject(
                mapOf(
                    "fillColor" to JsonPrimitive(color ?: "#000000"),
                    "fillOpacity" to JsonPrimitive(opacity?.toDoubleOrNull() ?: 1.0),
                )
            )
        )
    }

    /**
     * Why the [paint] of an imported SVG that references one of its definitions, as `url(#a)`, is a
     * violation: Penpot keeps it, and doesn't draw it.
     */
    internal fun svgReference(key: String, paint: String): String =
        "has the SVG $key `$paint`, a gradient of the imported SVG that Penpot doesn't draw: " +
            "apply a gradient of Penpot to its $key"

    /** The fill of an imported SVG, as `#1c2b33`, which Penpot keeps as it was. */
    internal fun svgFill(
        shape: JsonObject,
        path: PenpotPath,
        attributes: JsonObject,
        opacity: Double,
    ): PenpotPaint? {
        val fill: String = attributes.string("fill")?.trim() ?: return null
        if (fill == "none") return null
        if (Reference.containsMatchIn(fill)) {
            unsupported(shape, svgReference("fill", fill))
            return null
        }
        return paint(shape, path, color = fill, gradient = null, opacity = opacity)
    }

    /** The token of the color [key] of [shape], if it has one paint of it, as Penpot applies it. */
    internal fun colorToken(shape: JsonObject, key: String, paints: Int): String? =
        appliedTokens(shape)[key]?.takeIf { paints == 1 }

    internal fun strokes(shape: JsonObject): Int = shape.objects("strokes").size

    /**
     * The token of the width of the stroke of [shape], the one of its four sides, as their keys.
     */
    internal fun widthToken(shape: JsonObject): String? {
        val tokens: Map<String, String> = appliedTokens(shape)
        return tokens["strokeWidth"] ?: StrokeSides.map { tokens[it] }.distinct().singleOrNull()
    }

    internal fun appliedTokens(shape: JsonObject): Map<String, String> =
        (shape["appliedTokens"] as? JsonObject)
            .orEmpty()
            .mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
            }
            .toMap()

    internal fun paint(
        shape: JsonObject,
        path: PenpotPath,
        color: String?,
        gradient: JsonObject?,
        opacity: Double,
    ): PenpotPaint? {
        if (gradient != null) {
            return penpotGradient(shape, path, gradient)?.let { PenpotPaint(null, it, opacity) }
        }
        val hex: String? = color?.hexOrNull()
        if (hex == null) unsupported(shape, "has the color `$color`, which isn't hexadecimal")
        return hex?.let { PenpotPaint(it, null, opacity) }
    }

    /** `#FFF` and `#ffffff` are `#ffffff`. */
    internal fun String.hexOrNull(): String? {
        val text: String = trim().lowercase()
        return when {
            !Hex.matches(text) -> null
            text.length == 7 -> text
            else -> text.drop(1).map { "$it$it" }.joinToString(separator = "", prefix = "#")
        }
    }

    internal companion object {

        const val DropShadow: String = "drop-shadow"
        const val Photo: String = "is a photo: only vectors are drawn"

        const val AmbiguousPaintOrder: String =
            "has an absolute position in a grid layout, where Penpot's renderers draw it in " +
                "different orders: give it a z-index that no other layer has"

        /** How far are two points that are the same, as Penpot keeps float noise. */
        const val Tolerance: Double = 0.05

        const val SquareTolerance: Double = 0.005

        const val Tiny: Double = 1e-6

        val Hex: Regex = Regex("#(?:[0-9a-f]{3}|[0-9a-f]{6})")

        val Reference: Regex = Regex("""^url\(["']?#([^"')]+)["']?\)""")

        val Caps: Set<String> = setOf("butt", "round", "square")

        /** The styles of a stroke that are drawn: the dashed ones are cut into their dashes. */
        val StrokeStyles: Set<String> = setOf("solid", "dashed", "dotted", "mixed")

        val StrokeSides: List<String> =
            listOf("strokeWidthTop", "strokeWidthRight", "strokeWidthBottom", "strokeWidthLeft")

        /** The elements of an imported SVG that draw nothing. */
        val IgnoredTags: Set<String> = setOf("defs", "title", "desc", "metadata")

        /** The attributes of an imported SVG that are drawn, or that draw nothing. */
        val SvgAttributes: Set<String> =
            setOf(
                "class",
                "fill",
                "fillOpacity",
                "fillRule",
                "height",
                "id",
                "opacity",
                "stroke",
                "strokeDasharray",
                "strokeLinecap",
                "strokeLinejoin",
                "strokeMiterlimit",
                "strokeOpacity",
                "strokeWidth",
                "viewBox",
                "width",
                "xmlns",
            )
    }
}
