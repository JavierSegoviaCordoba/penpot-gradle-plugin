package com.javiersc.penpot.gradle.plugin.internal

/** The code of a field that changes with its states: its focus and its error. */
internal object PenpotFieldStates {

    /** The parameter with the message of the error. */
    const val Error: String = "error"

    /** The interactions of the field, its caller's or its own. */
    const val Source: String = "fieldSource"

    const val IsFocused: String = "isFocused"

    const val AnimatedColor: String = "animatedColor"
    const val AnimatedBorder: String = "animatedBorder"
    const val FieldError: String = "fieldError"

    val FocusImports: List<String> =
        listOf(
            "androidx.compose.foundation.interaction.collectIsFocusedAsState",
            "androidx.compose.runtime.getValue",
        )

    val ColorImports: List<String> =
        listOf(
            "androidx.compose.animation.animateColorAsState",
            "androidx.compose.animation.core.tween",
            "androidx.compose.runtime.getValue",
            "androidx.compose.ui.graphics.Color",
        )

    val BorderImports: List<String> =
        ColorImports +
            listOf(
                "androidx.compose.animation.core.animateDpAsState",
                "androidx.compose.foundation.BorderStroke",
                "androidx.compose.ui.graphics.SolidColor",
                "androidx.compose.ui.unit.Dp",
                "androidx.compose.ui.unit.dp",
            )

    val ErrorImports: List<String> =
        listOf(
            "androidx.compose.ui.semantics.error",
            "androidx.compose.ui.semantics.semantics",
        )

    /** The color of a layer, which goes to the one of the next state in [duration] milliseconds. */
    fun color(duration: String): String =
        """
        |/** [color], which changes with the state of the field, from the one that it had to the new one. */
        |@Composable
        |private fun $AnimatedColor(color: Color): Color {
        |    val animated: Color by animateColorAsState(color, tween(durationMillis = $duration))
        |    return animated
        |}
        |"""
            .trimMargin()

    /** The same for a border: it is only drawn, so the layers don't move while it is wider. */
    fun border(duration: String): String =
        """
        |/**
        | * [border], which changes with the state of the field, from the one that it had to the new one. It is
        | * only drawn, so a wider one doesn't move the text nor makes the field higher.
        | */
        |@Composable
        |private fun $AnimatedBorder(border: BorderStroke?): BorderStroke? {
        |    val solid: Color? = (border?.brush as? SolidColor)?.value
        |    val width: Dp by
        |        animateDpAsState(border?.width ?: 0.dp, tween(durationMillis = $duration))
        |    val color: Color by
        |        animateColorAsState(solid ?: Color.Transparent, tween(durationMillis = $duration))
        |    return when {
        |        border != null && solid == null -> border
        |        width > 0.dp -> BorderStroke(width, color)
        |        else -> null
        |    }
        |}
        |"""
            .trimMargin()

    const val AnimatedMessage: String = "AnimatedMessage"

    val MessageImports: List<String> =
        listOf(
            "androidx.compose.animation.AnimatedContent",
            "androidx.compose.animation.SizeTransform",
            "androidx.compose.animation.core.tween",
            "androidx.compose.animation.fadeIn",
            "androidx.compose.animation.fadeOut",
            "androidx.compose.animation.togetherWith",
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.layout.Spacer",
            "androidx.compose.foundation.layout.padding",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.dp",
        )

    /**
     * The text of a field that its error shows or changes: it takes its space and it is seen little
     * by little in [duration] milliseconds, so what is under the field doesn't jump.
     */
    fun message(duration: String): String =
        """
        |/**
        | * The [message] of a field, or none if it is null, at [gap] from the layer before it. It grows
        | * and fades in, and goes the same way, or at once if the system has no animations.
        | */
        |@Composable
        |private fun $AnimatedMessage(
        |    message: String?,
        |    modifier: Modifier = Modifier,
        |    gap: Dp = 0.dp,
        |    content: @Composable (String) -> Unit,
        |) {
        |    val millis: Int = $duration
        |    AnimatedContent(
        |        targetState = message,
        |        modifier = modifier,
        |        transitionSpec = {
        |            fadeIn(tween(millis)) togetherWith
        |                fadeOut(tween(millis)) using
        |                SizeTransform { _, _ -> tween(millis) }
        |        },
        |    ) { shown ->
        |        if (shown == null) Spacer(modifier)
        |        else Box(modifier = Modifier.padding(top = gap)) { content(shown) }
        |    }
        |}
        |"""
            .trimMargin()

    /** The field says its error to the ones who don't see it. */
    val ErrorSemantics: String =
        """
        |/** The field has the error [message], which a screen reader says, or none if it is null. */
        |private fun Modifier.$FieldError(message: String?): Modifier = semantics {
        |    if (message != null) error(message)
        |}
        |"""
            .trimMargin()
}
