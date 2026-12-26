package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The strokes of Penpot with another width at each side, as the line at the start of a panel. */
internal object PenpotSideBorder {

    /** The key of the width of each side of a stroke that isn't the same around its layer. */
    const val Key: String = "sides"

    /** The name of each side in the code, by the key of its width in Penpot, and of its token. */
    val Sides: Map<String, String> =
        mapOf(
            "strokeWidthLeft" to "start",
            "strokeWidthTop" to "top",
            "strokeWidthRight" to "end",
            "strokeWidthBottom" to "bottom",
        )

    /** The widths of the sides of a [stroke] of Penpot, null if they are the same. */
    fun of(stroke: JsonObject): JsonObject? {
        val widths: Map<String, Double> =
            Sides.keys.associateWith { stroke.double(it) ?: return null }
        if (widths.values.distinct().size == 1) return null
        return JsonObject(widths.mapValues { JsonPrimitive(it.value) })
    }

    /** The sides of [sides], as [of] writes them, that have a stroke, with their widths. */
    fun drawn(sides: JsonObject): Map<String, Double> =
        Sides.keys.associateWith { sides.double(it) ?: 0.0 }.filterValues { it > 0.0 }

    /** The modifier named [function], which draws the strokes of the sides. */
    fun modifier(function: String, visibility: String): String =
        """
        |/** Draws a stroke of [color] inside the sides that have a width, over the layers, as Penpot. */
        |$visibility fun Modifier.$function(
        |    color: Color,
        |    start: Dp = 0.dp,
        |    top: Dp = 0.dp,
        |    end: Dp = 0.dp,
        |    bottom: Dp = 0.dp,
        |): Modifier = drawWithContent {
        |    drawContent()
        |    val isLtr: Boolean = layoutDirection == LayoutDirection.Ltr
        |    val left: Float = (if (isLtr) start else end).toPx()
        |    val right: Float = (if (isLtr) end else start).toPx()
        |    drawRect(color = color, size = Size(left, size.height))
        |    drawRect(color = color, topLeft = Offset(size.width - right, 0f), size = Size(right, size.height))
        |    // The corners are drawn once, as the color can be translucent
        |    val width: Float = (size.width - left - right).coerceAtLeast(0f)
        |    drawRect(color = color, topLeft = Offset(left, 0f), size = Size(width, top.toPx()))
        |    drawRect(
        |        color = color,
        |        topLeft = Offset(left, size.height - bottom.toPx()),
        |        size = Size(width, bottom.toPx()),
        |    )
        |}
        |"""
            .trimMargin()

    val Imports: List<String> =
        listOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.dp",
        )
}
