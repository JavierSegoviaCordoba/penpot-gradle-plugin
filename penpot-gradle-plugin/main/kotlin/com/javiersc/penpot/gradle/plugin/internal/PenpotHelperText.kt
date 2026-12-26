package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun JsonObject.text(key: String): String =
    (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

/** `Color(0x99C8323C)` of a Penpot hex color and its opacity, or null if it isn't one. */
internal fun rawColor(hex: String, opacity: Double): String? {
    val rgb: String = hex.trim().removePrefix("#")
    if (rgb.length != 6 || rgb.toLongOrNull(16) == null) return null
    val alpha: Int = kotlin.math.round(opacity.coerceIn(0.0, 1.0) * 255).toInt()
    return "Color(0x%02X%s)".format(alpha, rgb.uppercase())
}

/** The imports of the types in [type], as `BorderStroke` in `BorderStroke?`. */
internal fun typeImports(type: String): List<String> =
    TypeImports.filterKeys { name -> Regex("\\b$name\\b").containsMatchIn(type) }.values.toList()

internal fun PenpotSize.designNumber(): String =
    "${width.designNumber()} × ${height.designNumber()}"

/** The name in [IconComposable] of the composable that each theme names. */
internal val IconFunction: String = "DesignIcon"

/**
 * The icons as Penpot draws them, for every component of the package and their callers, in the
 * composable [IconFunction]. `Image` can't: it clips to its bounds and scales the strokes.
 */
internal val IconComposable: String =
    """
    |/**
    | * The icon [imageVector] with the color [tint], as Penpot draws it: the tips of a stroke that go
    | * out of its bounds are drawn, which `Image` cuts.
    | *
    | * An `ImageVector` scales its strokes with its size, so an icon of 24 with a stroke of 2 has one
    | * of 1.33 at 16. With a [stroke], the thickest one has that width at any size, and the others
    | * keep their proportion to it. The fills don't change.
    | */
    |@Composable
    |public fun $IconFunction(
    |    imageVector: ImageVector,
    |    tint: Color,
    |    modifier: Modifier = Modifier,
    |    stroke: Dp = Dp.Unspecified,
    |) {
    |    val density = LocalDensity.current
    |    val painter =
    |        remember(imageVector, stroke, density) {
    |            ${IconFunction}Painter(imageVector, stroke, density)
    |        }
    |    Box(
    |        modifier =
    |            modifier.paint(
    |                painter = painter,
    |                contentScale = ContentScale.Fit,
    |                alpha = tint.alpha,
    |                colorFilter = ColorFilter.tint(tint.copy(alpha = 1f)),
    |            ),
    |    )
    |}
    |
    |/** Draws the paths of [icon], without a bitmap of its size as Compose's `VectorPainter`. */
    |private class ${IconFunction}Painter(
    |    private val icon: ImageVector,
    |    private val stroke: Dp,
    |    density: Density,
    |) : Painter() {
    |    private val root = Group(icon.root)
    |    private val thickestStroke: Float = icon.root.thickestStroke()
    |    private var layerAlpha: Float = 1f
    |    private var tint: ColorFilter? = null
    |
    |    override val intrinsicSize: Size =
    |        with(density) { Size(icon.defaultWidth.toPx(), icon.defaultHeight.toPx()) }
    |
    |    override fun applyAlpha(alpha: Float): Boolean {
    |        layerAlpha = alpha
    |        return true
    |    }
    |
    |    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
    |        tint = colorFilter
    |        return true
    |    }
    |
    |    override fun DrawScope.onDraw() {
    |        val scaleX = size.width / icon.viewportWidth
    |        val scaleY = size.height / icon.viewportHeight
    |        val ownStroke = thickestStroke * minOf(scaleX, scaleY)
    |        val strokeScale =
    |            if (stroke.isSpecified && ownStroke > 0f) stroke.toPx() / ownStroke else 1f
    |        val isMirrored = icon.autoMirror && layoutDirection == LayoutDirection.Rtl
    |        // The paths that overlap have the alpha once
    |        val isLayer = layerAlpha < 1f
    |        if (isLayer) {
    |            val bounds = Rect(-size.width, -size.height, size.width * 2, size.height * 2)
    |            drawContext.canvas.saveLayer(bounds, Paint().apply { alpha = layerAlpha })
    |        }
    |        withTransform({
    |            if (isMirrored) scale(-1f, 1f)
    |            scale(scaleX, scaleY, Offset.Zero)
    |        }) {
    |            draw(root, strokeScale)
    |        }
    |        if (isLayer) drawContext.canvas.restore()
    |    }
    |
    |    private fun DrawScope.draw(group: Group, strokeScale: Float) {
    |        val node = group.node
    |        withTransform({
    |            translate(node.translationX + node.pivotX, node.translationY + node.pivotY)
    |            rotate(node.rotation, Offset.Zero)
    |            scale(node.scaleX, node.scaleY, Offset.Zero)
    |            translate(-node.pivotX, -node.pivotY)
    |            group.clip?.let { clipPath(it) }
    |        }) {
    |            group.children.forEach { child ->
    |                when (child) {
    |                    is Group -> draw(child, strokeScale)
    |                    is Outline -> draw(child, strokeScale)
    |                }
    |            }
    |        }
    |    }
    |
    |    private fun DrawScope.draw(outline: Outline, strokeScale: Float) {
    |        val node = outline.node
    |        node.fill?.let {
    |            drawPath(outline.path, brush = it, alpha = node.fillAlpha, colorFilter = tint)
    |        }
    |        node.stroke?.let {
    |            drawPath(
    |                path = outline.path,
    |                brush = it,
    |                alpha = node.strokeAlpha,
    |                style =
    |                    Stroke(
    |                        width = node.strokeLineWidth * strokeScale,
    |                        miter = node.strokeLineMiter,
    |                        cap = node.strokeLineCap,
    |                        join = node.strokeLineJoin,
    |                    ),
    |                colorFilter = tint,
    |            )
    |        }
    |    }
    |
    |    private fun VectorGroup.thickestStroke(): Float =
    |        maxOf(abs(scaleX), abs(scaleY)) *
    |            (maxOfOrNull { node ->
    |                when (node) {
    |                    is VectorGroup -> node.thickestStroke()
    |                    is VectorPath -> if (node.stroke == null) 0f else node.strokeLineWidth
    |                }
    |            } ?: 0f)
    |
    |    private sealed interface Node
    |
    |    private class Group(val node: VectorGroup) : Node {
    |        val clip: Path? = node.clipPathData.takeIf { it.isNotEmpty() }?.toPath()
    |        val children: List<Node> =
    |            node.map { child ->
    |                when (child) {
    |                    is VectorGroup -> Group(child)
    |                    is VectorPath -> Outline(child)
    |                }
    |            }
    |    }
    |
    |    private class Outline(val node: VectorPath) : Node {
    |        val path: Path = trimmed().apply { fillType = node.pathFillType }
    |
    |        private fun trimmed(): Path {
    |            val whole = node.pathData.toPath()
    |            if (node.trimPathStart == 0f && node.trimPathEnd == 1f) return whole
    |            val measure = PathMeasure().apply { setPath(whole, forceClosed = false) }
    |            val start = (node.trimPathStart + node.trimPathOffset) % 1f * measure.length
    |            val end = (node.trimPathEnd + node.trimPathOffset) % 1f * measure.length
    |            return Path().also { path ->
    |                if (start > end) {
    |                    measure.getSegment(start, measure.length, path, true)
    |                    measure.getSegment(0f, end, path, true)
    |                } else {
    |                    measure.getSegment(start, end, path, true)
    |                }
    |            }
    |        }
    |    }
    |}
    |"""
        .trimMargin()

internal val IconImports: List<String> =
    listOf(
        "androidx.compose.foundation.layout.Box",
        "androidx.compose.runtime.Composable",
        "androidx.compose.runtime.remember",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.draw.paint",
        "androidx.compose.ui.geometry.Offset",
        "androidx.compose.ui.geometry.Rect",
        "androidx.compose.ui.geometry.Size",
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.ColorFilter",
        "androidx.compose.ui.graphics.Paint",
        "androidx.compose.ui.graphics.Path",
        "androidx.compose.ui.graphics.PathMeasure",
        "androidx.compose.ui.graphics.drawscope.DrawScope",
        "androidx.compose.ui.graphics.drawscope.Stroke",
        "androidx.compose.ui.graphics.drawscope.withTransform",
        "androidx.compose.ui.graphics.painter.Painter",
        "androidx.compose.ui.graphics.vector.ImageVector",
        "androidx.compose.ui.graphics.vector.VectorGroup",
        "androidx.compose.ui.graphics.vector.VectorPath",
        "androidx.compose.ui.graphics.vector.toPath",
        "androidx.compose.ui.layout.ContentScale",
        "androidx.compose.ui.platform.LocalDensity",
        "androidx.compose.ui.unit.Density",
        "androidx.compose.ui.unit.Dp",
        "androidx.compose.ui.unit.LayoutDirection",
        "androidx.compose.ui.unit.isSpecified",
        "kotlin.math.abs",
    )
