package com.javiersc.penpot.gradle.plugin.internal

/** The modifier of a layer that the focus skips, as `@not-focusable` says. */
internal val NotFocusable: String =
    """
    |/** The focus of the keyboard skips it, which is still clicked, as `@not-focusable` says. */
    |private fun Modifier.notFocusable(): Modifier = focusProperties { canFocus = false }
    |"""
        .trimMargin()

internal val NotFocusableImports: List<String> =
    listOf("androidx.compose.ui.Modifier", "androidx.compose.ui.focus.focusProperties")

internal val StyledValueImports: List<String> =
    listOf(
        "androidx.compose.ui.text.AnnotatedString",
        "androidx.compose.ui.text.TextStyle",
        "androidx.compose.ui.text.buildAnnotatedString",
        "androidx.compose.ui.text.input.TransformedText",
        "androidx.compose.ui.text.input.VisualTransformation",
    )

/** The words of the value of a field in a style of their own, while it is edited. */
internal val StyledValue: String =
    """
    |/** The [words] of the text of a field that the design draws in another [style]. */
    |private data class StyledWords(val words: List<String>, val style: TextStyle) {
    |
    |    /** Where the words are in [text], as whole words. */
    |    fun rangesIn(text: String): List<IntRange> = words.filter(String::isNotEmpty).flatMap { word ->
    |        val ranges: MutableList<IntRange> = mutableListOf()
    |        var start: Int = text.indexOf(word)
    |        while (start >= 0) {
    |            val end: Int = start + word.length
    |            val follows: Boolean =
    |                start > 0 && text[start - 1].isLetterOrDigit() && word.first().isLetterOrDigit()
    |            val goesOn: Boolean =
    |                end < text.length && text[end].isLetterOrDigit() && word.last().isLetterOrDigit()
    |            if (!follows && !goesOn) ranges += start until end
    |            start = text.indexOf(word, startIndex = end)
    |        }
    |        ranges
    |    }
    |}
    |
    |/** The text of a field with its [parts] in their own style, which it keeps while it is edited. */
    |private data class StyledValue(
    |    val transformation: VisualTransformation,
    |    val parts: List<StyledWords>,
    |) : VisualTransformation {
    |
    |    override fun filter(text: AnnotatedString): TransformedText {
    |        val shown: TransformedText = transformation.filter(text)
    |        val styled: AnnotatedString = buildAnnotatedString {
    |            append(shown.text)
    |            for (part: StyledWords in parts) {
    |                for (range: IntRange in part.rangesIn(shown.text.text)) {
    |                    addStyle(part.style.toSpanStyle(), range.first, range.last + 1)
    |                }
    |            }
    |        }
    |        return TransformedText(styled, shown.offsetMapping)
    |    }
    |}
    |"""
        .trimMargin()

internal val PlaceholderDecorationImports: List<String> =
    listOf(
        "androidx.compose.foundation.layout.Box",
        "androidx.compose.foundation.text.BasicText",
        "androidx.compose.runtime.Composable",
        "androidx.compose.ui.Alignment",
        "androidx.compose.ui.text.TextStyle",
        "androidx.compose.ui.text.style.TextOverflow",
    )

internal val HazeBlurImports: List<String> =
    listOf(
        "androidx.compose.ui.draw.BlurredEdgeTreatment",
        "androidx.compose.ui.unit.dp",
        "dev.chrisbanes.haze.HazeInput",
        "dev.chrisbanes.haze.blur.HazeBlurStyle",
        "dev.chrisbanes.haze.blur.hazeBlur",
    )

/** The imports of the types of the parameters, by type name. */
internal val TypeImports: Map<String, String> =
    mapOf(
        "BorderStroke" to "androidx.compose.foundation.BorderStroke",
        "Brush" to "androidx.compose.ui.graphics.Brush",
        "Color" to "androidx.compose.ui.graphics.Color",
        "Dp" to "androidx.compose.ui.unit.Dp",
        "PaddingValues" to "androidx.compose.foundation.layout.PaddingValues",
        "ScrollState" to "androidx.compose.foundation.ScrollState",
        "RowScope" to "androidx.compose.foundation.layout.RowScope",
        "Shadow" to PenpotComponentImports.Shadow,
        "Shape" to "androidx.compose.ui.graphics.Shape",
        "KeyboardActions" to "androidx.compose.foundation.text.KeyboardActions",
        "KeyboardOptions" to "androidx.compose.foundation.text.KeyboardOptions",
        "MutableInteractionSource" to
            "androidx.compose.foundation.interaction.MutableInteractionSource",
        "VisualTransformation" to "androidx.compose.ui.text.input.VisualTransformation",
    )

/** The types of the icons and the images, for the callers of the components. */
internal val DrawingTypeImports: Map<String, String> =
    mapOf(
        "ImageVector" to "androidx.compose.ui.graphics.vector.ImageVector",
        "Painter" to "androidx.compose.ui.graphics.painter.Painter",
    )

/** The functions that draw the drop shadows of a component that takes them, by default. */
internal val DropShadowsFunctions: Set<String> = setOf("dropShadows", "outerDropShadows")

/** The most vivid color of the photo of a component marked with `@shadow-from-image`. */
internal val ImageColor: String = "imageColor"

/** The helper that draws the drop shadows of a photo in its color, with their opacity. */
internal val ShadowsInImageColor: String =
    """
    |/**
    | * The shadows in [color], the one of a photo, each one with its own opacity; as they are while
    | * [color] is transparent, as the photo's isn't read.
    | */
    |private fun List<Shadow>.inImageColor(color: Color): List<Shadow> =
    |    if (color == Color.Transparent) this
    |    else
    |        map { shadow ->
    |            if (shadow.brush != null) shadow
    |            else
    |                Shadow(
    |                    radius = shadow.radius,
    |                    color = color.copy(alpha = shadow.color.alpha),
    |                    spread = shadow.spread,
    |                    offset = shadow.offset,
    |                    alpha = shadow.alpha,
    |                    blendMode = shadow.blendMode,
    |                )
    |        }
    |"""
        .trimMargin()

/**
 * The helper that draws the gradient of a photo's glow in its color: each stop keeps its position,
 * its opacity and its tone, so the light and the dark ones stay light and dark.
 */
internal val StopsInImageColor: String =
    """
    |/**
    | * The stops of a gradient in the hue and the chroma of [color], the one of a photo, each one
    | * with its own position, opacity and tone; as they are while [color] is transparent, as the
    | * photo's isn't read.
    | */
    |private fun List<Pair<Float, Color>>.inImageColorTones(color: Color): List<Pair<Float, Color>> {
    |    if (color == Color.Transparent) return this
    |    val image: Hct = Hct.fromInt(color.toArgb())
    |    return map { (offset, stop) ->
    |        val tone: Double = Hct.fromInt(stop.toArgb()).tone
    |        offset to Color(image.withTone(tone).toInt()).copy(alpha = stop.alpha)
    |    }
    |}
    |"""
        .trimMargin()

internal val StopsInImageColorImports: List<String> =
    listOf(
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.toArgb",
        "com.materialkolor.hct.Hct",
    )

/** The import of the type of each style that a layer or a slot takes. */
internal val StyleImports: Map<String, String> =
    mapOf(
        "BorderStroke" to PenpotComponentImports.BorderStroke,
        "Color" to PenpotComponentImports.Color,
        "Dp" to PenpotComponentImports.DpType,
        "List<Shadow>" to PenpotComponentImports.Shadow,
        "PaddingValues" to PenpotComponentImports.PaddingValues,
        "Shape" to PenpotComponentImports.Shape,
        "TextStyle" to PenpotComponentImports.TextStyle,
    )
