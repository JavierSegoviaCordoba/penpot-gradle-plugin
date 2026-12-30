package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** How the helpers of the dashes take their stroke, in each place of their code that reads it. */
internal enum class DashesStroke(
    val parameters: String,
    /** When they draw nothing. */
    val guard: String,
    val width: String,
    val paint: String,
) {
    Tokens(
        parameters = "width: Dp, color: Color",
        guard = "",
        width = "width",
        paint = "color = color",
    ),
    /** For a width that is 0 in some theme, which would be a hairline. */
    TokensOrNone(
        parameters = "width: Dp, color: Color",
        guard = "if (width == 0.dp) this else ",
        width = "width",
        paint = "color = color",
    ),
    /** The `border` that a root takes. */
    Border(
        parameters = "border: BorderStroke?",
        guard = "if (border == null) this else ",
        width = "border.width",
        paint = "brush = border.brush",
    ),
}

/**
 * A dashed inner stroke, which `border` can't draw, inside the outline of the shape, with dashes
 * and gaps of 10 more than the stroke, as Penpot draws them. A layer smaller than the stroke, as
 * one measured at zero before it has content, has no inside for it, so it draws none.
 */
internal fun dashedBorder(stroke: DashesStroke): String =
    """
    |/** Draws a dashed inner stroke, which `border` can't. */
    |private fun Modifier.dashedBorder(${stroke.parameters}, shape: Shape): Modifier =
    |    ${stroke.guard}drawWithContent {
    |        drawContent()
    |        val stroke: Float = ${stroke.width}.toPx()
    |        // Nothing is inside a layer smaller than its stroke
    |        if (size.width < stroke || size.height < stroke) return@drawWithContent
    |        val dash: Float = stroke + 10.dp.toPx()
    |        inset(stroke / 2) {
    |            drawOutline(
    |                outline = shape.createOutline(size, layoutDirection, this),
    |                ${stroke.paint},
    |                style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
    |            )
    |        }
    |    }
    |"""
        .trimMargin()

/**
 * A dotted inner stroke, as Penpot draws it: round dots as wide as twice the stroke, at the width
 * and 5 more from one to the next, of which only the half inside the outline is seen.
 */
internal fun dottedBorder(stroke: DashesStroke): String =
    """
    |/** Draws a dotted inner stroke, which `border` can't. */
    |private fun Modifier.dottedBorder(${stroke.parameters}, shape: Shape): Modifier =
    |    ${stroke.guard}drawWithContent {
    |        drawContent()
    |        val stroke: Float = ${stroke.width}.toPx()
    |        // Nothing is inside a layer smaller than its stroke
    |        if (size.width < stroke || size.height < stroke) return@drawWithContent
    |        val outline: Outline = shape.createOutline(size, layoutDirection, this)
    |        val dots: PathEffect = PathEffect.dashPathEffect(floatArrayOf(0f, stroke + 5.dp.toPx()))
    |        clipPath(Path().apply { addOutline(outline) }) {
    |            drawOutline(
    |                outline = outline,
    |                ${stroke.paint},
    |                style = Stroke(width = stroke * 2, cap = StrokeCap.Round, pathEffect = dots),
    |            )
    |        }
    |    }
    |"""
        .trimMargin()

internal val DashStyles: Set<String> = setOf("dashed", "dotted")

internal val JsonObject.strokeStyle: String
    get() = text("style").ifEmpty { "solid" }

/** The stroke has dashes or dots inside the outline, the ones that a helper draws. */
internal val JsonObject.isInnerDashes: Boolean
    get() = strokeStyle in DashStyles && text("alignment").ifEmpty { "inner" } == "inner"

/** The helper that draws the dashes of a [stroke], which it takes as [taken] says. */
internal fun dashes(stroke: JsonObject, taken: DashesStroke): String =
    if (stroke.strokeStyle == "dotted") dottedBorder(taken) else dashedBorder(taken)

internal fun dashesImports(stroke: JsonObject): List<String> =
    if (stroke.strokeStyle == "dotted") DottedBorderImports else DashedBorderImports

internal val DottedBorderImports: List<String> =
    listOf(
        "androidx.compose.ui.draw.drawWithContent",
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.Outline",
        "androidx.compose.ui.graphics.Path",
        "androidx.compose.ui.graphics.PathEffect",
        "androidx.compose.ui.graphics.Shape",
        "androidx.compose.ui.graphics.StrokeCap",
        "androidx.compose.ui.graphics.addOutline",
        "androidx.compose.ui.graphics.drawOutline",
        "androidx.compose.ui.graphics.drawscope.Stroke",
        "androidx.compose.ui.graphics.drawscope.clipPath",
        "androidx.compose.ui.unit.Dp",
        "androidx.compose.ui.unit.dp",
    )

internal val DashedBorderImports: List<String> =
    listOf(
        "androidx.compose.ui.draw.drawWithContent",
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.PathEffect",
        "androidx.compose.ui.graphics.Shape",
        "androidx.compose.ui.graphics.drawOutline",
        "androidx.compose.ui.graphics.drawscope.Stroke",
        "androidx.compose.ui.graphics.drawscope.inset",
        "androidx.compose.ui.unit.Dp",
        "androidx.compose.ui.unit.dp",
    )

/** Draws a `BorderStroke?` inside the outline, as Penpot's inner stroke. */
internal val InnerBorder: String =
    """
    |/** Draws [border] inside the outline of [shape], as Penpot's inner stroke. */
    |private fun Modifier.innerBorder(border: BorderStroke?, shape: Shape): Modifier =
    |    if (border == null) this else this.border(border = border, shape = shape)
    |"""
        .trimMargin()

internal val InnerBorderImports: List<String> =
    listOf(
        "androidx.compose.foundation.BorderStroke",
        "androidx.compose.foundation.border",
        "androidx.compose.ui.graphics.Shape",
    )

/**
 * Draws the drop shadows of a layer with a translucent fill, which would show through it: Compose's
 * `dropShadow` paints the whole shape of the shadow, also under the layer.
 */
internal val OuterDropShadows: String =
    """
    |/**
    | * Draws the drop [shadows] of [shape], the first one on top, only out of its outline: the fill can be
    | * translucent, and they would show through it.
    | */
    |private fun Modifier.outerDropShadows(shape: Shape, shadows: List<Shadow>): Modifier =
    |    drawWithCache {
    |        val outline: Outline = shape.createOutline(size, layoutDirection, this)
    |        val path: Path = Path().apply { addOutline(outline) }
    |        val painters: List<DropShadowPainter> =
    |            shadows.asReversed().map { obtainShadowContext().createDropShadowPainter(shape, it) }
    |        onDrawBehind {
    |            clipPath(path, clipOp = ClipOp.Difference) {
    |                painters.forEach { painter -> with(painter) { draw(size) } }
    |            }
    |        }
    |    }
    |"""
        .trimMargin()

internal val OuterDropShadowsImports: List<String> =
    listOf(
        PenpotComponentImports.Modifier,
        PenpotComponentImports.Shadow,
        PenpotComponentImports.Shape,
        "androidx.compose.ui.draw.drawWithCache",
        "androidx.compose.ui.graphics.ClipOp",
        "androidx.compose.ui.graphics.Outline",
        "androidx.compose.ui.graphics.Path",
        "androidx.compose.ui.graphics.addOutline",
        "androidx.compose.ui.graphics.drawscope.clipPath",
        "androidx.compose.ui.graphics.shadow.DropShadowPainter",
    )

/** Draws a `BorderStroke?` outside the outline without changing the size, as Penpot does. */
internal val OuterBorder: String =
    """
    |/** Draws [border] outside the outline of [shape], as Penpot's outer stroke, without changing the size. */
    |private fun Modifier.outerBorder(border: BorderStroke?, shape: Shape): Modifier =
    |    if (border == null) this
    |    else
    |        drawWithContent {
    |            drawContent()
    |            val outline: Outline = shape.createOutline(size, layoutDirection, this)
    |            clipPath(Path().apply { addOutline(outline) }, clipOp = ClipOp.Difference) {
    |                drawOutline(outline = outline, brush = border.brush, style = Stroke(width = border.width.toPx() * 2))
    |            }
    |        }
    |"""
        .trimMargin()

internal val OuterBorderImports: List<String> =
    listOf(
        "androidx.compose.foundation.BorderStroke",
        "androidx.compose.ui.draw.drawWithContent",
        "androidx.compose.ui.graphics.ClipOp",
        "androidx.compose.ui.graphics.Outline",
        "androidx.compose.ui.graphics.Path",
        "androidx.compose.ui.graphics.Shape",
        "androidx.compose.ui.graphics.addOutline",
        "androidx.compose.ui.graphics.drawOutline",
        "androidx.compose.ui.graphics.drawscope.Stroke",
        "androidx.compose.ui.graphics.drawscope.clipPath",
    )

/** Draws a `BorderStroke?` centered on the outline, half inside and half outside. */
internal val CenterBorder: String =
    """
    |/** Draws [border] centered on the outline of [shape], as Penpot's center stroke. */
    |private fun Modifier.centerBorder(border: BorderStroke?, shape: Shape): Modifier =
    |    if (border == null) this
    |    else
    |        drawWithContent {
    |            drawContent()
    |            drawOutline(
    |                outline = shape.createOutline(size, layoutDirection, this),
    |                brush = border.brush,
    |                style = Stroke(width = border.width.toPx()),
    |            )
    |        }
    |"""
        .trimMargin()

internal val CenterBorderImports: List<String> =
    listOf(
        "androidx.compose.foundation.BorderStroke",
        "androidx.compose.ui.draw.drawWithContent",
        "androidx.compose.ui.graphics.Shape",
        "androidx.compose.ui.graphics.drawOutline",
        "androidx.compose.ui.graphics.drawscope.Stroke",
    )
