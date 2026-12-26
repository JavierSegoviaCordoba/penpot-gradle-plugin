package com.javiersc.penpot.gradle.plugin.internal

/** The shape of a fill under an inner or an outer border. */
internal val FillShape: String =
    """
    |/** [shape] up to the middle of an opaque [border], so the fill doesn't show around it. */
    |private data class FillShape(val shape: Shape, val border: BorderStroke?) : Shape {
    |
    |    override fun createOutline(
    |        size: Size,
    |        layoutDirection: LayoutDirection,
    |        density: Density,
    |    ): Outline {
    |        val outline = shape.createOutline(size, layoutDirection, density)
    |        val isOpaque = (border?.brush as? SolidColor)?.value?.alpha == 1f
    |        if (border == null || !isOpaque) return outline
    |        val inset = with(density) { border.width.toPx() } / 2f
    |        fun CornerRadius.inside() =
    |            CornerRadius((x - inset).coerceAtLeast(0f), (y - inset).coerceAtLeast(0f))
    |        return when (outline) {
    |            is Outline.Rectangle -> Outline.Rectangle(outline.rect.deflate(inset))
    |            is Outline.Rounded ->
    |                with(outline.roundRect) {
    |                    Outline.Rounded(
    |                        RoundRect(
    |                            rect = boundingRect.deflate(inset),
    |                            topLeft = topLeftCornerRadius.inside(),
    |                            topRight = topRightCornerRadius.inside(),
    |                            bottomRight = bottomRightCornerRadius.inside(),
    |                            bottomLeft = bottomLeftCornerRadius.inside(),
    |                        )
    |                    )
    |                }
    |            is Outline.Generic -> outline
    |        }
    |    }
    |}
    |"""
        .trimMargin()

internal val FillShapeClass: String = "FillShape"

/** How far in the middle of a border is, by its alignment: an outer one is out of the shape. */
internal val FillInsets: Map<String, String> =
    mapOf(
        "inner" to "val inset = with(density) { border.width.toPx() } / 2f",
        "outer" to "val inset = -with(density) { border.width.toPx() } / 2f",
    )

/** Draws a layer out of its board: see `outset` of the generator. */
internal val OutsetHelper: String =
    """
    |/** Makes a layer larger than its place, which it goes out of by these sides, as in Penpot. */
    |private fun Modifier.outset(
    |    start: Dp = 0.dp,
    |    top: Dp = 0.dp,
    |    end: Dp = 0.dp,
    |    bottom: Dp = 0.dp,
    |): Modifier = layout { measurable, constraints ->
    |    val horizontal: Int = (start + end).roundToPx()
    |    val vertical: Int = (top + bottom).roundToPx()
    |    val placeable: Placeable = measurable.measure(constraints.offset(horizontal, vertical))
    |    val width: Int = (placeable.width - horizontal).coerceAtLeast(0)
    |    val height: Int = (placeable.height - vertical).coerceAtLeast(0)
    |    layout(width, height) { placeable.placeRelative(-start.roundToPx(), -top.roundToPx()) }
    |}
    |"""
        .trimMargin()

internal val OutsetPaddingSides: List<String> = listOf("p1", "p2", "p3", "p4")

internal val OutsetImports: List<String> =
    listOf(
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.layout.Placeable",
        "androidx.compose.ui.layout.layout",
        "androidx.compose.ui.unit.Dp",
        "androidx.compose.ui.unit.dp",
        "androidx.compose.ui.unit.offset",
    )

/** Cuts a fill and the layers over it to a shape once: see `clipOnce` of the generator. */
internal val ClipOnce: String =
    """
    |/**
    | * Cuts the content to [shape] once, as Penpot: the fill and the layers over it are drawn together, and
    | * what is out of the outline is cleared, so the fill doesn't show at the edge of a photo that covers it.
    | * Skia blends a shape only where it draws, so the cut draws the area out of the outline.
    | */
    |private fun Modifier.clipOnce(shape: Shape): Modifier =
    |    graphicsLayer {
    |        compositingStrategy = CompositingStrategy.Offscreen
    |        clip = true
    |    }
    |        .drawWithCache {
    |            val outside: Path = Path().apply {
    |                fillType = PathFillType.EvenOdd
    |                addRect(Rect(Offset.Zero, size))
    |                addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache))
    |            }
    |            onDrawWithContent {
    |                drawContent()
    |                drawPath(path = outside, color = Color.Black, blendMode = BlendMode.DstOut)
    |            }
    |        }
    |"""
        .trimMargin()

internal val ClipOnceImports: List<String> =
    listOf(
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.draw.drawWithCache",
        "androidx.compose.ui.geometry.Offset",
        "androidx.compose.ui.geometry.Rect",
        "androidx.compose.ui.graphics.BlendMode",
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.CompositingStrategy",
        "androidx.compose.ui.graphics.Path",
        "androidx.compose.ui.graphics.PathFillType",
        "androidx.compose.ui.graphics.Shape",
        "androidx.compose.ui.graphics.addOutline",
        "androidx.compose.ui.graphics.graphicsLayer",
    )

internal val FillShapeImports: List<String> =
    listOf(
        "androidx.compose.foundation.BorderStroke",
        "androidx.compose.ui.geometry.CornerRadius",
        "androidx.compose.ui.geometry.RoundRect",
        "androidx.compose.ui.geometry.Size",
        "androidx.compose.ui.geometry.boundingRect",
        "androidx.compose.ui.graphics.Outline",
        "androidx.compose.ui.graphics.Shape",
        "androidx.compose.ui.graphics.SolidColor",
        "androidx.compose.ui.unit.Density",
        "androidx.compose.ui.unit.LayoutDirection",
    )
