package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.ceil
import kotlinx.serialization.json.JsonObject

/**
 * Reports the clicks whose hover is cut by a scroll, which cuts what goes over its [top] and its
 * [bottom] edges: the effects of a layer without a background go out of it, so it needs that room
 * between it and the edge. [layers] are the ones that scroll, and [top] and [bottom] the room that
 * scrolls with them, or null for an edge that doesn't cut.
 */
internal fun PenpotScreenWriter.checkHoverCuts(
    layers: List<JsonObject>,
    top: Double?,
    bottom: Double?,
) {
    val flow: List<JsonObject> = layers.filter(::isInFlow)
    if (top != null) {
        flow.firstOrNull()?.let { checkHoverCut(it, ScrollEdge.Top, top, emptyList()) }
    }
    if (bottom != null) {
        flow.lastOrNull()?.let { checkHoverCut(it, ScrollEdge.Bottom, bottom, emptyList()) }
    }
}

/** The hover cuts of the [layers] of a [board] that scrolls whole, with its padding. */
internal fun PenpotScreenWriter.checkHoverCuts(board: JsonObject, layers: List<JsonObject>) {
    val padding: JsonObject? = board.child("layoutPadding")
    checkHoverCuts(layers, padding?.double("p1") ?: 0.0, padding?.double("p3") ?: 0.0)
}

private enum class ScrollEdge(val side: String, val padding: String, val margin: String) {
    Top("top", "p1", "m1"),
    Bottom("bottom", "p3", "m3"),
}

private fun isInFlow(layer: JsonObject): Boolean =
    layer.flag("hidden") != true && layer.flag("absolute") != true

/** [node] is at the [edge] of a scroll, with [room] up to it, and [path] are its parents. */
private fun PenpotScreenWriter.checkHoverCut(
    node: JsonObject,
    edge: ScrollEdge,
    room: Double,
    path: List<String>,
) {
    val space: Double = room + (node.child("layoutItemMargin")?.double(edge.margin) ?: 0.0)
    val names: List<String> = path + node.string("name").orEmpty()
    val look: PenpotClickEffects.Look? =
        if (node.child("copy") != null) clickedLook(node) else boardLook(node)
    if (look != null) {
        val missing: Double = reach(node, look) - space
        if (missing > SizeTolerance) {
            boardProblem(
                PenpotScreenRule.Layout,
                "the hover of `${names.joinToString(" › ")}` has no room at its ${edge.side} in " +
                    "the scroll, which cuts it, ${ceil(missing).toInt()}px are missing: give them " +
                    "inside the board that scrolls, or give it a background",
            )
        }
        return
    }
    // A board that shows a background keeps the effects of its layers inside it
    if (node.child("copy") != null || isSeen(node)) return
    val children: List<JsonObject> = node.objects("children").filter(::isInFlow)
    val inside: Double = space + (node.child("layoutPadding")?.double(edge.padding) ?: 0.0)
    val atEdge: List<JsonObject> =
        when {
            node.string("layoutFlexDir")?.startsWith("column") != true -> children
            edge == ScrollEdge.Top -> children.take(1)
            else -> children.takeLast(1)
        }
    atEdge.forEach { checkHoverCut(it, edge, inside, names) }
}

/** What the effects of a click of [node] go out of it, over and under it. */
private fun reach(node: JsonObject, look: PenpotClickEffects.Look): Double {
    val width: Double = node.double("width") ?: return 0.0
    val height: Double = node.double("height") ?: return 0.0
    val clicked = PenpotClickEffects.Clicked(look.kind, width, height)
    return when (look.kind) {
        PenpotClickEffects.Kind.Layer -> 0.0
        PenpotClickEffects.Kind.Circle -> clicked.circleY
        PenpotClickEffects.Kind.Around -> if (look.hasTops) 0.0 else clicked.y
    }
}
