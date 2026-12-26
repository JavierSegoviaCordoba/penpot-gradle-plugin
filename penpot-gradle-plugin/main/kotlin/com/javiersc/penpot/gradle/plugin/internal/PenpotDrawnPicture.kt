package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Where a copy of a drawing with another proportion than its main shows it. Penpot stretches its
 * layers to the new size, but the ones with the proportion lock, as the group of an imported
 * drawing, keep theirs: they are cropped by the copy from the side of their constraint.
 */
internal object PenpotDrawnPicture {

    /** The key of the box of the drawing in its copy, in the JSON of the design. */
    const val Key: String = "drawn"

    /**
     * The box that the drawing of [main] takes in its [copy], from the corner of the copy, or null
     * if it only fills it or its layers don't move together.
     */
    fun of(
        copy: JsonObject,
        main: JsonObject,
        objects: JsonObject,
        mains: Map<String, JsonObject>,
    ): JsonObject? {
        val size: Pair<Double, Double> = size(copy) ?: return null
        val mainSize: Pair<Double, Double> = size(main) ?: return null
        if (abs(size.first / mainSize.first * mainSize.second - size.second) <= Tolerance)
            return null
        val boxes: List<List<Double>> =
            copy.strings("shapes").mapNotNull { id ->
                val layer: JsonObject = objects[id] as? JsonObject ?: return null
                val drawn: JsonObject = layer.string("shapeRef")?.let(mains::get) ?: return null
                val (width: Double, height: Double) = size(layer) ?: return null
                val (mainWidth: Double, mainHeight: Double) = size(drawn) ?: return null
                val scaleX: Double = width / mainWidth
                val scaleY: Double = height / mainHeight
                listOf(
                    at(layer, copy, "x") - at(drawn, main, "x") * scaleX,
                    at(layer, copy, "y") - at(drawn, main, "y") * scaleY,
                    mainSize.first * scaleX,
                    mainSize.second * scaleY,
                )
            }
        val box: List<Double> = boxes.firstOrNull() ?: return null
        fun isSame(other: List<Double>): Boolean =
            box.zip(other).all { (one, two) -> abs(one - two) <= Tolerance }
        if (!boxes.all(::isSame) || isSame(listOf(0.0, 0.0, size.first, size.second))) return null
        return JsonObject(listOf("x", "y", "width", "height").zip(box.map(::JsonPrimitive)).toMap())
    }

    /**
     * The alignment of a picture that covers a copy of [width] and [height] and shows as [drawn],
     * from -1 to 1 in each axis; null if it isn't a crop of it in its own proportion, [ratio].
     */
    fun crop(
        drawn: JsonObject,
        width: Double,
        height: Double,
        ratio: Double,
    ): Pair<Double, Double>? {
        val (drawnWidth: Double, drawnHeight: Double) = size(drawn) ?: return null
        if (abs(drawnWidth / ratio - drawnHeight) > Tolerance) return null
        val outX: Double = drawnWidth - width
        val outY: Double = drawnHeight - height
        // A crop fills one of the sides, and goes out of the other one
        if (minOf(outX, outY) < -Tolerance || minOf(outX, outY) > Tolerance) return null
        fun bias(out: Double, start: Double): Double? =
            if (out <= Tolerance) 0.0 else (-2 * start / out - 1).takeIf { abs(it) <= 1.05 }
        val x: Double = bias(outX, drawn.double("x") ?: 0.0) ?: return null
        val y: Double = bias(outY, drawn.double("y") ?: 0.0) ?: return null
        return x.coerceIn(-1.0, 1.0) to y.coerceIn(-1.0, 1.0)
    }

    private fun size(shape: JsonObject): Pair<Double, Double>? {
        val width: Double = shape.double("width")?.takeIf { it > 0.0 } ?: return null
        val height: Double = shape.double("height")?.takeIf { it > 0.0 } ?: return null
        return width to height
    }

    private fun at(shape: JsonObject, board: JsonObject, key: String): Double =
        (shape.double(key) ?: 0.0) - (board.double(key) ?: 0.0)

    private const val Tolerance: Double = 0.5
}
