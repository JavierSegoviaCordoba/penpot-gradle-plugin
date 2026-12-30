package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.roundToLong

/**
 * Where the letters of a text rest. Penpot gives the box of each line a height in whole units, as
 * 14 for a line of 14.4, but it places the letters with the exact height, and then in a whole unit.
 * Compose has a single line height for both, and rests the letters in a pixel of the screen, so
 * they are up to a unit above or below the ones of the design, depending on their style.
 */
internal object PenpotTextBaseline {

    /** The name of the modifier in the code of the components. */
    const val Function: String = "designBaseline"

    /** The name of the modifier in the code of the screens. */
    const val ScreensFunction: String = "penpotScreenBaseline"

    /** The file of the modifier for the screens. */
    const val ScreensFile: String = "PenpotScreenBaseline.kt"

    val Imports: List<String> =
        listOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.layout.AlignmentLine",
            "androidx.compose.ui.layout.FirstBaseline",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.unit.TextUnit",
            "androidx.compose.ui.unit.dp",
            "androidx.compose.ui.unit.sp",
            "kotlin.math.floor",
            "kotlin.math.roundToInt",
        )

    /**
     * The names and the values of the arguments of the modifier for a text of the [typography]
     * token: its size, its exact line and the height of its font, or only what its line gets by
     * being rounded, as `-0.4f`, if the project doesn't have the font.
     */
    fun arguments(
        themes: PenpotThemes,
        fonts: PenpotFonts,
        typography: String?,
    ): List<Pair<String, PenpotCode>> {
        val line: PenpotTextLine? = typography?.let(themes::textLine)
        val font: PenpotFontHeight? = line?.family?.let(fonts::height)
        if (line != null && font != null) {
            return listOf(
                "size" to PenpotCode("${line.size.short()}.sp", SpImport),
                "line" to PenpotCode("${line.height.short()}.sp", SpImport),
                "ascent" to PenpotCode("${font.ascent.short()}f"),
                "descent" to PenpotCode("${font.descent.short()}f"),
            )
        }
        val rounding: Double = typography?.let(themes::lineRounding) ?: 0.0
        return listOf("rounding" to PenpotCode(if (rounding == 0.0) "0f" else "${rounding}f"))
    }

    private val SpImport: Set<String> = setOf("androidx.compose.ui.unit.sp")

    /** Without the noise of the products, as `16.799999999999997`, nor a zero decimal. */
    private fun Double.short(): String =
        ((this * 10_000).roundToLong() / 10_000.0).toString().removeSuffix(".0")

    /** The modifier named [function]. */
    fun modifier(function: String, visibility: String): String =
        """
        |/**
        | * Rests the letters in the dp where Penpot does. Both paint them in a whole unit, a dp there
        | * and a pixel here, that depends on the [size], the [line] and what the font has over and
        | * under the baseline, its [ascent] and its [descent]. What a text says of its baseline can
        | * be a pixel away from it: Compose rounds the height of the font, and Penpot doesn't, so only
        | * here the letters take a share of what that takes away. In a box taller than its text, as a
        | * field where it [isCentered], the baseline is from the start of the text.
        | */
        |$visibility fun Modifier.$function(size: TextUnit, line: TextUnit, ascent: Float, descent: Float, isCentered: Boolean = false): Modifier =
        |    layout { measurable, constraints ->
        |        val text = measurable.measure(constraints)
        |        val top: Int = if (isCentered) (text.height - measurable.minIntrinsicHeight(text.width)).coerceAtLeast(0) / 2 else 0
        |        // The middle of the box in the design, whose lines are of whole units
        |        val lines: Int = (measurable.minIntrinsicHeight(text.width) / line.toPx()).roundToInt().coerceAtLeast(1)
        |        val middle: Int = if (isCentered && top > 0) ((text.height - lines * line.value.roundToInt().sp.toPx()) / 2).roundToInt() else top
        |        val hasBaseline: Boolean = text[FirstBaseline] != AlignmentLine.Unspecified
        |        val said: Int = if (hasBaseline) text[FirstBaseline] - top else 0
        |        fun rest(size: Float, line: Float, share: Int): Int {
        |            val height: Float = (ascent + descent) * size
        |            val extra: Float = (height - height.roundToInt()).coerceAtLeast(0f) / 2
        |            val baseline: Float = ascent * size + (line - height) / 2
        |            return floor(baseline + extra * share + 0.5f).toInt()
        |        }
        |        val lineHeight: Float = line.value.roundToInt().sp.toPx()
        |        val isKnown: Boolean = rest(size.toPx(), lineHeight, share = -1) == said
        |        val painted: Int = if (isKnown) rest(size.toPx(), lineHeight, share = 1) else said
        |        val offset: Int =
        |            if (!hasBaseline) 0
        |            else rest(size.toDp().value, line.toDp().value, share = 0).dp.roundToPx() - painted
        |        layout(width = text.width, height = text.height) { text.placeRelative(0, offset + middle - top) }
        |    }
        |
        |/** Rests the letters in a whole dp, as in Penpot; [rounding] is what the line height, in whole units, has over the exact one. */
        |$visibility fun Modifier.$function(rounding: Float, isCentered: Boolean = false): Modifier = layout { measurable, constraints ->
        |    val text = measurable.measure(constraints)
        |    val top: Int = if (isCentered) (text.height - measurable.minIntrinsicHeight(text.width)).coerceAtLeast(0) / 2 else 0
        |    val hasBaseline: Boolean = text[FirstBaseline] != AlignmentLine.Unspecified
        |    val baseline: Int = if (hasBaseline) text[FirstBaseline] - top else 0
        |    val offset: Int =
        |        if (!hasBaseline) 0
        |        else (baseline.toDp() - rounding.sp.toDp() / 2).value.roundToInt().dp.roundToPx() - baseline
        |    layout(width = text.width, height = text.height) { text.placeRelative(0, offset) }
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
