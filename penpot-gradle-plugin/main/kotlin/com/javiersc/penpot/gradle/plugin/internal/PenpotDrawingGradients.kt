package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.SquareTolerance
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.Tolerance
import kotlin.math.abs
import kotlinx.serialization.json.JsonObject

/** A gradient of Penpot, whose ends are fractions of the shape. */
internal fun PenpotDrawingExtractor.penpotGradient(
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

internal fun PenpotDrawingExtractor.notHexadecimal(shape: JsonObject): PenpotDrawnGradient? {
    unsupported(shape, "has a gradient with a color that isn't hexadecimal")
    return null
}

/**
 * A gradient whose points are fractions of the bounds of [path], in the units of the drawing. A
 * linear one goes to the point whose projection in units is the projection in fractions, as SVG
 * draws it.
 */
internal fun PenpotDrawingExtractor.gradient(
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
