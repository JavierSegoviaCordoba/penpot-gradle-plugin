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
    private val objects: JsonObject,
    private val rootId: String,
    private val isImage: Boolean = false,
) {

    private val unsupported: MutableList<String> = mutableListOf()

    private var origin = PenpotPoint(0.0, 0.0)

    /** A layer whose path isn't written yet, to compare it with the one of another variant. */
    internal sealed interface Layer {
        val paints: List<PenpotPaint>

        fun mapPaints(transform: (PenpotPaint) -> PenpotPaint): Layer
    }

    internal data class PathLayer(
        val path: PenpotPath,
        val isEvenOdd: Boolean = false,
        val fill: PenpotPaint? = null,
        val stroke: PenpotDrawnStroke? = null,
        /** The fill or the stroke of the board of the drawing. */
        val isRoot: Boolean = false,
    ) : Layer {
        override val paints: List<PenpotPaint>
            get() = listOfNotNull(fill, stroke?.paint)

        override fun mapPaints(transform: (PenpotPaint) -> PenpotPaint): PathLayer =
            copy(
                fill = fill?.let(transform),
                stroke = stroke?.let { it.copy(paint = transform(it.paint)) },
            )
    }

    internal data class ClipLayer(val path: PenpotPath, val layers: List<Layer>) : Layer {
        override val paints: List<PenpotPaint>
            get() = layers.flatMap { it.paints }

        override fun mapPaints(transform: (PenpotPaint) -> PenpotPaint): ClipLayer =
            copy(layers = layers.map { it.mapPaints(transform) })
    }

    /** The layers of a drawing, to compare it with other variants before it is written. */
    internal class Shape(
        val width: Double,
        val height: Double,
        private val layers: List<Layer>,
        private val unsupported: List<String>,
    ) {

        /** The same drawing without its color, which each copy gives it, if it has only one. */
        fun withoutColor(): Shape {
            val paints: List<PenpotPaint> = layers.flatMap { it.paints }
            if (paints.flatMap { it.colors }.distinct().size != 1) return this
            if (paints.any { it.gradient != null }) return this
            val uncolored: List<Layer> = layers.map { layer ->
                layer.mapPaints { it.copy(color = null, token = null) }
            }
            return Shape(width, height, uncolored, unsupported)
        }

        fun isSame(other: Shape): Boolean =
            abs(width - other.width) <= Tolerance &&
                abs(height - other.height) <= Tolerance &&
                unsupported == other.unsupported &&
                isSame(layers, other.layers)

        private fun isSame(first: List<Layer>, second: List<Layer>): Boolean =
            first.size == second.size &&
                first.zip(second).all { (a, b) ->
                    when (a) {
                        is ClipLayer ->
                            b is ClipLayer &&
                                a.path.isSame(b.path, Tolerance) &&
                                isSame(a.layers, b.layers)
                        is PathLayer ->
                            b is PathLayer &&
                                a.path.isSame(b.path, Tolerance) &&
                                a.copy(path = b.path) == b
                    }
                }

        fun drawing(variants: List<Map<String, String>>, annotation: String?): PenpotDrawing =
            PenpotDrawing(
                variants = variants,
                annotation = annotation,
                width = width,
                height = height,
                layers = write(layers),
                unsupported = unsupported,
            )

        private fun write(layers: List<Layer>): List<PenpotDrawingLayer> = layers.map { layer ->
            when (layer) {
                is ClipLayer -> PenpotDrawnClip(layer.path.toData(), write(layer.layers))
                is PathLayer ->
                    PenpotDrawnPath(
                        data = layer.path.toData(),
                        isEvenOdd = layer.isEvenOdd,
                        fill = layer.fill,
                        stroke = layer.stroke,
                        isRoot = layer.isRoot,
                    )
            }
        }
    }

    /** The fills of the group that is being read, for its shapes without one. */
    private var inheritedFills: List<JsonObject> = emptyList()

    fun extract(): Shape? {
        val root: JsonObject = objects[rootId] as? JsonObject ?: return null
        origin = PenpotPoint(root.double("x") ?: 0.0, root.double("y") ?: 0.0)
        val layers: List<Layer> = layers(root, isRoot = true)
        return Shape(
            width = root.double("width") ?: 0.0,
            height = root.double("height") ?: 0.0,
            layers = layers,
            unsupported = unsupported.distinct(),
        )
    }

    private fun unsupported(shape: JsonObject, what: String) {
        unsupported += "layer `${shape.string("name").orEmpty().trim()}` $what"
    }

    private fun layers(shape: JsonObject, isRoot: Boolean = false): List<Layer> {
        if (shape.isTrue("hidden")) return emptyList()
        checkEffects(shape, isRoot)
        val attributes: JsonObject = shape["svgAttrs"] as? JsonObject ?: JsonObject(emptyMap())
        val layers: List<Layer> =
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

    private fun checkEffects(shape: JsonObject, isRoot: Boolean) {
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
    private fun withOpacity(shape: JsonObject, layers: List<Layer>, opacity: Double): List<Layer> {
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
    private fun board(
        shape: JsonObject,
        attributes: JsonObject,
        isRoot: Boolean,
    ): List<Layer> {
        val outline: PenpotPath = outline(shape)
        val (fills: List<Layer>, strokes: List<Layer>) =
            fills(shape, outline, attributes) to strokes(shape, outline, attributes)
        val children: List<Layer> = children(shape).flatMap { layers(it) }
        // The vector clips its layers to its own size
        val clips: Boolean =
            !shape.isTrue("showContent") && (!isRoot || radii(shape).any { it > 0.0 })
        val content: List<Layer> =
            if (clips && children.isNotEmpty()) listOf(ClipLayer(outline, children)) else children
        if (!isRoot) return fills + content + strokes
        fun List<Layer>.ofRoot(): List<Layer> = map {
            (it as? PathLayer)?.copy(isRoot = true) ?: it
        }
        return fills.ofRoot() + content + strokes.ofRoot()
    }

    /** The layers of a group; the first one of a mask is the shape that clips the others. */
    private fun group(shape: JsonObject): List<Layer> {
        val children: List<JsonObject> = children(shape)
        if (!shape.isTrue("maskedGroup")) return children.flatMap { layers(it) }
        val mask: PathLayer? =
            children.firstOrNull()?.let { layers(it) }?.singleOrNull() as? PathLayer
        val fill: PenpotPaint? = mask?.fill
        if (mask == null || mask.stroke != null || fill?.color == null || fill.opacity != 1.0) {
            unsupported(shape, "is a mask, and its shape isn't one path with an opaque fill")
            return emptyList()
        }
        return listOf(ClipLayer(mask.path, children.drop(1).flatMap { layers(it) }))
    }

    /** The layers of [shape], from the bottom to the top. */
    private fun children(shape: JsonObject): List<JsonObject> {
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
    private fun svg(shape: JsonObject): List<Layer> {
        val tag: String? = (shape["content"] as? JsonObject)?.string("tag")
        if (tag !in IgnoredTags) {
            unsupported(shape, "is the SVG element `$tag`, which is not supported yet")
        }
        return emptyList()
    }

    private fun path(shape: JsonObject, attributes: JsonObject): List<Layer> {
        val path: PenpotPath? = shape.string("content")?.let(PenpotPath::parseOrNull)
        if (path == null) {
            unsupported(shape, "has a path with commands that are not supported yet")
            return emptyList()
        }
        // Penpot's paths have the coordinates of the page
        val toOrigin: PenpotMatrix = PenpotMatrix.translation(-origin.x, -origin.y)
        return leaf(shape, path.map(toOrigin), attributes)
    }

    private fun radii(shape: JsonObject): List<Double> =
        listOf("r1", "r2", "r3", "r4").map { shape.double(it) ?: 0.0 }

    /** The bounds of a board, a rectangle or an ellipse, before it is rotated. */
    private fun box(shape: JsonObject): PenpotBounds {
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
    private fun outline(shape: JsonObject, outset: Double = 0.0): PenpotPath {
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
    private fun matrix(shape: JsonObject): PenpotMatrix? {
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

    // region paints

    private fun leaf(shape: JsonObject, path: PenpotPath, attributes: JsonObject): List<Layer> =
        fills(shape, path, attributes) + strokes(shape, path, attributes)

    /** The fills of a shape: Penpot's first one is on top. */
    private fun fills(shape: JsonObject, path: PenpotPath, attributes: JsonObject): List<Layer> {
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
        return paints.map { PathLayer(path, isEvenOdd, fill = it) }
    }

    /** The [layers] of a board or a group whose shapes without a fill take [fills]. */
    private fun inside(fills: List<JsonObject>, layers: () -> List<Layer>): List<Layer> {
        val outer: List<JsonObject> = inheritedFills
        inheritedFills = fills
        return layers().also { inheritedFills = outer }
    }

    /**
     * What the shapes without a fill in the group [shape] are painted with: its fills or, as Penpot
     * does in the group of an imported SVG without them, its SVG fill or an opaque black.
     */
    private fun groupFills(shape: JsonObject): List<JsonObject> {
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
    private fun svgReference(key: String, paint: String): String =
        "has the SVG $key `$paint`, a gradient of the imported SVG that Penpot doesn't draw: " +
            "apply a gradient of Penpot to its $key"

    /** The fill of an imported SVG, as `#1c2b33`, which Penpot keeps as it was. */
    private fun svgFill(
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
    private fun colorToken(shape: JsonObject, key: String, paints: Int): String? =
        appliedTokens(shape)[key]?.takeIf { paints == 1 }

    private fun strokes(shape: JsonObject): Int = shape.objects("strokes").size

    /**
     * The token of the width of the stroke of [shape], the one of its four sides, as their keys.
     */
    private fun widthToken(shape: JsonObject): String? {
        val tokens: Map<String, String> = appliedTokens(shape)
        return tokens["strokeWidth"] ?: StrokeSides.map { tokens[it] }.distinct().singleOrNull()
    }

    private fun appliedTokens(shape: JsonObject): Map<String, String> =
        (shape["appliedTokens"] as? JsonObject)
            .orEmpty()
            .mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
            }
            .toMap()

    private fun paint(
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

    /** The strokes of a shape: Penpot's first one is on top. */
    private fun strokes(
        shape: JsonObject,
        path: PenpotPath,
        attributes: JsonObject,
    ): List<Layer> {
        val strokes: List<JsonObject> = shape.objects("strokes")
        val svgStroke: String = attributes.string("stroke") ?: "none"
        if (strokes.isEmpty() && svgStroke != "none") {
            unsupported(
                shape,
                if (Reference.containsMatchIn(svgStroke)) svgReference("stroke", svgStroke)
                else "has the SVG stroke `$svgStroke`: add it in Penpot",
            )
        }
        return strokes.reversed().mapNotNull { stroke(shape, path, it, attributes) }
    }

    private fun stroke(
        shape: JsonObject,
        path: PenpotPath,
        stroke: JsonObject,
        attributes: JsonObject,
    ): Layer? {
        val width: Double = stroke.double("strokeWidth") ?: 1.0
        if (width <= 0.0) return null
        val style: String = stroke.string("strokeStyle") ?: "solid"
        val start: String? = stroke.string("strokeCapStart")
        val end: String? = stroke.string("strokeCapEnd")
        // Penpot draws the dots of a dotted stroke with round caps, whatever its caps
        val cap: String =
            if (style == "dotted") "round"
            else attributes.string("strokeLinecap") ?: start ?: "butt"
        val alignment: String = stroke.string("strokeAlignment") ?: "center"
        val isPath: Boolean = shape.string("type") in setOf("path", "bool")
        val problem: String? =
            when {
                style !in StrokeStyles ->
                    "has a $style stroke, which is not supported yet: make it solid"
                StrokeSides.any { side ->
                    stroke.double(side)?.let { abs(it - width) > Tolerance } == true
                } -> "has a stroke with a width for each side, which is not supported yet"
                start != end || cap !in Caps ->
                    "has the stroke caps `$start` and `$end`: use two round or square ones"
                isPath && alignment == "outer" ->
                    "has an outer stroke, which is not supported yet: center it"
                // Penpot doesn't draw it, so the design and the code would differ
                isPath && cap == "round" && path.hasDot(Tolerance) ->
                    "has a line of length 0 with round caps, a dot that Penpot doesn't draw: draw " +
                        "it as a circle"
                else -> null
            }
        if (problem != null) {
            unsupported(shape, problem)
            return null
        }
        val opacity: Double =
            stroke.double("strokeOpacity")
                ?: attributes.string("strokeOpacity")?.toDoubleOrNull()
                ?: 1.0
        val paint: PenpotPaint =
            paint(
                shape = shape,
                path = path,
                color = stroke.string("strokeColor"),
                gradient = stroke["strokeColorGradient"] as? JsonObject,
                opacity = opacity,
            ) ?: return null
        val drawn =
            PenpotDrawnStroke(
                paint = paint.copy(token = colorToken(shape, "strokeColor", strokes(shape))),
                widthToken = widthToken(shape),
                width = width,
                cap = cap.takeIf { it != "butt" },
                join =
                    attributes.string("strokeLinejoin")?.takeIf { it == "round" || it == "bevel" },
                miter =
                    attributes.string("strokeMiterlimit")?.toDoubleOrNull()?.takeIf { it != 4.0 },
            )
        val dashes: List<Double> = penpotDashes(style, width, stroke).orEmpty()
        fun line(path: PenpotPath, stroke: PenpotDrawnStroke): PathLayer =
            PathLayer(if (dashes.isEmpty()) path else path.dashed(dashes), stroke = stroke)
        return when {
            alignment == "center" -> line(path, drawn)
            // Half of a stroke of twice its width is inside
            isPath -> ClipLayer(path, listOf(line(path, drawn.copy(width = width * 2))))
            alignment == "inner" -> line(outline(shape, outset = -width / 2), drawn)
            else -> line(outline(shape, outset = width / 2), drawn)
        }
    }

    /**
     * The dashes and gaps that Penpot draws for a dashed, dotted or mixed [stroke] of [width], as
     * its renderer computes them (`calculate-dasharray` in `app.main.ui.shapes.attrs`), or null for
     * a solid one, even with a `stroke-dasharray` left from its SVG, which Penpot ignores. An `ImageVector` has no path effect,
     * so the path is cut into the dashes.
     */
    private fun penpotDashes(style: String, width: Double, stroke: JsonObject): List<Double>? =
        when (style) {
            "dashed" ->
                listOf(
                    stroke.double("strokeDash") ?: (width + 10),
                    stroke.double("strokeGap") ?: (width + 10),
                )
            "dotted" -> listOf(0.0, width + 5)
            "mixed" -> listOf(width + 5, width + 5, width + 1, width + 5)
            else -> null
        }

    // endregion

    // region gradients

    /** A gradient of Penpot, whose ends are fractions of the shape. */
    private fun penpotGradient(
        shape: JsonObject,
        path: PenpotPath,
        gradient: JsonObject,
    ): PenpotDrawnGradient? {
        val start = PenpotPoint(gradient.double("startX") ?: 0.5, gradient.double("startY") ?: 0.0)
        val end = PenpotPoint(gradient.double("endX") ?: 0.5, gradient.double("endY") ?: 1.0)
        val isRadial: Boolean = gradient.string("type") == "radial"
        if (isRadial && abs((gradient.double("width") ?: 1.0) - 1.0) > Tolerance) {
            unsupported(shape, "has an elliptical gradient, which is not supported yet")
            return null
        }
        val stops: List<PenpotDrawnStop> =
            gradient.objects("stops").map { stop ->
                PenpotDrawnStop(
                    offset = stop.double("offset") ?: 0.0,
                    color = stop.string("color")?.hexOrNull() ?: return notHexadecimal(shape),
                    opacity = stop.double("opacity") ?: 1.0,
                )
            }
        return gradient(shape, path, isRadial, start, end, start.distanceTo(end), stops)
    }

    private fun notHexadecimal(shape: JsonObject): PenpotDrawnGradient? {
        unsupported(shape, "has a gradient with a color that isn't hexadecimal")
        return null
    }

    /**
     * A gradient whose points are fractions of the bounds of [path], in the units of the drawing. A
     * linear one goes to the point whose projection in units is the projection in fractions, as SVG
     * draws it.
     */
    private fun gradient(
        shape: JsonObject,
        path: PenpotPath,
        isRadial: Boolean,
        start: PenpotPoint,
        end: PenpotPoint,
        radius: Double,
        stops: List<PenpotDrawnStop>,
    ): PenpotDrawnGradient? {
        if (matrix(shape) != null) {
            unsupported(shape, "has a gradient and a rotation, which is not supported yet")
            return null
        }
        // SVG doesn't paint a gradient on a line
        val bounds: PenpotBounds =
            path.bounds()?.takeIf { it.width > 0.0 && it.height > 0.0 } ?: return null
        val startX: Double = bounds.left + start.x * bounds.width
        val startY: Double = bounds.top + start.y * bounds.height
        if (isRadial) {
            if (abs(bounds.width / bounds.height - 1) > SquareTolerance) {
                unsupported(
                    shape,
                    "has a radial gradient and isn't square, which is not supported yet",
                )
                return null
            }
            return PenpotDrawnGradient(
                isRadial = true,
                startX = startX,
                startY = startY,
                endX = startX,
                endY = startY,
                radius = radius * bounds.width,
                stops = stops,
            )
        }
        val x: Double = end.x - start.x
        val y: Double = end.y - start.y
        val squared: Double = x * x + y * y
        if (squared == 0.0) return null
        val gradientX: Double = x / bounds.width / squared
        val gradientY: Double = y / bounds.height / squared
        val length: Double = gradientX * gradientX + gradientY * gradientY
        return PenpotDrawnGradient(
            isRadial = false,
            startX = startX,
            startY = startY,
            endX = startX + gradientX / length,
            endY = startY + gradientY / length,
            radius = 0.0,
            stops = stops,
        )
    }

    // endregion

    /** `#FFF` and `#ffffff` are `#ffffff`. */
    private fun String.hexOrNull(): String? {
        val text: String = trim().lowercase()
        return when {
            !Hex.matches(text) -> null
            text.length == 7 -> text
            else -> text.drop(1).map { "$it$it" }.joinToString(separator = "", prefix = "#")
        }
    }

    private companion object {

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
