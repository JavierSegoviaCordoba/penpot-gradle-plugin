package com.javiersc.penpot.gradle.plugin.internal

/**
 * The effects of the clicks of the generated components: the hover, the focus, the press and the
 * area that is clicked. Their file is shared by all the components, and its values are tokens of
 * the design, or the ones here without them.
 */
internal object PenpotClickEffects {

    /** The optional tokens of the effects, and their values in a design without them. */
    enum class Token(val token: String, val type: String, val value: String) {
        Hover("opacity.hover", "Float", "0.12f"),
        Focus("opacity.focus", "Float", "0.12f"),
        Pressed("opacity.pressed", "Float", "0.2f"),
        Radius("radius.click", "Dp", "12.dp"),
        SpaceX("space.click.x", "Dp", "12.dp"),
        SpaceY("space.click.y", "Dp", "8.dp"),
        Gap("space.click.gap", "Dp", "4.dp"),
        Size("size.click", "Dp", "48.dp"),
        Backdrop("color.surface", "Color", "Color.Unspecified"),
        Raised(
            "shadow.raised",
            "List<Shadow>",
            "listOf(Shadow(radius = 12.dp, color = Color.Black, offset = DpOffset(0.dp, 4.dp), " +
                "alpha = 0.2f))",
        ),
    }

    /** What the effects of a click cover, as the `DesignClickKind` of the generated code. */
    enum class Kind {
        /** The layer, with its corners, as a button or a card. */
        Layer,
        /** A circle around a layer that is only an icon. */
        Circle,
        /** The layer and some space around it, as a link or a row without a background. */
        Around,
    }

    /** What a clicked layer without a background says of the space around its content. */
    data class Look(
        val kind: Kind,
        /** It has space of its own at both sides of its content, so the effects end with it. */
        val hasSides: Boolean = false,
        /** It has space of its own above and below its content. */
        val hasTops: Boolean = false,
        /** It is a row between the lines of a list, which the effects don't touch. */
        val isListed: Boolean = false,
    ) {
        /** The arguments of its click, as `hasSides`. */
        val flags: List<String>
            get() =
                listOfNotNull(
                    "hasSides".takeIf { hasSides },
                    "hasTops".takeIf { hasTops },
                    "isListed".takeIf { isListed },
                )
    }

    /** If a layer in the [screens] has a click of its own, `@clickable` in its name or a link. */
    fun isInScreens(screens: String): Boolean =
        PenpotMarks.mark(PenpotMarks.Clickable, value = null) in screens ||
            "\"interactions\"" in screens

    /** The name of the function that makes a layer clickable, for the theme [prefix]. */
    fun click(prefix: String): String = "${prefix.decapitalized()}Click"

    /** The name of the modifier of a field whose click goes to another screen. */
    fun over(prefix: String): String = "${prefix.decapitalized()}ClickOver"

    /** The name of the function of the shadow of a button that rises. */
    fun rise(prefix: String): String = "${prefix.decapitalized()}Rise"

    /** The name of the modifier of a board with a background, which the effects inside keep off. */
    fun bounds(prefix: String): String = "${prefix.decapitalized()}ClickBounds"

    /** The name of the modifier of a copy with neighbors that are clicked too. */
    fun space(prefix: String): String = "${prefix.decapitalized()}ClickSpace"

    fun kind(prefix: String, kind: Kind): String = "${prefix}ClickKind.${kind.name}"

    /** A layer that is clicked, whose [kind] and size say the space that it needs around. */
    class Clicked(val kind: Kind, val width: Double, val height: Double) {

        private val missingX: Double = maxOf(0.0, Size - width) / 2

        private val missingY: Double = maxOf(0.0, Size - height) / 2

        val x: Double = if (kind == Kind.Around) maxOf(SpaceX, missingX) else missingX

        val y: Double = if (kind == Kind.Around) maxOf(SpaceY, missingY) else missingY

        /** What the circle of an icon takes at each side of it. */
        val circleX: Double = maxOf(0.0, Size - 2 * Gap - width) / 2

        val circleY: Double = maxOf(0.0, Size - 2 * Gap - height) / 2
    }

    /** A distance of the design, and the [code] that reads its token, or null if it is 0. */
    class Distance(val value: Double, val code: () -> String?) {

        operator fun plus(other: Distance): Distance =
            Distance(value + other.value) {
                listOfNotNull(code(), other.code()).joinToString(" + ").ifEmpty { null }
            }
    }

    /** The layer next to a clicked one, if it [hasClicks] too, and its [margin] at that side. */
    class Neighbor(val hasClicks: Boolean, val margin: Distance)

    /** Where a clicked layer is: the gaps to its neighbors, and the edges of its board. */
    class Place(
        val isVertical: Boolean,
        val before: Neighbor?,
        val after: Neighbor?,
        /** The gap to its neighbors, or null if the board spreads them. */
        val gap: Distance?,
        /** The gap between the lines of a board that wraps, or null with one line. */
        val lines: Distance?,
        /** The top, right, bottom and left padding of a board with a background, or null. */
        val padding: List<Distance>?,
        /** The top, right, bottom and left margin of the clicked layer, which is room too. */
        val margin: List<Distance>,
    )

    /**
     * The arguments of the modifier [space] of a [clicked] layer at [place], for the sides without
     * room for its area and its effects: two that are clicked share the gap between them.
     */
    fun spaces(clicked: Clicked, place: Place): List<Pair<String, String>> {
        fun Distance.limit(needed: Double, isShared: Boolean): String? {
            if ((if (isShared) value / 2 else value) >= needed) return null
            val code: String = code() ?: return "0.dp"
            return if (!isShared) code else if (" + " in code) "($code) / 2" else "$code / 2"
        }
        fun neighbor(neighbor: Neighbor, side: Int, needed: Double): String? =
            when {
                // The area can be over a layer that isn't clicked, but not the effects of a link
                !neighbor.hasClicks && clicked.kind != Kind.Around -> null
                else ->
                    place.gap
                        ?.plus(place.margin[side])
                        ?.plus(neighbor.margin)
                        ?.limit(needed, isShared = neighbor.hasClicks)
            }
        // The circle of an icon doesn't cover the layer next to it, which isn't clicked
        fun near(neighbor: Neighbor?, side: Int, needed: Double): String? =
            neighbor
                ?.takeIf { clicked.kind == Kind.Circle && !it.hasClicks }
                ?.let { place.gap?.plus(place.margin[side])?.plus(it.margin) }
                ?.limit(needed, isShared = false)
        val along: Double = if (place.isVertical) clicked.y else clicked.x
        val across: Double = if (place.isVertical) clicked.x else clicked.y
        fun edge(side: Int, needed: Double): String? =
            place.padding?.get(side)?.plus(place.margin[side])?.limit(needed, isShared = false)
        fun line(side: Int): String? =
            place.lines?.limit(across, isShared = true) ?: edge(side, across)
        val (first: Int, last: Int) = if (place.isVertical) 0 to 2 else 3 to 1
        val before: String? = place.before?.let { neighbor(it, first, along) }
        val after: String? = place.after?.let { neighbor(it, last, along) }
        val sides: Map<Int, String?> =
            mapOf(
                first to if (place.before == null) edge(first, along) else before,
                last to if (place.after == null) edge(last, along) else after,
                (if (place.isVertical) 3 else 0) to line(if (place.isVertical) 3 else 0),
                (if (place.isVertical) 1 else 2) to line(if (place.isVertical) 1 else 2),
            )
        val circle: Double = if (place.isVertical) clicked.circleY else clicked.circleX
        val near: Map<Int, String?> =
            mapOf(
                first to near(place.before, first, circle),
                last to near(place.after, last, circle),
            )
        val names: List<Pair<String, Int>> =
            listOf("start" to 3, "top" to 0, "end" to 1, "bottom" to 2)
        return names.mapNotNull { (name, side) -> sides[side]?.let { name to it } } +
            names.mapNotNull { (name, side) ->
                near[side]?.let { "near${name.replaceFirstChar(Char::uppercaseChar)}" to it }
            }
    }

    /** The defaults of [Token.Size], [Token.SpaceX] and [Token.SpaceY]. */
    private const val Size: Double = 48.0
    private const val SpaceX: Double = 12.0
    private const val SpaceY: Double = 8.0
    private const val Gap: Double = 4.0

    /** The file of the effects, whose names start with [prefix], with the values of [tokens]. */
    fun file(prefix: String, packageName: String, tokens: (Token) -> String?): PenpotGeneratedFile {
        val values: String =
            Token.entries.joinToString("\n") { token ->
                "\n    val ${token.name.decapitalized()}: ${token.type}\n" +
                    "        @Composable get() = ${tokens(token) ?: token.value}"
            }
        val code: String =
            Code.replace("//VALUES", values)
                .replace("DesignClick", "${prefix}Click")
                .replace("designClick", "${prefix.decapitalized()}Click")
                .replace("designClickBounds", bounds(prefix))
                .replace("designRise", "${prefix.decapitalized()}Rise")
        val content: String = buildString {
            appendLine(
                "// Generated by the Penpot Gradle plugin for the clicks of the Penpot components. " +
                    "Do not edit it."
            )
            appendLine()
            if (packageName.isNotBlank()) {
                appendLine("package $packageName")
                appendLine()
            }
            Imports.forEach { appendLine("import $it") }
            appendLine()
            append(code)
        }
        return PenpotGeneratedFile("${prefix}ClickEffects.kt", content)
    }

    private fun String.decapitalized(): String = replaceFirstChar(Char::lowercaseChar)

    private val Imports: List<String> =
        listOf(
            "androidx.compose.animation.core.Animatable",
            "androidx.compose.animation.core.LinearOutSlowInEasing",
            "androidx.compose.animation.core.animateFloatAsState",
            "androidx.compose.animation.core.tween",
            "androidx.compose.foundation.Indication",
            "androidx.compose.foundation.IndicationNodeFactory",
            "androidx.compose.foundation.gestures.awaitEachGesture",
            "androidx.compose.foundation.gestures.awaitFirstDown",
            "androidx.compose.foundation.gestures.waitForUpOrCancellation",
            "androidx.compose.foundation.indication",
            "androidx.compose.foundation.interaction.FocusInteraction",
            "androidx.compose.foundation.interaction.HoverInteraction",
            "androidx.compose.foundation.interaction.InteractionSource",
            "androidx.compose.foundation.interaction.PressInteraction",
            "androidx.compose.foundation.interaction.collectIsHoveredAsState",
            "androidx.compose.foundation.interaction.collectIsPressedAsState",
            "androidx.compose.foundation.shape.CornerBasedShape",
            "androidx.compose.foundation.shape.RoundedCornerShape",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.Stable",
            "androidx.compose.runtime.derivedStateOf",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.mutableStateListOf",
            "androidx.compose.runtime.mutableStateOf",
            "androidx.compose.runtime.remember",
            "androidx.compose.runtime.setValue",
            "androidx.compose.runtime.snapshotFlow",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.dropShadow",
            "androidx.compose.ui.focus.focusProperties",
            "androidx.compose.ui.geometry.CornerRadius",
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Rect",
            "androidx.compose.ui.geometry.RoundRect",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.graphics.Brush",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.Outline",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.RectangleShape",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.addOutline",
            "androidx.compose.ui.graphics.compositeOver",
            "androidx.compose.ui.graphics.drawOutline",
            "androidx.compose.ui.graphics.drawscope.ContentDrawScope",
            "androidx.compose.ui.graphics.drawscope.DrawScope",
            "androidx.compose.ui.graphics.drawscope.Stroke",
            "androidx.compose.ui.graphics.drawscope.clipPath",
            "androidx.compose.ui.graphics.drawscope.translate",
            "androidx.compose.ui.graphics.luminance",
            "androidx.compose.ui.graphics.shadow.Shadow",
            "androidx.compose.ui.input.pointer.PointerEvent",
            "androidx.compose.ui.input.pointer.pointerInput",
            "androidx.compose.ui.input.pointer.PointerEventPass",
            "androidx.compose.ui.input.pointer.PointerIcon",
            "androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed",
            "androidx.compose.ui.input.pointer.pointerHoverIcon",
            "androidx.compose.ui.layout.boundsInWindow",
            "androidx.compose.ui.layout.findRootCoordinates",
            "androidx.compose.ui.layout.IntrinsicMeasurable",
            "androidx.compose.ui.layout.LayoutCoordinates",
            "androidx.compose.ui.layout.IntrinsicMeasureScope",
            "androidx.compose.ui.layout.Measurable",
            "androidx.compose.ui.layout.MeasureResult",
            "androidx.compose.ui.layout.MeasureScope",
            "androidx.compose.ui.node.DelegatableNode",
            "androidx.compose.ui.node.DrawModifierNode",
            "androidx.compose.ui.node.LayoutModifierNode",
            "androidx.compose.ui.node.ModifierNodeElement",
            "androidx.compose.ui.node.PointerInputModifierNode",
            "androidx.compose.ui.node.TraversableNode",
            "androidx.compose.ui.node.findNearestAncestor",
            "androidx.compose.ui.node.requireLayoutCoordinates",
            "androidx.compose.ui.node.traverseAncestors",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.Density",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.DpOffset",
            "androidx.compose.ui.unit.IntSize",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.dp",
            "androidx.compose.ui.zIndex",
            "kotlin.math.max",
            "kotlin.math.min",
            "kotlin.math.roundToInt",
            "kotlinx.coroutines.CoroutineScope",
            "kotlinx.coroutines.Job",
            "kotlinx.coroutines.launch",
        )

    private val Code: String =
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
        |//VALUES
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
        | * @param isRow it is as wide as its parent, so the effects are as high as the area.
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
        |/** The layer that was clicked last, which a menu opens next to. */
        |internal object DesignClickAnchor {
        |    /** Where it is in the window, or null if nothing was clicked yet. */
        |    var bounds: Rect? = null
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
        |                        look.isRow -> around(x, max(y, missingY))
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
        |                        DesignClickAnchor.bounds = layerBounds()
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
}
