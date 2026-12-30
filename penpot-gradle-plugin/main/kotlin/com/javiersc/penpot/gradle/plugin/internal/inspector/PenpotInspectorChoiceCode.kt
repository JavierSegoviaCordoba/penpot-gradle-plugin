package com.javiersc.penpot.gradle.plugin.internal.inspector

/** The choice of a component with the pointer. */
internal object PenpotInspectorChoiceCode {

    val Code: String =
        """
        |import androidx.compose.foundation.background
        |import androidx.compose.foundation.border
        |import androidx.compose.foundation.layout.Box
        |import androidx.compose.foundation.layout.fillMaxSize
        |import androidx.compose.foundation.layout.padding
        |import androidx.compose.foundation.layout.size
        |import androidx.compose.foundation.shape.RoundedCornerShape
        |import androidx.compose.foundation.text.BasicText
        |import androidx.compose.runtime.Composable
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.geometry.Offset
        |import androidx.compose.ui.geometry.Rect
        |import androidx.compose.ui.graphics.Shape
        |import androidx.compose.ui.input.pointer.PointerEvent
        |import androidx.compose.ui.input.pointer.PointerEventType
        |import androidx.compose.ui.input.pointer.PointerIcon
        |import androidx.compose.ui.input.pointer.pointerHoverIcon
        |import androidx.compose.ui.input.pointer.pointerInput
        |import androidx.compose.ui.layout.Placeable
        |import androidx.compose.ui.layout.layout
        |import androidx.compose.ui.platform.LocalDensity
        |import androidx.compose.ui.platform.LocalWindowInfo
        |import androidx.compose.ui.unit.Density
        |import androidx.compose.ui.unit.Dp
        |import androidx.compose.ui.unit.DpSize
        |import androidx.compose.ui.unit.IntOffset
        |import androidx.compose.ui.unit.IntSize
        |import androidx.compose.ui.unit.dp
        |import androidx.compose.ui.unit.toSize
        |import kotlin.math.roundToInt
        |
        |/** Over the whole window: the pointer chooses a component, and the app has none of its events. */
        |@Composable
        |internal fun PenpotInspectorChoice(inspector: PenpotInspectorState) {
        |    val chosen: PenpotInspectedNode? = inspector.chosen
        |    val pointed: PenpotInspectedNode? = inspector.pointed
        |    Box(
        |        Modifier.fillMaxSize().pointerHoverIcon(PointerIcon.Crosshair).pointerInput(inspector) {
        |            awaitPointerEventScope {
        |                while (true) {
        |                    val event: PointerEvent = awaitPointerEvent()
        |                    val position: Offset = event.changes.first().position
        |                    when (event.type) {
        |                        PointerEventType.Enter,
        |                        PointerEventType.Move -> inspector.point(position)
        |                        PointerEventType.Exit -> inspector.point(null)
        |                        PointerEventType.Release -> inspector.choose(position)
        |                    }
        |                    event.changes.forEach { it.consume() }
        |                }
        |            }
        |        }
        |    )
        |    if (chosen != null) PenpotInspectorHighlight(chosen)
        |    if (pointed != null && pointed !== chosen) PenpotInspectorHighlight(pointed)
        |    if (chosen != null) {
        |        PenpotInspectorMenu(
        |            inspector,
        |            Modifier.penpotInspectorPlace { window, size ->
        |                nextTo(chosen.bounds, window, size)
        |            },
        |        )
        |    }
        |}
        |
        |/** The box of the component of [node], with its name over it. */
        |@Composable
        |private fun PenpotInspectorHighlight(node: PenpotInspectedNode) {
        |    val component: PenpotInspectedComponent = node.piece as? PenpotInspectedComponent ?: return
        |    val window: IntSize = LocalWindowInfo.current.containerSize
        |    val density: Density = LocalDensity.current
        |    // Around the component, so its edges are seen, as far as the ones of the window
        |    val bounds: Rect =
        |        node.bounds
        |            .inflate(with(density) { 4.dp.toPx() })
        |            .intersect(Rect(Offset.Zero, window.toSize()))
        |    val shape: Shape = RoundedCornerShape(6.dp)
        |    val size: DpSize = with(density) { bounds.size.toDpSize() }
        |    Box(
        |        Modifier.penpotInspectorPlace { _, _ -> bounds.topLeft.rounded() }
        |            .size(size)
        |            .background(PenpotInspectorStyle.Highlight, shape)
        |            .border(2.dp, PenpotInspectorStyle.Accent, shape)
        |    )
        |    BasicText(
        |        text = component.name,
        |        modifier =
        |            Modifier.penpotInspectorPlace { _, tag ->
        |                    val top: Int = bounds.top.roundToInt() - tag.height
        |                    IntOffset(
        |                        x = bounds.left.roundToInt().inside(window.width - tag.width),
        |                        // Inside it if there is no room over it
        |                        y = if (top >= 0) top else bounds.top.roundToInt(),
        |                    )
        |                }
        |                .background(PenpotInspectorStyle.Accent, shape)
        |                .padding(horizontal = 8.dp, vertical = 3.dp),
        |        style = PenpotInspectorStyle.Strong,
        |        maxLines = 1,
        |    )
        |}
        |
        |/** Places what is after it where [place] says, with the sizes of the window and of itself. */
        |private fun Modifier.penpotInspectorPlace(
        |    place: Density.(window: IntSize, size: IntSize) -> IntOffset
        |): Modifier = layout { measurable, constraints ->
        |    val placeable: Placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        |    val window = IntSize(constraints.maxWidth, constraints.maxHeight)
        |    layout(window.width, window.height) {
        |        placeable.place(place(window, IntSize(placeable.width, placeable.height)))
        |    }
        |}
        |
        |/** From what is chosen to its card, with room for its name. */
        |private val Gap: Dp = 32.dp
        |
        |/**
        | * Where a card of [size] is seen whole without covering [bounds]: under it, over it or at a side,
        | * and in the corner of the window if it is too large for that. It is never at its edges.
        | */
        |private fun Density.nextTo(bounds: Rect, window: IntSize, size: IntSize): IntOffset {
        |    val gap: Int = Gap.roundToPx()
        |    val margin: Int = PenpotInspectorStyle.Margin.roundToPx()
        |    val left: Int = bounds.left.roundToInt()
        |    val top: Int = bounds.top.roundToInt()
        |    val right: Int = bounds.right.roundToInt()
        |    val bottom: Int = bounds.bottom.roundToInt()
        |    val lowest: Int = window.height - size.height - margin
        |    val x: Int = left.inside(window.width - size.width - margin, least = margin)
        |    val y: Int = top.inside(lowest, least = margin)
        |    return when {
        |        bottom + gap <= lowest -> IntOffset(x, bottom + gap)
        |        top - gap - size.height >= margin -> IntOffset(x, top - gap - size.height)
        |        left - gap - size.width >= margin -> IntOffset(left - gap - size.width, y)
        |        right + gap + size.width <= window.width - margin -> IntOffset(right + gap, y)
        |        else -> IntOffset(margin.inside(window.width - size.width), lowest.coerceAtLeast(0))
        |    }
        |}
        |
        |private fun Int.inside(most: Int, least: Int = 0): Int =
        |    coerceAtMost(most).coerceAtLeast(minOf(least, most.coerceAtLeast(0)))
        |
        |private fun Offset.rounded(): IntOffset = IntOffset(x.roundToInt(), y.roundToInt())
        |"""
            .trimMargin()
}
