package com.javiersc.penpot.gradle.plugin.internal

/** The cells that hug their text have the same size while the cursor is hidden. */
internal val KeepSize: String =
    """
    |/** Has the size that it had before while [isKept], as a cell whose cursor is hidden. */
    |@Composable
    |private fun Modifier.keepSize(isKept: Boolean): Modifier {
    |    val last: Array<IntSize> = remember { arrayOf(IntSize.Zero) }
    |    return layout { measurable, constraints ->
    |        val size: IntSize = last[0]
    |        val placeable: Placeable =
    |            measurable.measure(
    |                if (!isKept) constraints
    |                else constraints.constrain(Constraints.fixed(size.width, size.height))
    |            )
    |        if (!isKept) last[0] = IntSize(placeable.width, placeable.height)
    |        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    |    }
    |}
    |"""
        .trimMargin()

internal val KeepSizeImports: List<String> =
    listOf(
        "androidx.compose.ui.layout.Placeable",
        "androidx.compose.ui.layout.layout",
        "androidx.compose.ui.unit.Constraints",
        "androidx.compose.ui.unit.IntSize",
        "androidx.compose.ui.unit.constrain",
    )

/** The scroll of a row of items that don't fit: the one of Compose, only when it is needed. */
internal val ScrollIfWider: String =
    """
    |/**
    | * Scrolls the items of a row that don't fit in its width, up to the [edges] of its board. If they
    | * fit it is as without it: it doesn't take the drags, nor cuts what an item shows out of the row,
    | * as a shadow or a badge. In a parent that scrolls too, which has no width, they always fit.
    | */
    |@Composable
    |private fun Modifier.scrollIfWider(
    |    state: ScrollState,
    |    edges: PaddingValues = PaddingValues(0.dp),
    |): Modifier {
    |    val isWider: Boolean by
    |        remember(state) { derivedStateOf { state.maxValue in 1 until Int.MAX_VALUE } }
    |    val direction: LayoutDirection = LocalLayoutDirection.current
    |    // The scroll cuts at its sides, so they are out of the row, and its padding makes up for it
    |    val start: Dp = if (isWider) edges.calculateStartPadding(direction) else 30.dp
    |    val end: Dp = if (isWider) edges.calculateEndPadding(direction) else 30.dp
    |    return layout { measurable, constraints ->
    |            val sides: Int = start.roundToPx() + end.roundToPx()
    |            val placeable: Placeable =
    |                measurable.measure(
    |                    Constraints.fitPrioritizingHeight(
    |                        minWidth = constraints.minWidth + sides,
    |                        maxWidth =
    |                            if (constraints.hasBoundedWidth) constraints.maxWidth + sides
    |                            else Constraints.Infinity - 1,
    |                        minHeight = constraints.minHeight,
    |                        maxHeight = constraints.maxHeight,
    |                    )
    |                )
    |            layout(placeable.width - sides, placeable.height) {
    |                placeable.placeRelative(-start.roundToPx(), 0)
    |            }
    |        }
    |        .horizontalScroll(state = state, enabled = isWider)
    |        .padding(start = start, end = end)
    |}
    |"""
        .trimMargin()

internal val ScrollIfWiderImports: List<String> =
    listOf(
        "androidx.compose.foundation.horizontalScroll",
        "androidx.compose.foundation.layout.PaddingValues",
        "androidx.compose.foundation.layout.calculateEndPadding",
        "androidx.compose.foundation.layout.calculateStartPadding",
        "androidx.compose.foundation.layout.padding",
        "androidx.compose.runtime.derivedStateOf",
        "androidx.compose.runtime.getValue",
        "androidx.compose.runtime.remember",
        "androidx.compose.ui.layout.Placeable",
        "androidx.compose.ui.layout.layout",
        "androidx.compose.ui.platform.LocalLayoutDirection",
        "androidx.compose.ui.unit.Constraints",
        "androidx.compose.ui.unit.Dp",
        "androidx.compose.ui.unit.LayoutDirection",
        "androidx.compose.ui.unit.dp",
    )
