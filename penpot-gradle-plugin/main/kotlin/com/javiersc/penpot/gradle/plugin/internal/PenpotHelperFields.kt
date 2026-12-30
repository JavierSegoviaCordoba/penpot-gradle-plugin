package com.javiersc.penpot.gradle.plugin.internal

/**
 * The class [name], a Penpot gradient, whose ends are fractions of the size of the layer. SVG draws
 * a linear one in those fractions, so its lines are perpendicular to it there, not in pixels: the
 * shader goes to the point whose projection in pixels is the projection in fractions.
 */
internal fun fractionGradient(name: String): String =
    """
    |/** A Penpot gradient: [start] and [end] are fractions of the size, as SVG draws it in the bounds of a layer. */
    |private data class $name(
    |    val start: Offset,
    |    val end: Offset,
    |    val stops: List<Pair<Float, Color>>,
    |    val radial: Boolean = false,
    |) : ShaderBrush() {
    |    override fun createShader(size: Size): Shader {
    |        val colors: List<Color> = stops.map { it.second }
    |        val colorStops: List<Float> = stops.map { it.first }
    |        val from = Offset(start.x * size.width, start.y * size.height)
    |        val direction: Offset = end - start
    |        if (radial) {
    |            val radius: Float = Offset(direction.x * size.width, direction.y * size.height).getDistance()
    |            return RadialGradientShader(center = from, radius = radius, colors = colors, colorStops = colorStops)
    |        }
    |        val length: Float = direction.x * direction.x + direction.y * direction.y
    |        if (length == 0f || size.minDimension == 0f) {
    |            return LinearGradientShader(from = from, to = from + Offset(1f, 0f), colors = colors, colorStops = colorStops)
    |        }
    |        val normal = Offset(direction.x / size.width, direction.y / size.height) / length
    |        val to: Offset = from + normal / (normal.x * normal.x + normal.y * normal.y)
    |        return LinearGradientShader(from = from, to = to, colors = colors, colorStops = colorStops)
    |    }
    |}
    |"""
        .trimMargin()

internal val FractionGradientImports: List<String> =
    listOf(
        "androidx.compose.ui.geometry.Offset",
        "androidx.compose.ui.geometry.Size",
        "androidx.compose.ui.graphics.Color",
        "androidx.compose.ui.graphics.LinearGradientShader",
        "androidx.compose.ui.graphics.RadialGradientShader",
        "androidx.compose.ui.graphics.Shader",
        "androidx.compose.ui.graphics.ShaderBrush",
    )

/** The placeholder of a text field, shown while its value is empty. */
internal fun placeholderDecoration(prefix: String): String =
    """
    |/**
    | * Shows [placeholder] in [style] while [value] is empty, as the empty field of the design: on one
    | * line, with an ellipsis if it doesn't fit, or on all the ones it needs without [singleLine].
    | */
    |private fun placeholderDecoration(
    |    value: String,
    |    placeholder: String?,
    |    style: TextStyle,
    |    singleLine: Boolean,
    |    contentAlignment: Alignment,
    |): @Composable (innerTextField: @Composable () -> Unit) -> Unit = { innerTextField ->
    |    Box(contentAlignment = contentAlignment) {
    |        if (value.isEmpty() && placeholder != null) {
    |            ${PenpotBaseText.function(prefix)}(
    |                text = placeholder,
    |                style = style,
    |                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
    |            )
    |        }
    |        innerTextField()
    |    }
    |}
    |"""
        .trimMargin()

/** The `FocusRequester` of the field of a component, for the clicks on its box. */
internal val FieldFocus: String = "fieldFocus"

/** The box of a field, whose padding is clicked as its text. */
internal val FieldArea: String =
    """
    |/** A click on the box of a field, out of its text, gives it the [focus]. */
    |private fun Modifier.fieldArea(focus: FocusRequester, enabled: Boolean): Modifier =
    |    if (!enabled) this
    |    else
    |        pointerHoverIcon(PointerIcon.Text).pointerInput(focus) {
    |            detectTapGestures { focus.requestFocus() }
    |        }
    |"""
        .trimMargin()

internal val FieldAreaImports: List<String> =
    listOf(
        "androidx.compose.foundation.gestures.detectTapGestures",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.focus.FocusRequester",
        "androidx.compose.ui.input.pointer.PointerIcon",
        "androidx.compose.ui.input.pointer.pointerHoverIcon",
        "androidx.compose.ui.input.pointer.pointerInput",
    )

/** The text of a field that is larger than it, as the number of a stepper in its box. */
internal val AlignedDecoration: String =
    """
    |/**
    | * The text at [alignment] in its field, which is larger, so a click around it reaches it, with
    | * the space [sides] at its sides, as with a large font.
    | */
    |private fun alignedDecoration(
    |    alignment: Alignment,
    |    sides: Dp,
    |): @Composable (innerTextField: @Composable () -> Unit) -> Unit = { innerTextField ->
    |    Box(modifier = Modifier.padding(horizontal = sides), contentAlignment = alignment) {
    |        innerTextField()
    |    }
    |}
    |"""
        .trimMargin()

internal val AlignedDecorationImports: List<String> =
    listOf(
        "androidx.compose.foundation.layout.Box",
        "androidx.compose.foundation.layout.padding",
        "androidx.compose.runtime.Composable",
        "androidx.compose.ui.Alignment",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.unit.Dp",
    )
