package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The look of the inspector, which is apart from the one of any design on purpose. */
internal object PenpotInspectorStyleCode {

    val Code: String =
        """
        |import androidx.compose.foundation.Canvas
        |import androidx.compose.foundation.background
        |import androidx.compose.foundation.border
        |import androidx.compose.foundation.clickable
        |import androidx.compose.foundation.interaction.MutableInteractionSource
        |import androidx.compose.foundation.interaction.collectIsHoveredAsState
        |import androidx.compose.foundation.layout.Arrangement
        |import androidx.compose.foundation.layout.Row
        |import androidx.compose.foundation.layout.padding
        |import androidx.compose.foundation.layout.size
        |import androidx.compose.foundation.shape.RoundedCornerShape
        |import androidx.compose.foundation.text.BasicText
        |import androidx.compose.runtime.Composable
        |import androidx.compose.runtime.getValue
        |import androidx.compose.runtime.remember
        |import androidx.compose.ui.Alignment
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.draw.alpha
        |import androidx.compose.ui.draw.clip
        |import androidx.compose.ui.draw.drawBehind
        |import androidx.compose.ui.draw.dropShadow
        |import androidx.compose.ui.geometry.Offset
        |import androidx.compose.ui.graphics.Color
        |import androidx.compose.ui.graphics.Shape
        |import androidx.compose.ui.graphics.StrokeCap
        |import androidx.compose.ui.graphics.drawscope.DrawScope
        |import androidx.compose.ui.graphics.shadow.Shadow
        |import androidx.compose.ui.input.pointer.PointerIcon
        |import androidx.compose.ui.input.pointer.pointerHoverIcon
        |import androidx.compose.ui.semantics.Role
        |import androidx.compose.ui.text.TextStyle
        |import androidx.compose.ui.text.font.FontWeight
        |import androidx.compose.ui.unit.Dp
        |import androidx.compose.ui.unit.DpOffset
        |import androidx.compose.ui.unit.dp
        |import androidx.compose.ui.unit.sp
        |
        |/**
        | * The look of the inspector, the same in every app, and not the one of its theme: nobody takes it
        | * for a part of the app.
        | */
        |internal object PenpotInspectorStyle {
        |    val Accent: Color = Color(0xFFFF8A00)
        |    val OnAccent: Color = Color(0xFF1D1200)
        |    val AccentHover: Color = Color(0xFFFFA133)
        |    val Surface: Color = Color(0xFFFFFFFF)
        |    val SurfaceHover: Color = Color(0xFFFFF4E6)
        |    val Stripe: Color = Color(0xFFFFEFDC)
        |    val Field: Color = Color(0xFFF4F7F8)
        |    val Line: Color = Color(0xFFCFD9DF)
        |    val Scrim: Color = Color(0x88000000)
        |
        |    /** What is over the component that is pointed or chosen. */
        |    val Highlight: Color = Color(0x22FF8A00)
        |
        |    val Body: TextStyle = TextStyle(color = Color(0xFF1D2A33), fontSize = 14.sp)
        |    val Title: TextStyle = Body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
        |    val Strong: TextStyle =
        |        Body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp)
        |    val Label: TextStyle =
        |        Body.copy(color = Color(0xFF5B6E7A), fontSize = 11.sp, letterSpacing = 1.3.sp)
        |
        |    val CardShape: Shape = RoundedCornerShape(14.dp)
        |    val ButtonShape: Shape = RoundedCornerShape(8.dp)
        |
        |    /** From the inspector to the edges of the window. */
        |    val Margin: Dp = 20.dp
        |}
        |
        |/** The stripes of a building site, white and orange, in [shape], with its border and shadow. */
        |internal fun Modifier.penpotInspectorStripes(shape: Shape): Modifier =
        |    dropShadow(
        |            shape,
        |            Shadow(
        |                radius = 24.dp,
        |                color = Color.Black,
        |                offset = DpOffset(0.dp, 8.dp),
        |                alpha = 0.25f,
        |            ),
        |        )
        |        .clip(shape)
        |        .drawBehind {
        |            drawRect(PenpotInspectorStyle.Surface)
        |            // Each one is at 45 degrees, so it goes as far to the side as down
        |            val step: Float = StripeStep.toPx()
        |            var start: Float = -size.height
        |            while (start < size.width + step) {
        |                drawLine(
        |                    color = PenpotInspectorStyle.Stripe,
        |                    start = Offset(start, 0f),
        |                    end = Offset(start + size.height, size.height),
        |                    strokeWidth = StripeWidth.toPx(),
        |                    cap = StrokeCap.Square,
        |                )
        |                start += step
        |            }
        |        }
        |        .border(2.dp, PenpotInspectorStyle.Accent, shape)
        |
        |private val StripeWidth: Dp = 12.dp
        |
        |/** Two stripes, one of each color, along the edge of what has them. */
        |private val StripeStep: Dp = 34.dp
        |
        |/** A button of the inspector, [isMain] if it is the one that is used the most. */
        |@Composable
        |internal fun PenpotInspectorButton(
        |    text: String,
        |    onClick: () -> Unit,
        |    modifier: Modifier = Modifier,
        |    isMain: Boolean = false,
        |    isLink: Boolean = false,
        |    enabled: Boolean = true,
        |) {
        |    val source: MutableInteractionSource = remember { MutableInteractionSource() }
        |    val isHovered: Boolean by source.collectIsHoveredAsState()
        |    val shape: Shape = PenpotInspectorStyle.ButtonShape
        |    val color: Color =
        |        with(PenpotInspectorStyle) {
        |            if (isMain) if (isHovered) AccentHover else Accent
        |            else if (isHovered) SurfaceHover else Surface
        |        }
        |    val border: Color = if (isMain) color else PenpotInspectorStyle.Line
        |    Row(
        |        modifier =
        |            modifier
        |                .alpha(if (enabled) 1f else 0.5f)
        |                .clip(shape)
        |                .background(color)
        |                .border(1.dp, border, shape)
        |                .penpotInspectorClick(source, enabled, onClick)
        |                .padding(horizontal = 10.dp, vertical = 7.dp),
        |        horizontalArrangement = Arrangement.spacedBy(6.dp),
        |        verticalAlignment = Alignment.CenterVertically,
        |    ) {
        |        BasicText(text, style = PenpotInspectorStyle.Strong)
        |        if (isLink) PenpotInspectorIcon { drawArrow() }
        |    }
        |}
        |
        |internal fun Modifier.penpotInspectorClick(
        |    source: MutableInteractionSource,
        |    enabled: Boolean = true,
        |    onClick: () -> Unit,
        |): Modifier =
        |    clickable(
        |            interactionSource = source,
        |            indication = null,
        |            enabled = enabled,
        |            role = Role.Button,
        |            onClick = onClick,
        |        )
        |        .pointerHoverIcon(PointerIcon.Hand)
        |
        |/** A drawing of 8 × 8: not every font has the arrows and the crosses. */
        |@Composable
        |internal fun PenpotInspectorIcon(draw: DrawScope.() -> Unit) {
        |    Canvas(modifier = Modifier.size(8.dp), onDraw = draw)
        |}
        |
        |/** The arrow of what opens out of the app. */
        |private fun DrawScope.drawArrow() {
        |    drawLine(Offset(0f, 1f), Offset(1f, 0f))
        |    drawLine(Offset(0.25f, 0f), Offset(1f, 0f))
        |    drawLine(Offset(1f, 0f), Offset(1f, 0.75f))
        |}
        |
        |internal fun DrawScope.drawCross() {
        |    drawLine(Offset(0f, 0f), Offset(1f, 1f))
        |    drawLine(Offset(0f, 1f), Offset(1f, 0f))
        |}
        |
        |/** A line between two points, from 0 to 1 in each side. */
        |private fun DrawScope.drawLine(from: Offset, to: Offset) {
        |    drawLine(
        |        color = PenpotInspectorStyle.OnAccent,
        |        start = Offset(from.x * size.width, from.y * size.height),
        |        end = Offset(to.x * size.width, to.y * size.height),
        |        strokeWidth = 1.5.dp.toPx(),
        |        cap = StrokeCap.Round,
        |    )
        |}
        |"""
            .trimMargin()
}
