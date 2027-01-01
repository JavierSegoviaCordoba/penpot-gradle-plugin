package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.round
import kotlinx.serialization.json.JsonObject

/** A size of the design, and how its token is read. */
internal class PenpotKnownSize(val value: Double, val code: () -> String?)

/**
 * What is free at each side of a layer of size [inner] in the middle of a board of size [outer], as
 * an icon in a field that is higher than it.
 */
internal fun centeredSpace(
    outer: PenpotKnownSize,
    inner: PenpotKnownSize,
): PenpotClickEffects.Distance? {
    // Penpot saves 20 as 20.0003
    val space: Double = round((outer.value - inner.value) / 2 * Precision) / Precision
    if (space <= 0.0) return null
    return PenpotClickEffects.Distance(space) {
        val around: String? = outer.code()
        val own: String? = inner.code()
        if (around == null || own == null) null else "($around - $own) / 2"
    }
}

/**
 * The [centeredSpace] of [layer] in [board], from top to bottom if [isVertical], or null if it
 * isn't in its middle or one of their sizes isn't known: the padding is what is free then.
 */
internal fun PenpotVariantWriter.centeredSpace(
    board: PenpotShape,
    layer: PenpotShape,
    isVertical: Boolean,
): PenpotClickEffects.Distance? {
    val isAlong: Boolean = board.flexDirection.startsWith("column") == isVertical
    val place: String =
        when {
            !isAlong -> layer.alignSelf ?: board.alignItems
            board.children.count { !it.isAbsolute } == 1 -> board.justifyContent
            else -> return null
        }
    val sides: List<String> = if (isVertical) listOf("p1", "p3") else listOf("p2", "p4")
    val margins: List<String> = if (isVertical) listOf("m1", "m3") else listOf("m2", "m4")
    val isEven: Boolean =
        (board.padding[sides.first()] ?: 0.0) == (board.padding[sides.last()] ?: 0.0) &&
            margins.all { (layer.margin[it] ?: 0.0) == 0.0 }
    if (place != "center" || !isEven) return null
    return centeredSpace(
        outer = leastSize(board, isVertical) ?: return null,
        inner = ownSize(layer, isVertical) ?: return null,
    )
}

/** The size that [board] always has along one axis, however small its content is. */
private fun PenpotVariantWriter.leastSize(
    board: PenpotShape,
    isVertical: Boolean,
): PenpotKnownSize? {
    val dimension: String = if (isVertical) "height" else "width"
    val sizing: String = if (isVertical) board.verticalSizing else board.horizontalSizing
    val least: String = if (isVertical) "layoutItemMinH" else "layoutItemMinW"
    return if (sizing == "fix")
        knownSize(board, dimension, if (isVertical) board.height else board.width)
    else knownSize(board, least, if (isVertical) board.minHeight else board.minWidth)
}

/** The size of [layer], or the one of the only layer that it hugs, as the icon of a button. */
private fun PenpotVariantWriter.ownSize(layer: PenpotShape, isVertical: Boolean): PenpotKnownSize? {
    val dimension: String = if (isVertical) "height" else "width"
    val value: Double = if (isVertical) layer.height else layer.width
    val sizing: String = if (isVertical) layer.verticalSizing else layer.horizontalSizing
    if (sizing == "fill") return null
    knownSize(layer, dimension, value)?.let {
        return it
    }
    val sides: List<String> = if (isVertical) listOf("p1", "p3") else listOf("p2", "p4")
    val isHugging: Boolean =
        sizing == "auto" &&
            layer.component == null &&
            sides.all { (layer.padding[it] ?: 0.0) == 0.0 }
    val only: PenpotShape = layer.children.singleOrNull()?.takeIf { isHugging } ?: return null
    return ownSize(only, isVertical)
}

private fun PenpotVariantWriter.knownSize(
    shape: PenpotShape,
    key: String,
    value: Double?,
): PenpotKnownSize? {
    val token: String = shape.tokens[key] ?: return null
    if (value == null) return null
    return PenpotKnownSize(value) { tokenReference(shape, token, PenpotTokenKind.Dp, key) }
}

/**
 * The same one of a [copy] in a [board] of a screen. A copy has no token of the size that its
 * component has, so it can only say that it is as much as what is [needed].
 */
internal fun PenpotScreenWriter.centeredSpace(
    board: JsonObject,
    copy: JsonObject,
    isVertical: Boolean,
    needed: Double,
): PenpotClickEffects.Distance? {
    val isAlong: Boolean =
        (board.string("layoutFlexDir")?.startsWith("column") == true) == isVertical
    val place: String? =
        when {
            !isAlong -> copy.string("layoutItemAlignSelf") ?: board.string("layoutAlignItems")
            board.objects("children").size == 1 -> board.string("layoutJustifyContent")
            else -> null
        }
    val sides: List<String> = if (isVertical) listOf("1", "3") else listOf("2", "4")
    val padding: List<Double> = sides.map { board.child("layoutPadding")?.double("p$it") ?: 0.0 }
    val margin: List<Double> = sides.map { copy.child("layoutItemMargin")?.double("m$it") ?: 0.0 }
    val isEven: Boolean = padding.distinct().size == 1 && margin.all { it == 0.0 }
    val sizing: String = if (isVertical) "layoutItemVSizing" else "layoutItemHSizing"
    val isKnown: Boolean =
        (board.string(sizing) ?: "fix") == "fix" && (copy.string(sizing) ?: "fix") != "fill"
    if (place != "center" || !isEven || !isKnown) return null
    fun size(node: JsonObject): PenpotKnownSize? =
        node.double(if (isVertical) "height" else "width")?.let { PenpotKnownSize(it) { null } }
    return centeredSpace(
            outer = size(board) ?: return null,
            inner = size(copy) ?: return null,
        )
        ?.takeIf { it.value >= needed }
}

private const val Precision: Double = 100.0
