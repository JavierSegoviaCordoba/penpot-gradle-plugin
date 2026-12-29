package com.javiersc.penpot.gradle.plugin.internal

/**
 * The fill of the root [shape], which is [color] but under the pointer if the component has a
 * `hover` variant with another one. Nothing else of that drawing is generated, so another change in
 * it is a violation.
 */
internal fun PenpotVariantWriter.hoverColor(shape: PenpotShape, color: String): String {
    val state: PenpotDrawnStates.State = hoverState ?: return color
    if (shape !== variant.root) return color
    val others: List<String> =
        state.changes(
            message = null,
            isOverCopy = false,
            isSameCopy = { _, _ -> false },
            lifts = true,
        )
    if (others.isNotEmpty()) {
        problem(
            PenpotComponentRule.Variants,
            "the variant ${state.label} changes ${others.joinToString()}: under the pointer only " +
                "the fill of its board changes",
        )
    }
    val token: String = state.drawn.tokens["fill"] ?: return color
    if (token == state.default.tokens["fill"]) return color
    val source: String = "clickSource".takeIf { it in clickSources } ?: return color
    val hovered: String =
        tokenReference(state.drawn, token, PenpotTokenKind.Color, "fill") ?: return color
    writing.imports += HoverImports
    writing.helpers += HoverColor
    return "hoverColor($source, $color, $hovered)"
}

private val HoverImports: List<String> =
    listOf(
        "androidx.compose.animation.animateColorAsState",
        "androidx.compose.foundation.interaction.InteractionSource",
        "androidx.compose.foundation.interaction.collectIsHoveredAsState",
        "androidx.compose.runtime.Composable",
        "androidx.compose.runtime.getValue",
        "androidx.compose.ui.graphics.Color",
    )

private val HoverColor: String =
    """
    |/** [color], or [hovered] while the pointer is over what [source] tells of. */
    |@Composable
    |private fun hoverColor(source: InteractionSource, color: Color, hovered: Color): Color {
    |    val isHovered: Boolean by source.collectIsHoveredAsState()
    |    val shown: Color by animateColorAsState(if (isHovered) hovered else color)
    |    return shown
    |}
    """
        .trimMargin()
