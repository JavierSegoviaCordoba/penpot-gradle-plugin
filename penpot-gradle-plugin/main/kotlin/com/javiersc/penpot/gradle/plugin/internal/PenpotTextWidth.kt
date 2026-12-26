package com.javiersc.penpot.gradle.plugin.internal

/**
 * The width of a text that is as wide as its letters in Penpot: they take whole units, and Penpot
 * leaves one more after them (`PARAGRAPH_SET_MARGIN_RIGHT` in its renderer). A text of Compose is
 * only as wide as its letters, so without that unit everything beside or around it, as the icon of
 * a centered button, is up to a unit and a half out of its place.
 */
internal object PenpotTextWidth {

    /** The name of the modifier in the code of the components. */
    const val Function: String = "designTextWidth"

    /** The name of the modifier in the code of the screens. */
    const val ScreensFunction: String = "penpotScreenTextWidth"

    /** The file of the modifier for the screens. */
    const val ScreensFile: String = "PenpotScreenTextWidth.kt"

    val Imports: List<String> =
        listOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.unit.dp",
            "kotlin.math.ceil",
        )

    /** The modifier named [function], for a text that takes the width of its letters. */
    fun modifier(function: String, visibility: String): String =
        """
        |/** Gives a text the width that it has in Penpot: its letters in whole dp, and one more. */
        |$visibility fun Modifier.$function(): Modifier = layout { measurable, constraints ->
        |    val text = measurable.measure(constraints)
        |    // Letters that end right after a whole dp, as the pixels of the screen fall, don't take another
        |    val width: Int = (ceil(text.width.toDp().value - 0.01f) + 1).dp.roundToPx()
        |    val isStretched: Boolean = constraints.minWidth >= text.width
        |    layout(
        |        width = if (isStretched) text.width else width.coerceAtMost(constraints.maxWidth),
        |        height = text.height,
        |    ) {
        |        text.placeRelative(0, 0)
        |    }
        |}
        |"""
            .trimMargin()

    /** The name of the modifier for the text in the center of a field. */
    const val CenterFunction: String = "designTextCenter"

    /** The modifier for a text as wide as its letters in the center of a wider field. */
    val Center: String =
        """
        |/** Centers the letters of a field as Penpot, which leaves up to a dp and a half after them. */
        |private fun Modifier.$CenterFunction(): Modifier = layout { measurable, constraints ->
        |    val text = measurable.measure(constraints)
        |    val letters: Float = measurable.maxIntrinsicWidth(text.height).toDp().value
        |    val rest: Float = ceil(letters - 0.01f) + 1 - letters
        |    layout(text.width, text.height) { text.placeRelative(-(rest.dp / 2).roundToPx(), 0) }
        |}
        |"""
            .trimMargin()

    /** The file of the modifier for the screens of [packageName]. */
    fun screensFile(packageName: String): String = buildString {
        appendLine("// Generated from the Penpot screens. Do not edit it.")
        appendLine()
        appendLine("package $packageName")
        appendLine()
        Imports.forEach { appendLine("import $it") }
        appendLine()
        append(modifier(ScreensFunction, "internal"))
    }
}
