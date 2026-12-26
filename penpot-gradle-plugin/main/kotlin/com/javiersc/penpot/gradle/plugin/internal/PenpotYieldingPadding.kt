package com.javiersc.penpot.gradle.plugin.internal

/**
 * The padding of a board that centers a text as wide as its letters, as a button or an option of a
 * switch. In Penpot such a text is never cut: if it doesn't fit between the paddings, it goes over
 * them. Compose gives it only the space between them, and cuts it even if there is room at its
 * sides. So the padding of the sides gives way before the text does.
 */
internal object PenpotYieldingPadding {

    /** The name of the modifier in the code of the components. */
    const val Function: String = "designPadding"

    val Imports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.PaddingValues",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.constrainHeight",
            "androidx.compose.ui.unit.constrainWidth",
            "androidx.compose.ui.unit.offset",
        )

    /** The modifier. */
    val Helper: String =
        """
        |/** A [padding] whose sides give way when the content doesn't fit between them, so its text isn't cut while there is room for it. */
        |private fun Modifier.$Function(padding: PaddingValues): Modifier = layout { measurable, constraints ->
        |    val left: Int = padding.calculateLeftPadding(layoutDirection).roundToPx()
        |    val sides: Int = left + padding.calculateRightPadding(layoutDirection).roundToPx()
        |    val top: Int = padding.calculateTopPadding().roundToPx()
        |    val vertical: Int = top + padding.calculateBottomPadding().roundToPx()
        |    val missing: Int =
        |        if (!constraints.hasBoundedWidth) 0
        |        else
        |            (measurable.maxIntrinsicWidth(Constraints.Infinity) + sides - constraints.maxWidth)
        |                .coerceIn(0, sides)
        |    val content = measurable.measure(constraints.offset(missing - sides, -vertical))
        |    layout(
        |        width = constraints.constrainWidth(content.width + sides - missing),
        |        height = constraints.constrainHeight(content.height + vertical),
        |    ) {
        |        content.place(if (sides == 0) 0 else left - missing * left / sides, top)
        |    }
        |}
        |"""
            .trimMargin()
}
