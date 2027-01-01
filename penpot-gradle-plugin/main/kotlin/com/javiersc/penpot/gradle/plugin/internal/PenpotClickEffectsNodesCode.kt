package com.javiersc.penpot.gradle.plugin.internal

/** The looks of the click effects, and the nodes of the modifiers that draw them. */
internal val PenpotClickEffectsNodesCode: String =
    """
    |/** What the effects of a click look like. */
    |internal data class DesignClickLook(
    |    val kind: DesignClickKind,
    |    val content: Color,
    |    val container: Color,
    |    val backdrop: Color,
    |    val shape: Shape,
    |    val isRow: Boolean,
    |    val hasSides: Boolean,
    |    val hasTops: Boolean,
    |    val isListed: Boolean,
    |    val rises: Boolean,
    |    val hover: Float,
    |    val focus: Float,
    |    val pressed: Float,
    |    val size: Dp,
    |    val gap: Dp,
    |    val spaceX: Dp,
    |    val spaceY: Dp,
    |) {
    |
    |    /** They are only worked out for the layers that are hovered or clicked. */
    |    val tones: DesignClickTones by lazy(LazyThreadSafetyMode.NONE) { tones() }
    |
    |    /**
    |     * The effects have the color of the content, as strong as they have to be to see them. If they
    |     * would make its texts hard to read, or not be seen, they are black or white.
    |     */
    |    private fun tones(): DesignClickTones {
    |        val base: Color =
    |            when {
    |                container.isOpaque() -> container
    |                !backdrop.isOpaque() -> Color.Unspecified
    |                container == Color.Unspecified -> backdrop
    |                else -> container.compositeOver(backdrop)
    |            }
    |        val text: Color =
    |            when {
    |                content != Color.Unspecified -> content.copy(alpha = 1f)
    |                base != Color.Unspecified && base.luminance() < 0.18f -> Color.White
    |                else -> Color.Black
    |            }
    |        if (base == Color.Unspecified) return DesignClickTones(text, hover, focus, pressed)
    |        val readable: Float = min(TextContrast, contrast(text, base))
    |        fun seen(color: Color, alpha: Float): Float = contrast(color.over(base, alpha), base)
    |        fun read(color: Color, alpha: Float): Float =
    |            contrast(color.over(text, alpha), color.over(base, alpha))
    |        fun enough(color: Color): Float {
    |            var alpha: Float = hover
    |            while (seen(color, alpha) < HoverContrast && alpha < hover + 0.2f) alpha += 0.01f
    |            return alpha
    |        }
    |        val color: Color =
    |            listOf(text, Color.Black, Color.White).firstOrNull {
    |                val alpha: Float = enough(it)
    |                seen(it, alpha) >= HoverContrast && read(it, alpha) >= readable
    |            } ?: text
    |        val hovered: Float = enough(color)
    |        var press: Float = max(pressed, hovered + 0.06f)
    |        while (read(color, press) < readable && press > hovered + 0.02f) press -= 0.01f
    |        return DesignClickTones(color, hovered, max(focus, hovered), press)
    |    }
    |
    |    private fun Color.isOpaque(): Boolean = this != Color.Unspecified && alpha == 1f
    |
    |    private fun Color.over(other: Color, alpha: Float): Color =
    |        copy(alpha = alpha).compositeOver(other)
    |
    |    private fun contrast(first: Color, second: Color): Float {
    |        val one: Float = first.luminance() + 0.05f
    |        val other: Float = second.luminance() + 0.05f
    |        return max(one, other) / min(one, other)
    |    }
    |}
    |
    |/** The color of the effects, and how much of it each one has. */
    |internal class DesignClickTones(
    |    val color: Color,
    |    val hover: Float,
    |    val focus: Float,
    |    val pressed: Float,
    |)
    |
    |/** The layer that opens something, which a menu opens next to. */
    |internal object DesignClickAnchor {
    |    /** Where it is in the window, with its size, or null if nothing was clicked yet. */
    |    var bounds: Rect? = null
    |}
    |
    |private object DesignClickFieldKey
    |
    |/** A field that opens a menu next to all of it, whichever of its layers is clicked. */
    |@Stable
    |internal class DesignClickField {
    |
    |    var node: DesignClickFieldNode? = null
    |
    |    /** Says that the field is what opens the next menu: call it just before opening it. */
    |    fun opens() {
    |        node?.let { DesignClickAnchor.bounds = it.fieldBounds() ?: it.bounds() }
    |    }
    |}
    |
    |private data class DesignClickFieldElement(val field: DesignClickField, val isField: Boolean) :
    |    ModifierNodeElement<DesignClickFieldNode>() {
    |    override fun create(): DesignClickFieldNode = DesignClickFieldNode(field, isField)
    |
    |    override fun update(node: DesignClickFieldNode) {
    |        node.isField = isField
    |        if (node.field === field) return
    |        node.field.node = null
    |        node.field = field
    |        field.node = node
    |    }
    |}
    |
    |internal class DesignClickFieldNode(var field: DesignClickField, var isField: Boolean) :
    |    Modifier.Node(), TraversableNode {
    |
    |    override val traverseKey: Any = DesignClickFieldKey
    |
    |    override fun onAttach() {
    |        field.node = this
    |    }
    |
    |    override fun onDetach() {
    |        if (field.node === this) field.node = null
    |    }
    |
    |    fun bounds(): Rect = requireLayoutCoordinates().boundsInWindow()
    |}
    |
    |/** Where the field around this layer is in the window, or null if it isn't in one. */
    |private fun DelegatableNode.fieldBounds(): Rect? {
    |    var bounds: Rect? = null
    |    if (this is DesignClickFieldNode && isField) return bounds()
    |    traverseAncestors(DesignClickFieldKey) { node ->
    |        if (node is DesignClickFieldNode && node.isField) bounds = node.bounds()
    |        bounds == null
    |    }
    |    return bounds
    |}
    |
    |/** The effects of a click, and the place that they have around its layer. */
    |@Stable
    |internal class DesignClickEffects : IndicationNodeFactory {
    |
    |    var look: DesignClickLook? by mutableStateOf(null)
    |
    |    /** The constraints of the layer, which the click has between it and its parent. */
    |    var constraints: Constraints = Constraints()
    |
    |    var space: DesignClickSpaceNode? = null
    |
    |    /** The space of the area around the layer, in pixels. */
    |    var area: Rect = Rect.Zero
    |        private set
    |
    |    /** The space of the effects around the layer, in pixels. */
    |    var effects: Rect = Rect.Zero
    |        private set
    |
    |    /** How many clicked layers inside this one are hovered: only the inner one shows it. */
    |    var hoveredInside: Int by mutableStateOf(0)
    |
    |    /** The pointer is what has the focus here, not the keyboard. */
    |    var isPointed: Boolean by mutableStateOf(false)
    |
    |    override fun create(interactionSource: InteractionSource): DelegatableNode =
    |        DesignClickEffectsNode(interactionSource, this)
    |
    |    override fun equals(other: Any?): Boolean = this === other
    |
    |    override fun hashCode(): Int = HashCode
    |
    |    /** Finds the space around a layer of [size]. */
    |    fun place(size: IntSize, density: Density, direction: LayoutDirection): Unit = with(density) {
    |        val look: DesignClickLook = look ?: return
    |        val isLeftToRight: Boolean = direction == LayoutDirection.Ltr
    |        fun DesignClickSpace?.limits(): Rect {
    |            fun Dp?.limit(): Float = this?.toPx() ?: Float.MAX_VALUE
    |            return Rect(
    |                left = (if (isLeftToRight) this?.start else this?.end).limit(),
    |                top = this?.top.limit(),
    |                right = (if (isLeftToRight) this?.end else this?.start).limit(),
    |                bottom = this?.bottom.limit(),
    |            )
    |        }
    |        val limits: Rect = space?.space.limits()
    |        fun around(x: Float, y: Float): Rect =
    |            Rect(
    |                left = min(x, limits.left),
    |                top = min(y, limits.top),
    |                right = min(x, limits.right),
    |                bottom = min(y, limits.bottom),
    |            )
    |        val least: Float = look.size.toPx()
    |        val missingX: Float = max(0f, least - size.width) / 2f
    |        val missingY: Float = max(0f, least - size.height) / 2f
    |        when (look.kind) {
    |            DesignClickKind.Layer -> {
    |                effects = Rect.Zero
    |                area = around(missingX, missingY).whole()
    |            }
    |            DesignClickKind.Circle -> {
    |                // The area can be larger than the circle, which doesn't reach its neighbors
    |                val near: Rect = space?.near.limits()
    |                val longest: Float = max(size.width, size.height).toFloat()
    |                val free: Float =
    |                    min(
    |                        size.width + 2f * minOf(limits.left, limits.right, near.left, near.right),
    |                        size.height + 2f * minOf(limits.top, limits.bottom, near.top, near.bottom),
    |                    )
    |                val diameter: Float =
    |                    max(longest, min(free, least - 2f * look.gap.toPx()))
    |                val x: Float = (diameter - size.width) / 2f
    |                val y: Float = (diameter - size.height) / 2f
    |                effects = Rect(x, y, x, y)
    |                area = around(missingX, missingY).whole()
    |            }
    |            DesignClickKind.Around -> {
    |                val x: Float = if (look.hasSides) 0f else look.spaceX.toPx()
    |                val y: Float = if (look.hasTops) 0f else look.spaceY.toPx()
    |                effects =
    |                    when {
    |                        look.isListed -> around(x, -look.gap.toPx())
    |                        // A box of its own is all that the effects cover, whichever its height is
    |                        look.isRow && !look.hasTops -> around(x, max(y, missingY))
    |                        else -> around(x, y)
    |                    }
    |                area = around(max(x, missingX), max(y, missingY)).whole()
    |            }
    |        }
    |    }
    |
    |    private fun Rect.whole(): Rect =
    |        Rect(
    |            left = left.roundToInt().toFloat(),
    |            top = top.roundToInt().toFloat(),
    |            right = right.roundToInt().toFloat(),
    |            bottom = bottom.roundToInt().toFloat(),
    |        )
    |
    |    private companion object {
    |        const val HashCode: Int = 1
    |    }
    |}
    |
    |private object DesignClickKey
    |
    |/** What is free at each side of a layer. */
    |internal data class DesignClickSpace(
    |    val start: Dp,
    |    val top: Dp,
    |    val end: Dp,
    |    val bottom: Dp,
    |)
    |
    |private data class DesignClickSpaceElement(
    |    val space: DesignClickSpace,
    |    val near: DesignClickSpace,
    |) : ModifierNodeElement<DesignClickSpaceNode>() {
    |    override fun create(): DesignClickSpaceNode = DesignClickSpaceNode(space, near)
    |
    |    override fun update(node: DesignClickSpaceNode) {
    |        node.space = space
    |        node.near = near
    |    }
    |}
    |
    |internal class DesignClickSpaceNode(var space: DesignClickSpace, var near: DesignClickSpace) :
    |    Modifier.Node(), TraversableNode {
    |    override val traverseKey: Any = DesignClickKey
    |}
    |
    |private object DesignClickBoundsKey
    |
    |private data class DesignClickBoundsElement(val shape: Shape?) :
    |    ModifierNodeElement<DesignClickBoundsNode>() {
    |    override fun create(): DesignClickBoundsNode = DesignClickBoundsNode(shape)
    |
    |    override fun update(node: DesignClickBoundsNode) {
    |        node.shape = shape
    |    }
    |}
    |
    |private class DesignClickBoundsNode(var shape: Shape?) : Modifier.Node(), TraversableNode {
    |    override val traverseKey: Any = DesignClickBoundsKey
    |}
    |
    |private data class DesignClickAreaElement(val effects: DesignClickEffects) :
    |    ModifierNodeElement<DesignClickAreaNode>() {
    |    override fun create(): DesignClickAreaNode = DesignClickAreaNode(effects)
    |
    |    override fun update(node: DesignClickAreaNode) {
    |        node.effects = effects
    |    }
    |}
    |
    |/** The layer for its parent, whose click can be larger: see [DesignClickContentNode]. */
    |private class DesignClickAreaNode(var effects: DesignClickEffects) :
    |    Modifier.Node(), LayoutModifierNode, TraversableNode {
    |
    |    override val traverseKey: Any = DesignClickKey
    |
    |    override fun MeasureScope.measure(
    |        measurable: Measurable,
    |        constraints: Constraints,
    |    ): MeasureResult {
    |        effects.constraints = constraints
    |        effects.space = findNearestAncestor(DesignClickKey) as? DesignClickSpaceNode
    |        val placeable = measurable.measure(Constraints())
    |        val area: Rect = effects.area
    |        return layout(
    |            width = placeable.width - (area.left + area.right).roundToInt(),
    |            height = placeable.height - (area.top + area.bottom).roundToInt(),
    |        ) {
    |            placeable.place(-area.left.roundToInt(), -area.top.roundToInt())
    |        }
    |    }
    |
    |    override fun IntrinsicMeasureScope.minIntrinsicWidth(
    |        measurable: IntrinsicMeasurable,
    |        height: Int,
    |    ): Int = measurable.minIntrinsicWidth(height)
    |
    |    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
    |        measurable: IntrinsicMeasurable,
    |        height: Int,
    |    ): Int = measurable.maxIntrinsicWidth(height)
    |
    |    override fun IntrinsicMeasureScope.minIntrinsicHeight(
    |        measurable: IntrinsicMeasurable,
    |        width: Int,
    |    ): Int = measurable.minIntrinsicHeight(width)
    |
    |    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
    |        measurable: IntrinsicMeasurable,
    |        width: Int,
    |    ): Int = measurable.maxIntrinsicHeight(width)
    |}
    |
    |private data class DesignClickContentElement(val effects: DesignClickEffects) :
    |    ModifierNodeElement<DesignClickContentNode>() {
    |    override fun create(): DesignClickContentNode = DesignClickContentNode(effects)
    |
    |    override fun update(node: DesignClickContentNode) {
    |        node.effects = effects
    |    }
    |}
    |
    |/** The layer in the middle of its click, with the constraints that its parent gives it. */
    |private class DesignClickContentNode(var effects: DesignClickEffects) :
    |    Modifier.Node(), LayoutModifierNode, PointerInputModifierNode {
    |
    |    override fun MeasureScope.measure(
    |        measurable: Measurable,
    |        constraints: Constraints,
    |    ): MeasureResult {
    |        val placeable = measurable.measure(effects.constraints)
    |        effects.place(IntSize(placeable.width, placeable.height), this, layoutDirection)
    |        val area: Rect = effects.area
    |        return layout(
    |            width = placeable.width + (area.left + area.right).roundToInt(),
    |            height = placeable.height + (area.top + area.bottom).roundToInt(),
    |        ) {
    |            placeable.place(area.left.roundToInt(), area.top.roundToInt())
    |        }
    |    }
    |
    |    override fun IntrinsicMeasureScope.minIntrinsicWidth(
    |        measurable: IntrinsicMeasurable,
    |        height: Int,
    |    ): Int = measurable.minIntrinsicWidth(height)
    |
    |    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
    |        measurable: IntrinsicMeasurable,
    |        height: Int,
    |    ): Int = measurable.maxIntrinsicWidth(height)
    |
    |    override fun IntrinsicMeasureScope.minIntrinsicHeight(
    |        measurable: IntrinsicMeasurable,
    |        width: Int,
    |    ): Int = measurable.minIntrinsicHeight(width)
    |
    |    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
    |        measurable: IntrinsicMeasurable,
    |        width: Int,
    |    ): Int = measurable.maxIntrinsicHeight(width)
    |
    |    override fun onPointerEvent(
    |        pointerEvent: PointerEvent,
    |        pass: PointerEventPass,
    |        bounds: IntSize,
    |    ) {
    |        if (pass != PointerEventPass.Initial) return
    |        if (pointerEvent.changes.any { it.changedToDownIgnoreConsumed() }) {
    |            effects.isPointed = true
    |        }
    |    }
    |
    |    override fun onCancelPointerInput() = Unit
    |}
    |
    |"""
        .trimMargin()
