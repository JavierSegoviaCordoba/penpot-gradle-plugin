package com.javiersc.penpot.gradle.plugin.internal

/** The node that draws the click effects over a layer, its corners and its presses. */
internal val PenpotClickEffectsDrawingCode: String =
    """
    |/** Draws the hover, the focus and the presses of [source], over the layer. */
    |private class DesignClickEffectsNode(
    |    private val source: InteractionSource,
    |    private val effects: DesignClickEffects,
    |) : Modifier.Node(), DrawModifierNode {
    |
    |    /** From 0 to 1, what is seen of the hover, and of the focus of the keyboard. */
    |    private val hover = Animatable(0f)
    |    private val focus = Animatable(0f)
    |    private val presses = mutableStateListOf<DesignClickPress>()
    |
    |    private var isHovered: Boolean = false
    |
    |    /** Tells the clicked layers around this one that the pointer is over it, or that it left. */
    |    private fun hovers(isOver: Boolean) {
    |        if (isOver == isHovered) return
    |        isHovered = isOver
    |        traverseAncestors(DesignClickKey) { node ->
    |            if (node is DesignClickAreaNode && node.effects !== effects) {
    |                node.effects.hoveredInside += if (isOver) 1 else -1
    |            }
    |            true
    |        }
    |    }
    |
    |    override fun onAttach() {
    |        coroutineScope.launch {
    |            snapshotFlow { effects.hoveredInside > 0 }
    |                .collect { isInside -> if (isHovered) show(hover, !isInside) }
    |        }
    |        coroutineScope.launch {
    |            var hovers = 0
    |            var isFocused = false
    |            source.interactions.collect { interaction ->
    |                when (interaction) {
    |                    is HoverInteraction.Enter -> {
    |                        hovers(++hovers > 0)
    |                        show(hover, isHovered && effects.hoveredInside == 0)
    |                    }
    |                    is HoverInteraction.Exit -> {
    |                        hovers(--hovers > 0)
    |                        show(hover, isHovered && effects.hoveredInside == 0)
    |                    }
    |                    is FocusInteraction.Focus -> {
    |                        isFocused = true
    |                        // A click gives it the focus too, maybe in a layer around this one
    |                        if (hovers > 0) effects.isPointed = true
    |                        show(focus, true)
    |                    }
    |                    is FocusInteraction.Unfocus -> {
    |                        isFocused = false
    |                        effects.isPointed = false
    |                        show(focus, false)
    |                    }
    |                    is PressInteraction.Press -> {
    |                        DesignClickAnchor.bounds = fieldBounds() ?: layerBounds()
    |                        val press = DesignClickPress(interaction)
    |                        presses += press
    |                        press.start(this)
    |                    }
    |                    is PressInteraction.Release -> {
    |                        end(interaction.press)
    |                        if (!isFocused) effects.isPointed = false
    |                    }
    |                    is PressInteraction.Cancel -> {
    |                        end(interaction.press)
    |                        if (!isFocused) effects.isPointed = false
    |                    }
    |                }
    |            }
    |        }
    |    }
    |
    |    /** The layer in the window, without the space that its click has around it. */
    |    private fun layerBounds(): Rect {
    |        val bounds: Rect = requireLayoutCoordinates().boundsInWindow()
    |        val area: Rect = effects.area
    |        return Rect(
    |            left = bounds.left + area.left,
    |            top = bounds.top + area.top,
    |            right = bounds.right - area.right,
    |            bottom = bounds.bottom - area.bottom,
    |        )
    |    }
    |
    |    private fun CoroutineScope.show(value: Animatable<Float, *>, isShown: Boolean) {
    |        // It stops the one before, from the value that it had
    |        launch {
    |            value.animateTo(
    |                targetValue = if (isShown) 1f else 0f,
    |                animationSpec =
    |                    tween(if (isShown) DesignClickMotion.In else DesignClickMotion.Out),
    |            )
    |        }
    |    }
    |
    |    private fun CoroutineScope.end(interaction: PressInteraction.Press) {
    |        val press: DesignClickPress =
    |            presses.firstOrNull { it.interaction == interaction } ?: return
    |        launch {
    |            press.end()
    |            presses -= press
    |        }
    |    }
    |
    |    override fun onDetach() {
    |        hovers(false)
    |        presses.clear()
    |    }
    |
    |    override fun ContentDrawScope.draw() {
    |        drawContent()
    |        val look: DesignClickLook = effects.look ?: return
    |        val hovered: Float = if (look.rises) 0f else hover.value
    |        val focused: Float = if (effects.isPointed) 0f else focus.value
    |        val pressed: Float = presses.maxOfOrNull { it.alpha } ?: 0f
    |        if (hovered == 0f && focused == 0f && pressed == 0f) return
    |        val tones: DesignClickTones = look.tones
    |        val area: Rect = effects.area
    |        val space: Rect = effects.effects
    |        val bounds: Rect =
    |            inside(
    |                Rect(
    |                    left = area.left - space.left,
    |                    top = area.top - space.top,
    |                    right = size.width - area.right + space.right,
    |                    bottom = size.height - area.bottom + space.bottom,
    |                ),
    |                look,
    |            )
    |        val shape: Shape = shape(look, bounds)
    |        val held: Float = if (look.rises) 0f else pressed * tones.hover
    |        val base: Float = maxOf(hovered * tones.hover, focused * tones.focus, held)
    |        translate(bounds.left, bounds.top) {
    |            val outline: Outline = shape.createOutline(bounds.size, layoutDirection, this)
    |            if (base > 0f) drawOutline(outline, tones.color, alpha = base)
    |            if (presses.isNotEmpty()) {
    |                // Over the hover, up to the opacity of a press
    |                val rest: Float = 1f - (1f - tones.pressed) / (1f - base)
    |                clipPath(Path().apply { addOutline(outline) }) {
    |                    presses.forEach { press(it, tones.color, rest, bounds) }
    |                }
    |            }
    |            if (focused > 0f) ring(shape, tones.color, focused, bounds.size)
    |        }
    |    }
    |
    |    /**
    |     * The effects of a layer without a background keep a gap to the edges of the window and of
    |     * the board with a background where it is, whose corners would cut them.
    |     */
    |    private fun DrawScope.inside(bounds: Rect, look: DesignClickLook): Rect {
    |        if (look.kind == DesignClickKind.Layer) return bounds
    |        val gap: Float = look.gap.toPx()
    |        val own: LayoutCoordinates = requireLayoutCoordinates()
    |        val container: LayoutCoordinates? = container()?.requireLayoutCoordinates()
    |        return listOfNotNull(own.findRootCoordinates(), container).fold(bounds) { rest, around ->
    |            val free: Rect = own.localBoundingBoxOf(around, clipBounds = false).deflate(gap)
    |            when {
    |                !free.contains(rest.center) -> rest
    |                look.kind == DesignClickKind.Circle -> {
    |                    val center: Offset = rest.center
    |                    val radius: Float =
    |                        minOf(
    |                            rest.width / 2f,
    |                            min(center.x - free.left, free.right - center.x),
    |                            min(center.y - free.top, free.bottom - center.y),
    |                        )
    |                    Rect(center, max(radius, gap * 2f))
    |                }
    |                else -> rest.intersect(free)
    |            }
    |        }
    |    }
    |
    |    private fun container(): DesignClickBoundsNode? =
    |        findNearestAncestor(DesignClickBoundsKey) as? DesignClickBoundsNode
    |
    |    /** The corners of the effects, which follow the ones of the board where they are near. */
    |    private fun DrawScope.shape(look: DesignClickLook, bounds: Rect): Shape {
    |        if (look.kind == DesignClickKind.Circle) return Circle
    |        val own: CornerBasedShape? = look.shape as? CornerBasedShape
    |        val container: DesignClickBoundsNode? = container()
    |        val around: CornerBasedShape? = container?.shape as? CornerBasedShape
    |        if (look.kind == DesignClickKind.Layer || own == null || around == null) return look.shape
    |        val coordinates: LayoutCoordinates = container.requireLayoutCoordinates()
    |        val board: Rect =
    |            requireLayoutCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
    |        fun radius(corner: CornerBasedShape.() -> Float, x: Float, y: Float, least: Float): Float {
    |            val outer: Float = around.corner()
    |            return if (x < outer && y < outer) max(least, outer - max(x, y)) else least
    |        }
    |        val left: Float = bounds.left - board.left
    |        val top: Float = bounds.top - board.top
    |        val right: Float = board.right - bounds.right
    |        val bottom: Float = board.bottom - bounds.bottom
    |        val density: Density = this
    |        val size: Size = bounds.size
    |        val outerSize: Size = board.size
    |        val isLeftToRight: Boolean = layoutDirection == LayoutDirection.Ltr
    |        fun CornerBasedShape.start(size: Size, isTop: Boolean, isLeft: Boolean): Float =
    |            when {
    |                isTop && isLeft == isLeftToRight -> topStart
    |                isTop -> topEnd
    |                isLeft == isLeftToRight -> bottomStart
    |                else -> bottomEnd
    |            }.toPx(size, density)
    |        fun corner(isTop: Boolean, isLeft: Boolean): CornerRadius =
    |            CornerRadius(
    |                radius(
    |                    corner = { start(outerSize, isTop, isLeft) },
    |                    x = if (isLeft) left else right,
    |                    y = if (isTop) top else bottom,
    |                    least = own.start(size, isTop, isLeft),
    |                )
    |            )
    |        return DesignClickCorners(
    |            topLeft = corner(isTop = true, isLeft = true),
    |            topRight = corner(isTop = true, isLeft = false),
    |            bottomRight = corner(isTop = false, isLeft = false),
    |            bottomLeft = corner(isTop = false, isLeft = true),
    |        )
    |    }
    |
    |    private fun DrawScope.press(press: DesignClickPress, color: Color, alpha: Float, bounds: Rect) {
    |        val center: Offset = press.interaction.pressPosition - bounds.topLeft
    |        val farthest: Float =
    |            maxOf(
    |                center.getDistance(),
    |                (center - Offset(bounds.width, 0f)).getDistance(),
    |                (center - Offset(0f, bounds.height)).getDistance(),
    |                (center - Offset(bounds.width, bounds.height)).getDistance(),
    |            )
    |        // It fades at its edge, which a wide layer would cut in straight lines, and ends out of it
    |        val radius: Float = farthest * press.radius / DesignClickMotion.PressSolid
    |        if (radius <= 0f) return
    |        drawRect(
    |            brush =
    |                Brush.radialGradient(
    |                    DesignClickMotion.PressSolid to color,
    |                    1f to color.copy(alpha = 0f),
    |                    center = center,
    |                    radius = radius,
    |                ),
    |            size = bounds.size,
    |            alpha = (alpha * press.alpha).coerceIn(0f, 1f),
    |        )
    |    }
    |
    |    /** The ring of the focus of the keyboard, inside the effects, so nothing cuts it. */
    |    private fun DrawScope.ring(shape: Shape, color: Color, alpha: Float, size: Size) {
    |        val width: Float = RingWidth.toPx()
    |        val inset: Float = RingInset.toPx() + width / 2f
    |        val inside = Size(size.width - inset * 2f, size.height - inset * 2f)
    |        if (inside.minDimension <= 0f) return
    |        translate(inset, inset) {
    |            val outline: Outline = shape.createOutline(inside, layoutDirection, this)
    |            drawOutline(outline, color, alpha, style = Stroke(width))
    |        }
    |    }
    |
    |    private companion object {
    |        val Circle: Shape = RoundedCornerShape(percent = 50)
    |        val RingWidth: Dp = 2.dp
    |        val RingInset: Dp = 2.dp
    |    }
    |}
    |
    |/** The corners of the effects of a layer inside a board with other ones. */
    |private class DesignClickCorners(
    |    private val topLeft: CornerRadius,
    |    private val topRight: CornerRadius,
    |    private val bottomRight: CornerRadius,
    |    private val bottomLeft: CornerRadius,
    |) : Shape {
    |    override fun createOutline(
    |        size: Size,
    |        layoutDirection: LayoutDirection,
    |        density: Density,
    |    ): Outline =
    |        Outline.Rounded(
    |            RoundRect(
    |                rect = Rect(Offset.Zero, size),
    |                topLeft = topLeft,
    |                topRight = topRight,
    |                bottomRight = bottomRight,
    |                bottomLeft = bottomLeft,
    |            )
    |        )
    |}
    |
    |/** A press, from the pointer to all of the layer, which goes away once it has been seen. */
    |private class DesignClickPress(val interaction: PressInteraction.Press) {
    |
    |    private val growth = Animatable(0f)
    |    private val presence = Animatable(0f)
    |    private var growing: Job? = null
    |
    |    val radius: Float
    |        get() = growth.value
    |
    |    val alpha: Float
    |        get() = presence.value
    |
    |    fun start(scope: CoroutineScope) {
    |        growing = scope.launch {
    |            launch { presence.animateTo(1f, tween(DesignClickMotion.In)) }
    |            growth.animateTo(1f, tween(DesignClickMotion.Press, easing = LinearOutSlowInEasing))
    |        }
    |    }
    |
    |    suspend fun end() {
    |        growing?.join()
    |        presence.animateTo(0f, tween(DesignClickMotion.Out))
    |    }
    |}
    |"""
        .trimMargin()
