package com.javiersc.penpot.gradle.plugin.internal

/**
 * The start of the file of the click effects: how long they take, their values and the modifiers
 * that the generated code calls. The [values] are the properties of `DesignClickValues`.
 */
internal fun clickEffectsApiCode(values: String): String =
    """
    |/** How long the effects of the clicks take, in milliseconds: they are never instantaneous. */
    |public object DesignClickMotion {
    |
    |    /** A hover, a focus or the shadow of a button that rises, to be seen. */
    |    public const val In: Int = 120
    |
    |    /** The same ones, to go away. */
    |    public const val Out: Int = 200
    |
    |    /** A press, from the pointer to all of the layer. */
    |    public const val Press: Int = 240
    |
    |    /** What a press covers with its whole color, of its radius: the rest fades. */
    |    internal const val PressSolid: Float = 0.5f
    |}
    |
    |/** The values of the effects of the clicks: the ones of the design, if it has their tokens. */
    |private object DesignClickValues {
    |$values
    |}
    |
    |/** The least contrast of a hovered layer with the same one without the hover. */
    |private const val HoverContrast: Float = 1.23f
    |
    |/** The least contrast of a text, also in a hovered and a pressed layer. */
    |private const val TextContrast: Float = 4.5f
    |
    |/** What the effects of a click cover. */
    |internal enum class DesignClickKind {
    |    /** The layer, with its corners. */
    |    Layer,
    |    /** A circle around a layer that is only an icon. */
    |    Circle,
    |    /** The layer and some space around it, with rounded corners, as it has no background. */
    |    Around,
    |}
    |
    |/**
    | * Makes a layer clickable with [click], a click that takes the effects as its indication. They
    | * and the area of the pointer can be larger than the layer, which keeps its place and its size.
    | * Without a click, which is null then, it has the effects of its [source], if there is one.
    | *
    | * @param enabled if a click does something: without it there are no effects, nor a hand pointer.
    | * @param content the color of its texts and icons, which is the one of the effects.
    | * @param container the color of its background.
    | * @param shape its corners, or the ones of the layers without a background if it is null.
    | * @param isRow it is as wide as its parent, so the effects are as high as the area, if it doesn't
    | *   have its tops.
    | * @param hasSides it has space of its own at the sides of its content.
    | * @param hasTops it has space of its own above and below its content.
    | * @param isListed it is a row between the lines of a list, which the effects keep off.
    | * @param rises it rises on a hover, with [designRise], instead of changing its color.
    | */
    |@Composable
    |internal fun designClick(
    |    enabled: Boolean,
    |    kind: DesignClickKind,
    |    content: Color,
    |    container: Color = Color.Transparent,
    |    shape: Shape? = null,
    |    isRow: Boolean = false,
    |    hasSides: Boolean = false,
    |    hasTops: Boolean = false,
    |    isListed: Boolean = false,
    |    rises: Boolean = false,
    |    source: InteractionSource? = null,
    |    click: (Indication) -> Modifier?,
    |): Modifier {
    |    val effects: DesignClickEffects =
    |        rememberDesignClickEffects(
    |            kind,
    |            content,
    |            container,
    |            shape,
    |            isRow,
    |            hasSides,
    |            hasTops,
    |            isListed,
    |            rises,
    |        )
    |    val clicked: Modifier? = click(effects)
    |    val modifier: Modifier =
    |        when {
    |            clicked != null && enabled ->
    |                Modifier.pointerHoverIcon(PointerIcon.Hand).then(clicked)
    |            clicked != null -> clicked
    |            source != null -> Modifier.indication(source, effects)
    |            else -> return Modifier
    |        }
    |    // The area of an icon can be over a neighbor, which would take its clicks
    |    val order: Modifier =
    |        if (kind == DesignClickKind.Circle) Modifier.zIndex(1f) else Modifier
    |    return order
    |        .then(DesignClickAreaElement(effects))
    |        .then(modifier)
    |        .then(DesignClickContentElement(effects))
    |}
    |
    |/** The effects of a click on a layer, which its indication draws. */
    |@Composable
    |internal fun rememberDesignClickEffects(
    |    kind: DesignClickKind,
    |    content: Color,
    |    container: Color = Color.Transparent,
    |    shape: Shape? = null,
    |    isRow: Boolean = false,
    |    hasSides: Boolean = false,
    |    hasTops: Boolean = false,
    |    isListed: Boolean = false,
    |    rises: Boolean = false,
    |): DesignClickEffects {
    |    val effects: DesignClickEffects = remember { DesignClickEffects() }
    |    effects.look =
    |        DesignClickLook(
    |            kind = kind,
    |            content = content,
    |            container = container,
    |            backdrop = DesignClickValues.backdrop,
    |            // Without corners of its own, what is around a layer has the ones of the effects
    |            shape =
    |                shape?.takeUnless { kind == DesignClickKind.Around && it == RectangleShape }
    |                    ?: RoundedCornerShape(DesignClickValues.radius),
    |            isRow = isRow,
    |            hasSides = hasSides,
    |            hasTops = hasTops,
    |            isListed = isListed,
    |            rises = rises,
    |            hover = DesignClickValues.hover,
    |            focus = DesignClickValues.focus,
    |            pressed = DesignClickValues.pressed,
    |            size = DesignClickValues.size,
    |            gap = DesignClickValues.gap,
    |            spaceX = DesignClickValues.spaceX,
    |            spaceY = DesignClickValues.spaceY,
    |        )
    |    return effects
    |}
    |
    |/**
    | * The space around a clicked layer for its area and its effects, up to its neighbors: two that
    | * are clicked share the gap between them. The effects of an icon end before the layer next to it
    | * that isn't clicked, as the number of a stepper, [nearStart] or as far as the other ones say.
    | */
    |internal fun Modifier.designClickSpace(
    |    start: Dp = Dp.Infinity,
    |    top: Dp = Dp.Infinity,
    |    end: Dp = Dp.Infinity,
    |    bottom: Dp = Dp.Infinity,
    |    nearStart: Dp = Dp.Infinity,
    |    nearTop: Dp = Dp.Infinity,
    |    nearEnd: Dp = Dp.Infinity,
    |    nearBottom: Dp = Dp.Infinity,
    |): Modifier =
    |    this then
    |        DesignClickSpaceElement(
    |            DesignClickSpace(start, top, end, bottom),
    |            DesignClickSpace(nearStart, nearTop, nearEnd, nearBottom),
    |        )
    |
    |/**
    | * A board with a background or a border, as a card or the pill of a stepper, with the corners of
    | * [shape]: the effects of the layers inside it that have no background keep a gap to its edges.
    | */
    |internal fun Modifier.designClickBounds(shape: Shape? = null): Modifier =
    |    this then DesignClickBoundsElement(shape)
    |
    |/**
    | * A layer that opens the menu of [field]: all of the field if it [isField], or one inside it, as
    | * its text.
    | */
    |internal fun Modifier.designClickField(field: DesignClickField, isField: Boolean): Modifier =
    |    this then DesignClickFieldElement(field, isField)
    |
    |/**
    | * A click on a field that goes to another screen, as a search: the field takes neither the
    | * click nor the focus.
    | */
    |internal fun Modifier.designClickOver(onClick: () -> Unit): Modifier =
    |    focusProperties { canFocus = false }
    |        .pointerInput(onClick) {
    |            awaitEachGesture {
    |                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
    |                waitForUpOrCancellation(pass = PointerEventPass.Initial)?.let {
    |                    it.consume()
    |                    onClick()
    |                }
    |            }
    |        }
    |
    |/**
    | * The shadow of a button that rises while it is hovered, and goes down with a press. It is under
    | * its background, so it goes before it in the modifiers.
    | */
    |@Composable
    |internal fun designRise(source: InteractionSource, enabled: Boolean, shape: Shape): Modifier {
    |    val shadows: List<Shadow> = DesignClickValues.raised
    |    val isHovered: Boolean by source.collectIsHoveredAsState()
    |    val isPressed: Boolean by source.collectIsPressedAsState()
    |    val isRaised: Boolean = enabled && isHovered && !isPressed
    |    val height =
    |        animateFloatAsState(
    |            targetValue = if (isRaised) 1f else 0f,
    |            animationSpec =
    |                tween(if (isRaised) DesignClickMotion.In else DesignClickMotion.Out),
    |        )
    |    val isDrawn: Boolean by remember(height) { derivedStateOf { height.value > 0f } }
    |    if (!isDrawn) return Modifier
    |    // Over the layers next to it. The first shadow is on top, so it is drawn last
    |    return shadows.asReversed().fold(Modifier.zIndex(1f)) { modifier, shadow ->
    |        modifier.dropShadow(shape) {
    |            radius = shadow.radius.toPx()
    |            spread = shadow.spread.toPx()
    |            offset = Offset(shadow.offset.x.toPx(), shadow.offset.y.toPx()) * height.value
    |            color = shadow.color
    |            alpha = shadow.alpha * height.value
    |        }
    |    }
    |}
    |
    |"""
        .trimMargin()
