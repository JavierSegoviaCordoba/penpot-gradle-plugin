package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * The line of a struck or an underlined text. Penpot draws it itself, with a thickness and a place
 * that depend on the size of the text, and under the space that ends a line too. Each platform of
 * Compose has its own, thinner or at another height, so the generated code draws the one of Penpot.
 */
internal object PenpotTextDecoration {

    /** The name of the text in the code of the components. */
    const val Function: String = "DesignLinedText"

    /** The name of the text in the code of the screens. */
    const val ScreensFunction: String = "PenpotScreenLinedText"

    /** The file of the text for the screens. */
    const val ScreensFile: String = "PenpotScreenLinedText.kt"

    val Imports: List<String> =
        listOf(
            "androidx.compose.foundation.text.BasicText",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.mutableStateOf",
            "androidx.compose.runtime.remember",
            "androidx.compose.runtime.setValue",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.text.TextLayoutResult",
            "androidx.compose.ui.text.TextStyle",
            "androidx.compose.ui.text.style.TextDecoration",
            "androidx.compose.ui.text.style.TextOverflow",
            "androidx.compose.ui.unit.TextUnit",
            "androidx.compose.ui.unit.sp",
            "kotlin.math.round",
        )

    /**
     * The names and the values of the arguments that a text of the [typography] token has for its
     * line: its thickness and how far its middle is from the baseline, down. Null without a line,
     * with one that isn't the same in every theme, or if the project doesn't have the font.
     */
    fun arguments(
        themes: PenpotThemes,
        fonts: PenpotFonts,
        typography: String?,
    ): List<Pair<String, String>>? {
        val decoration: String =
            typography?.let(themes::textDecorations)?.singleOrNull() ?: return null
        val text: PenpotTextLine = themes.textLine(typography) ?: return null
        val font: PenpotFontLine = fonts.line(text.family) ?: return null
        val position: Double =
            when (decoration) {
                "line-through" -> -font.strikeout * text.size
                "underline" -> text.size / 9
                else -> return null
            }
        val scaled: Double = font.thickness * text.size * text.size.pow(0.4) / 3
        val thickness: Double = max(scaled, max(font.letters * text.size * 0.06, 1.0))
        return listOf(
            "lineThickness" to "${thickness.short()}.sp",
            "linePosition" to
                position.short().let { if (it.startsWith("-")) "($it).sp" else "$it.sp" },
        )
    }

    private fun Double.short(): String =
        ((this * 1_000).roundToLong() / 1_000.0).toString().removeSuffix(".0")

    /** The text named [function]. */
    fun text(function: String, visibility: String): String =
        """
        |/**
        | * A text with the line that strikes it out or underlines it as Penpot draws it: with a
        | * thickness of [lineThickness], and its middle at [linePosition] from the baseline, down.
        | */
        |@Composable
        |$visibility fun $function(
        |    text: String,
        |    style: TextStyle,
        |    lineThickness: TextUnit,
        |    linePosition: TextUnit,
        |    modifier: Modifier = Modifier,
        |    maxLines: Int = Int.MAX_VALUE,
        |    overflow: TextOverflow = TextOverflow.Clip,
        |) {
        |    var drawn: TextLayoutResult? by remember { mutableStateOf(null) }
        |    BasicText(
        |        text = text,
        |        style = style.copy(textDecoration = TextDecoration.None),
        |        maxLines = maxLines,
        |        overflow = overflow,
        |        onTextLayout = { drawn = it },
        |        modifier =
        |            modifier.drawWithContent {
        |                drawContent()
        |                val lines: TextLayoutResult = drawn ?: return@drawWithContent
        |                repeat(lines.lineCount) { line ->
        |                    val last: Int = lines.getLineEnd(line, visibleEnd = lines.isLineEllipsized(line)) - 1
        |                    if (last < lines.getLineStart(line)) return@repeat
        |                    val left: Float = lines.getLineLeft(line)
        |                    // The space where a line breaks has its piece of line too
        |                    val end: Float =
        |                        if (lines.isLineEllipsized(line)) lines.getLineRight(line)
        |                        else maxOf(lines.getLineRight(line), lines.getBoundingBox(last).right)
        |                    // The letters rest in a whole pixel, and the line goes with them
        |                    val middle: Float = round(lines.getLineBaseline(line)) + linePosition.toPx()
        |                    drawRect(
        |                        color = style.color,
        |                        topLeft = Offset(left, middle - lineThickness.toPx() / 2),
        |                        size = Size(end - left, lineThickness.toPx()),
        |                    )
        |                }
        |            },
        |    )
        |}
        |"""
            .trimMargin()

    /** The file of the text for the screens of [packageName]. */
    fun screensFile(packageName: String): String = buildString {
        appendLine("// Generated from the Penpot screens. Do not edit it.")
        appendLine()
        appendLine("package $packageName")
        appendLine()
        Imports.forEach { appendLine("import $it") }
        appendLine()
        append(text(ScreensFunction, "internal"))
    }
}
