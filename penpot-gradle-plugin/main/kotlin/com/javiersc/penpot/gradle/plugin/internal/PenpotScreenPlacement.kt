package com.javiersc.penpot.gradle.plugin.internal

/** The parameter of `PenpotScreensNavigation` with the actions of [function]. */
/** The minimum and maximum sizes of a layer along an axis, as their tokens. */
internal class ScreenLimits(val function: String, val min: String?, val max: String?) {
    /** The modifier of the sizes, as `widthIn(min = SampleTheme.size.column)`. */
    val call: String
        get() {
            val bounds: List<String> =
                listOfNotNull(min?.let { "min = $it" }, max?.let { "max = $it" })
            return "$function(${bounds.joinToString()})"
        }
}

internal enum class ScreenParent(
    /** It lays its layers out in a row, its main axis is horizontal. */
    val isRow: Boolean = false,
    /** It lays its layers out in a column, its main axis is vertical. */
    val isColumn: Boolean = false,
    /** It wraps its layers in more lines when they don't fit, as a `FlowRow`. */
    val wraps: Boolean = false,
) {
    Column(isColumn = true),
    Row(isRow = true),
    FlowColumn(isColumn = true, wraps = true),
    FlowRow(isRow = true, wraps = true),
    /** A box of the bars pinned over a screen, which places each layer by its constraints. */
    Box,
}
