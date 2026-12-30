package com.javiersc.penpot.gradle.plugin.internal

/** The class [name], an arrangement that spreads the layers with a minimum gap between them. */
internal fun minimumGap(name: String): String =
    """
    |/** Spreads the layers as [arrangement], with [spacing] as the minimum gap, as Penpot. */
    |private data class $name(
    |    val arrangement: Arrangement.HorizontalOrVertical,
    |    override val spacing: Dp,
    |) : Arrangement.HorizontalOrVertical by arrangement
    |"""
        .trimMargin()

internal val MinimumGapClass: String = "MinimumGap"

internal val MinimumGapImports: List<String> =
    listOf(
        "androidx.compose.foundation.layout.Arrangement",
        "androidx.compose.ui.unit.Dp",
    )

/**
 * The row of layers with equal shares of its width. Penpot rounds each edge of the parts, and a
 * `Row` each size, so its last part would end some pixels before the edge.
 */
internal val EqualShares: String =
    """
    |/**
    | * A row whose layers share its width in equal parts, with [spacing] between them. Each edge
    | * is rounded to a pixel on its own, as Penpot does, so the parts can differ by a pixel and
    | * the last one ends at the edge of the row.
    | */
    |@Composable
    |private fun EqualSharesRow(
    |    spacing: Dp,
    |    modifier: Modifier = Modifier,
    |    verticalAlignment: Alignment.Vertical = Alignment.Top,
    |    content: @Composable () -> Unit,
    |) {
    |    Layout(
    |        content = content,
    |        modifier = modifier,
    |        measurePolicy = EqualSharesPolicy(spacing, verticalAlignment),
    |    )
    |}
    |
    |private data class EqualSharesPolicy(
    |    val spacing: Dp,
    |    val verticalAlignment: Alignment.Vertical,
    |) : MeasurePolicy {
    |
    |    override fun MeasureScope.measure(
    |        measurables: List<Measurable>,
    |        constraints: Constraints,
    |    ): MeasureResult {
    |        val gap: Float = spacing.toPx()
    |        // Without a width to share, each part is as wide as its widest layer
    |        val total: Int =
    |            if (constraints.hasBoundedWidth) constraints.maxWidth
    |            else contentWidth(measurables, gap) { it.maxIntrinsicWidth(constraints.maxHeight) }
    |        val placeables: List<Placeable> =
    |            measurables.mapIndexed { index, measurable ->
    |                val (start: Int, end: Int) = edges(index, measurables.size, total, gap)
    |                val width: Int = (end - start).coerceAtLeast(0)
    |                measurable.measure(
    |                    Constraints(
    |                        minWidth = width,
    |                        maxWidth = width,
    |                        maxHeight = constraints.maxHeight,
    |                    )
    |                )
    |            }
    |        val height: Int =
    |            (placeables.maxOfOrNull { it.height } ?: 0)
    |                .coerceIn(constraints.minHeight, constraints.maxHeight)
    |        return layout(total.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
    |            placeables.forEachIndexed { index, placeable ->
    |                val (start: Int, _) = edges(index, placeables.size, total, gap)
    |                placeable.placeRelative(start, verticalAlignment.align(placeable.height, height))
    |            }
    |        }
    |    }
    |
    |    override fun IntrinsicMeasureScope.minIntrinsicWidth(
    |        measurables: List<IntrinsicMeasurable>,
    |        height: Int,
    |    ): Int = contentWidth(measurables, spacing.toPx()) { it.minIntrinsicWidth(height) }
    |
    |    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
    |        measurables: List<IntrinsicMeasurable>,
    |        height: Int,
    |    ): Int = contentWidth(measurables, spacing.toPx()) { it.maxIntrinsicWidth(height) }
    |
    |    override fun IntrinsicMeasureScope.minIntrinsicHeight(
    |        measurables: List<IntrinsicMeasurable>,
    |        width: Int,
    |    ): Int = partsHeight(measurables, width) { part, size -> part.minIntrinsicHeight(size) }
    |
    |    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
    |        measurables: List<IntrinsicMeasurable>,
    |        width: Int,
    |    ): Int = partsHeight(measurables, width) { part, size -> part.maxIntrinsicHeight(size) }
    |
    |    /** The width of the row for the widest layer in each part: [of] gives each layer's. */
    |    private fun contentWidth(
    |        measurables: List<IntrinsicMeasurable>,
    |        gap: Float,
    |        of: (IntrinsicMeasurable) -> Int,
    |    ): Int =
    |        (measurables.maxOfOrNull(of) ?: 0) * measurables.size +
    |            (gap * (measurables.size - 1).coerceAtLeast(0)).roundToInt()
    |
    |    /** The height of the row for the tallest layer in a part of [width]: [of] gives each layer's. */
    |    private fun IntrinsicMeasureScope.partsHeight(
    |        measurables: List<IntrinsicMeasurable>,
    |        width: Int,
    |        of: (IntrinsicMeasurable, Int) -> Int,
    |    ): Int {
    |        val gap: Float = spacing.toPx()
    |        return measurables
    |            .mapIndexed { index, measurable ->
    |                val (start: Int, end: Int) = edges(index, measurables.size, width, gap)
    |                of(measurable, (end - start).coerceAtLeast(0))
    |            }
    |            .maxOrNull() ?: 0
    |    }
    |
    |    /** The edges of the part [index] of [count] in [total] pixels, each one rounded alone. */
    |    private fun edges(index: Int, count: Int, total: Int, gap: Float): Pair<Int, Int> {
    |        val step: Double = (total + gap.toDouble()) / count.coerceAtLeast(1)
    |        val start: Int = (index * step).roundToInt()
    |        val end: Int = ((index + 1) * step - gap).roundToInt()
    |        return start to end
    |    }
    |}
    |"""
        .trimMargin()

internal val EqualSharesClass: String = "EqualShares"

internal val EqualSharesImports: List<String> =
    listOf(
        "androidx.compose.runtime.Composable",
        "androidx.compose.ui.Alignment",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.layout.IntrinsicMeasurable",
        "androidx.compose.ui.layout.IntrinsicMeasureScope",
        "androidx.compose.ui.layout.Layout",
        "androidx.compose.ui.layout.Measurable",
        "androidx.compose.ui.layout.MeasurePolicy",
        "androidx.compose.ui.layout.MeasureResult",
        "androidx.compose.ui.layout.MeasureScope",
        "androidx.compose.ui.layout.Placeable",
        "androidx.compose.ui.unit.Constraints",
        "androidx.compose.ui.unit.Dp",
        "kotlin.math.roundToInt",
    )
