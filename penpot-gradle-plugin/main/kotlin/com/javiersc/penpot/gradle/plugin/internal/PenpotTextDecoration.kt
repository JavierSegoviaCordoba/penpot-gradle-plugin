package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * The line of a struck or an underlined text. Penpot draws it itself, with a thickness and a place
 * that depend on the size of the text, and under the space that ends a line too. Each platform of
 * Compose has its own, thinner or at another height, so the [PenpotBaseText] draws the one of
 * Penpot.
 */
internal object PenpotTextDecoration {

    /** What the values of [arguments] import. */
    const val Import: String = "androidx.compose.ui.unit.sp"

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
}
