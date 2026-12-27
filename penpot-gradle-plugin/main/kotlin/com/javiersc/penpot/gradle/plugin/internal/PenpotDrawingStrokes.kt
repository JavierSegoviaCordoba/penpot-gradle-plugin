package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.Caps
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.Reference
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.StrokeSides
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.StrokeStyles
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.Tolerance
import kotlin.math.abs
import kotlinx.serialization.json.JsonObject

/** The strokes of a shape: Penpot's first one is on top. */
internal fun PenpotDrawingExtractor.strokes(
    shape: JsonObject,
    path: PenpotPath,
    attributes: JsonObject,
): List<PenpotReadLayer> {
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

internal fun PenpotDrawingExtractor.stroke(
    shape: JsonObject,
    path: PenpotPath,
    stroke: JsonObject,
    attributes: JsonObject,
): PenpotReadLayer? {
    val width: Double = stroke.double("strokeWidth") ?: 1.0
    if (width <= 0.0) return null
    val style: String = stroke.string("strokeStyle") ?: "solid"
    val start: String? = stroke.string("strokeCapStart")
    val end: String? = stroke.string("strokeCapEnd")
    // Penpot draws the dots of a dotted stroke with round caps, whatever its caps
    val cap: String =
        if (style == "dotted") "round" else attributes.string("strokeLinecap") ?: start ?: "butt"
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
            join = attributes.string("strokeLinejoin")?.takeIf { it == "round" || it == "bevel" },
            miter = attributes.string("strokeMiterlimit")?.toDoubleOrNull()?.takeIf { it != 4.0 },
        )
    val dashes: List<Double> = penpotDashes(style, width, stroke).orEmpty()
    fun line(path: PenpotPath, stroke: PenpotDrawnStroke): PenpotReadPath =
        PenpotReadPath(if (dashes.isEmpty()) path else path.dashed(dashes), stroke = stroke)
    return when {
        alignment == "center" -> line(path, drawn)
        // Half of a stroke of twice its width is inside
        isPath -> PenpotReadClip(path, listOf(line(path, drawn.copy(width = width * 2))))
        alignment == "inner" -> line(outline(shape, outset = -width / 2), drawn)
        else -> line(outline(shape, outset = width / 2), drawn)
    }
}

/**
 * The dashes and gaps that Penpot draws for a dashed, dotted or mixed [stroke] of [width], as its
 * renderer computes them (`calculate-dasharray` in `app.main.ui.shapes.attrs`), or null for a solid
 * one, even with a `stroke-dasharray` left from its SVG, which Penpot ignores. An `ImageVector` has
 * no path effect, so the path is cut into the dashes.
 */
internal fun PenpotDrawingExtractor.penpotDashes(
    style: String,
    width: Double,
    stroke: JsonObject,
): List<Double>? =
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
