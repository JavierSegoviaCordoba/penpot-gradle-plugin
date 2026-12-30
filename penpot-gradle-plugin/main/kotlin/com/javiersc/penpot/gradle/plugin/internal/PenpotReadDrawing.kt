package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawingExtractor.Companion.Tolerance
import kotlin.math.abs

/** A layer whose path isn't written yet, to compare it with the one of another variant. */
internal sealed interface PenpotReadLayer {
    val paints: List<PenpotPaint>

    fun mapPaints(transform: (PenpotPaint) -> PenpotPaint): PenpotReadLayer
}

internal data class PenpotReadPath(
    val path: PenpotPath,
    val isEvenOdd: Boolean = false,
    val fill: PenpotPaint? = null,
    val stroke: PenpotDrawnStroke? = null,
    /** The fill or the stroke of the board of the drawing. */
    val isRoot: Boolean = false,
) : PenpotReadLayer {
    override val paints: List<PenpotPaint>
        get() = listOfNotNull(fill, stroke?.paint)

    override fun mapPaints(transform: (PenpotPaint) -> PenpotPaint): PenpotReadPath =
        copy(
            fill = fill?.let(transform),
            stroke = stroke?.let { it.copy(paint = transform(it.paint)) },
        )
}

internal data class PenpotReadClip(val path: PenpotPath, val layers: List<PenpotReadLayer>) :
    PenpotReadLayer {
    override val paints: List<PenpotPaint>
        get() = layers.flatMap { it.paints }

    override fun mapPaints(transform: (PenpotPaint) -> PenpotPaint): PenpotReadClip =
        copy(layers = layers.map { it.mapPaints(transform) })
}

/** The layers of a drawing, to compare it with other variants before it is written. */
internal class PenpotReadDrawing(
    val width: Double,
    val height: Double,
    private val layers: List<PenpotReadLayer>,
    private val unsupported: List<String>,
) {

    /** The same drawing without its color, which each copy gives it, if it has only one. */
    fun withoutColor(): PenpotReadDrawing {
        val paints: List<PenpotPaint> = layers.flatMap { it.paints }
        if (paints.flatMap { it.colors }.distinct().size != 1) return this
        if (paints.any { it.gradient != null }) return this
        val uncolored: List<PenpotReadLayer> = layers.map { layer ->
            layer.mapPaints { it.copy(color = null, token = null) }
        }
        return PenpotReadDrawing(width, height, uncolored, unsupported)
    }

    fun isSame(other: PenpotReadDrawing): Boolean =
        abs(width - other.width) <= Tolerance &&
            abs(height - other.height) <= Tolerance &&
            unsupported == other.unsupported &&
            isSame(layers, other.layers)

    private fun isSame(first: List<PenpotReadLayer>, second: List<PenpotReadLayer>): Boolean =
        first.size == second.size &&
            first.zip(second).all { (a, b) ->
                when (a) {
                    is PenpotReadClip ->
                        b is PenpotReadClip &&
                            a.path.isSame(b.path, Tolerance) &&
                            isSame(a.layers, b.layers)
                    is PenpotReadPath ->
                        b is PenpotReadPath &&
                            a.path.isSame(b.path, Tolerance) &&
                            a.copy(path = b.path) == b
                }
            }

    fun drawing(
        variants: List<Map<String, String>>,
        facts: PenpotFacts,
    ): PenpotDrawing =
        PenpotDrawing(
            variants = variants,
            width = width,
            height = height,
            layers = write(layers),
            unsupported = unsupported,
            facts = facts,
        )

    private fun write(layers: List<PenpotReadLayer>): List<PenpotDrawingLayer> =
        layers.map { layer ->
            when (layer) {
                is PenpotReadClip -> PenpotDrawnClip(layer.path.toData(), write(layer.layers))
                is PenpotReadPath ->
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
