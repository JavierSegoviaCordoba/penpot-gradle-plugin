package com.javiersc.penpot.gradle.plugin.internal

/**
 * The Compose shape of the corners, or null if they are square: `shape` at the root of a component
 * that takes it, with the design's shape as its default, and in the layers that follow its corners.
 */
internal fun PenpotVariantWriter.shapeOf(shape: PenpotShape): String? {
    val followsRoot: Boolean =
        shape === variant.root ||
            ((shape.component == null || generator.isImage(shape)) &&
                shape.name in writing.style.shapeLayers)
    if (followsRoot && writing.style.shape) {
        styleDefault("shape") {
            designShape(clickedCorners())
                ?: "RectangleShape"
                    .also { writing.imports += PenpotComponentImports.RectangleShape }
        }
        return styled(shape, PenpotLayerStyle.Shape, "shape")
    }
    val design: String? = designShape(shape)
    return styleParameter(shape, PenpotLayerStyle.Shape)?.let {
        if (design == null) writing.imports += PenpotComponentImports.RectangleShape
        "$it ?: ${design ?: "RectangleShape"}"
    } ?: design
}

/**
 * A layer of [board] that paints reaches one of its rounded corners, where the layer and the fill
 * of the board would be cut on their own.
 */
internal fun PenpotVariantWriter.reachesCorner(board: PenpotShape): Boolean =
    board.children.any { child -> paints(child) && reachesCorner(board, child) }

internal fun PenpotVariantWriter.paints(shape: PenpotShape): Boolean =
    generator.isPicture(shape) ||
        shape.fills.isNotEmpty() ||
        shape.strokes.isNotEmpty() ||
        shape.children.any(::paints)

/**
 * [child] reaches a rounded corner of [board]: placed by its position, it overlaps the square of
 * the corner; in a flex layout, it spans the board across, without padding at the corner, and it is
 * the first or the last layer of the flow, or spans it too.
 */
internal fun PenpotVariantWriter.reachesCorner(board: PenpotShape, child: PenpotShape): Boolean {
    val (topLeft: Double, topRight: Double, bottomRight: Double, bottomLeft: Double) =
        RadiusKeys.map { board.radius[it] ?: 0.0 }
    if (!board.hasFlow || child.isAbsolute) {
        fun overlaps(x: Double, y: Double, radius: Double): Boolean =
            radius > 0.0 &&
                child.x < x + radius &&
                child.x + child.width > x &&
                child.y < y + radius &&
                child.y + child.height > y
        return overlaps(0.0, 0.0, topLeft) ||
            overlaps(board.width - topRight, 0.0, topRight) ||
            overlaps(
                board.width - bottomRight,
                board.height - bottomRight,
                bottomRight,
            ) ||
            overlaps(0.0, board.height - bottomLeft, bottomLeft)
    }
    if (board.layout != "flex") return false
    val (top: Double, right: Double, bottom: Double, left: Double) =
        PaddingKeys.map { board.padding[it] ?: 0.0 }
    val isRow: Boolean = board.flexDirection.startsWith("row")
    val isReversed: Boolean = board.flexDirection.endsWith("reverse")
    fun spans(sizing: String, size: Double, available: Double): Boolean =
        sizing == "fill" || kotlin.math.abs(size - available) <= SizeTolerance
    val spansAcross: Boolean =
        if (isRow) spans(child.verticalSizing, child.height, board.height - top - bottom)
        else spans(child.horizontalSizing, child.width, board.width - left - right)
    if (!spansAcross) return false
    val flow: List<PenpotShape> = board.children.filterNot { it.isAbsolute }
    val spansAlong: Boolean =
        if (isRow) spans(child.horizontalSizing, child.width, board.width - left - right)
        else spans(child.verticalSizing, child.height, board.height - top - bottom)
    val justify: String = board.justifyContent
    val atStart: Boolean =
        spansAlong || (child === flow.first() && justify in setOf("start", "space-between"))
    val atEnd: Boolean =
        spansAlong || (child === flow.last() && justify in setOf("end", "space-between"))
    val (flowStart: Boolean, flowEnd: Boolean) =
        if (isReversed) atEnd to atStart else atStart to atEnd
    val touchesTop: Boolean = top == 0.0 && (isRow || flowStart)
    val touchesBottom: Boolean = bottom == 0.0 && (isRow || flowEnd)
    val touchesLeft: Boolean = left == 0.0 && (!isRow || flowStart)
    val touchesRight: Boolean = right == 0.0 && (!isRow || flowEnd)
    return (touchesTop && touchesLeft && topLeft > 0.0) ||
        (touchesTop && touchesRight && topRight > 0.0) ||
        (touchesBottom && touchesRight && bottomRight > 0.0) ||
        (touchesBottom && touchesLeft && bottomLeft > 0.0)
}

/** The design of [shape] isn't a rectangle: it is a circle, or it has a radius. */
internal fun PenpotVariantWriter.hasCorners(shape: PenpotShape): Boolean =
    shape.type == "circle" || RadiusKeys.any { shape.isSet(it, shape.radius[it]) }

/** The shape of the corners of [shape], or null if they are square. */
internal fun PenpotVariantWriter.designShape(
    shape: PenpotShape,
    where: PenpotShape = shape,
): String? {
    if (shape.type == "circle") {
        writing.imports += PenpotComponentImports.CircleShape
        return "CircleShape"
    }
    val corners: List<String?> = RadiusKeys.map { key ->
        val value: Double = shape.radius[key] ?: 0.0
        if (!shape.isSet(key, value)) "0"
        else
            tokenReference(where, shape.tokens[key], PenpotTokenKind.Dp, key) {
                "${where.prefix()}the radius ${value.designNumber()} has no token: " +
                    generator.hints.apply(PenpotTokenHints.Kind.Radius, value)
            }
    }
    val values: List<String> = corners.filterNotNull()
    if (values.size != corners.size) return null
    if (values.all { it == "0" }) return null
    writing.imports += PenpotComponentImports.RoundedCornerShape
    if (values.distinct().size == 1) return "RoundedCornerShape(${values.first()})"
    fun dp(value: String): String =
        if (value == "0") "0.dp".also { writing.imports += PenpotComponentImports.Dp } else value
    val (topStart, topEnd, bottomEnd, bottomStart) = values.map(::dp)
    return "RoundedCornerShape(topStart = $topStart, topEnd = $topEnd, " +
        "bottomEnd = $bottomEnd, bottomStart = $bottomStart)"
}

/**
 * The blur and the opacity of a [shape], in that order: Compose's `alpha` clips the layer to its
 * bounds, so it goes inside the blur, which spreads out of them: the blur of a translucent layer is
 * the translucent blur of the layer.
 */
internal fun PenpotVariantWriter.effects(shape: PenpotShape): List<Call> {
    val modifiers: MutableList<Call> = mutableListOf()
    shape.blur?.let { blur -> blur(shape, blur)?.let { modifiers += it } }
    if (shape.isSet("opacity", shape.opacity, nothing = 1.0)) {
        tokenReference(
                shape,
                shape.tokens["opacity"],
                PenpotTokenKind.Float,
                "opacity",
            ) {
                "${shape.prefix()}the opacity ${shape.opacity.designNumber()} has no " +
                    "token: apply an opacity token to it"
            }
            ?.let { opacity ->
                writing.imports += PenpotComponentImports.Alpha
                modifiers += Call("alpha", listOf(Arg(null, opacity)))
            }
    }
    return modifiers
}

/**
 * The [effects] that a [copy] has and its main doesn't, in its place, as the opacity of a disabled
 * button. The ones that its component draws can't be changed out of it.
 */
internal fun PenpotVariantWriter.copyEffects(copy: PenpotShape): List<Call> {
    val changes: List<String> =
        listOfNotNull(copy.mainEffects?.let { "$it of" }) + copy.layerEffects.map { "$it in" }
    changes.forEach { what ->
        problem(
            PenpotComponentRule.Overrides,
            "${copy.what()} changes $what `${copy.component}`, which draws it: reset " +
                "it, or add a variant to `${copy.component}`",
        )
    }
    return if (copy.mainEffects == null) effects(copy) else emptyList()
}

/**
 * The decoration of a layer, its [effects], drop shadows, fill, inner shadows and border, in that
 * order, as Penpot draws them, as each modifier draws under the next ones, and [clip], the shape
 * that it cuts its layers to. If a layer reaches a corner, [isCovered], the fill and the layers are
 * cut together, see [clipOnce].
 */
internal fun PenpotVariantWriter.decoration(
    shape: PenpotShape,
    shapeExpression: String?,
    clip: String? = null,
    isCovered: Boolean = false,
): List<Call> {
    val modifiers: MutableList<Call> = effects(shape).toMutableList()
    fun shapeArgument(): String =
        shapeExpression
            ?: "RectangleShape".also { writing.imports += PenpotComponentImports.RectangleShape }
    val shadowToken: String? = shape.tokens["shadow"]
    val innerShadows: MutableList<Call> = mutableListOf()
    // A drop shadow under a translucent fill would show through it
    val outside: Boolean =
        if (shape === variant.root) writing.hasTranslucentRoot
        else generator.hasTranslucentFill(shape)
    val hasShadow: Boolean =
        shape.shadows.isNotEmpty() ||
            generator.hasTokenShadow(shape, inner = false) ||
            generator.hasTokenShadow(shape, inner = true)
    val takesShadows: Boolean =
        shape === variant.root && (writing.style.shadows || writing.style.innerShadows)
    val glow: PenpotGlow? = glowOf(shape)
    if (glow != null) {
        pictureGlow(shape, glow, shapeArgument(), crops = true)?.let { modifiers += it }
    }
    if (takesShadows) {
        // The root of a component that takes its shadows draws them
        val (inner: List<PenpotShadow>, drop: List<PenpotShadow>) =
            shape.shadows.partition { it.isInner }
        if (writing.style.shadows && glow == null) {
            styleDefault("shadows") { shadowList(shape, drop, inner = false) }
            modifiers += dropShadowsCall(outside, shapeArgument())
        }
        if (writing.style.innerShadows) {
            styleDefault("innerShadows") { shadowList(shape, inner, inner = true) }
            innerShadows += innerShadowsCall(shapeArgument())
        }
    } else if (hasShadow && shadowToken != null && generator.isShadowLayers(shadowToken)) {
        // A shadow token of several layers draws its drop and inner lists
        tokenReference(shape, shadowToken, PenpotTokenKind.Shadow, "shadow")?.let { layers ->
            if (glow == null) {
                modifiers += dropShadowsCall(outside, shapeArgument(), "$layers.drop")
            }
            innerShadows += innerShadowsCall(shapeArgument(), "$layers.inner")
        }
    } else if (hasShadow && shadowToken != null) {
        // A shadow token is one shadow
        tokenReference(shape, shadowToken, PenpotTokenKind.Shadow, "shadow")?.let { shadow ->
            val inner: Boolean =
                shape.shadows.all { it.isInner } && !generator.hasTokenShadow(shape, inner = false)
            when {
                inner -> innerShadows += shadowCall(inner = true, shapeArgument(), shadow)
                glow != null -> Unit
                outside -> modifiers += dropShadowsCall(outside, shapeArgument(), "listOf($shadow)")
                else -> modifiers += shadowCall(inner = false, shapeArgument(), shadow)
            }
        }
    } else {
        val (inner: List<PenpotShadow>, drops: List<PenpotShadow>) =
            shape.shadows.partition { it.isInner }
        val drop: List<PenpotShadow> = if (glow == null) drops else emptyList()
        if (outside && drop.isNotEmpty()) {
            val shadows: String = shadowList(shape, drop, inner = false)
            modifiers += dropShadowsCall(outside, shapeArgument(), shadows)
        } else {
            // Penpot's first shadow is on top, so it is drawn last
            drop.reversed().forEach { layer ->
                val shadow: String = shadow(shape, layer) ?: return@forEach
                modifiers += shadowCall(inner = false, shapeArgument(), shadow)
            }
        }
        inner.reversed().forEach { layer ->
            val shadow: String = shadow(shape, layer) ?: return@forEach
            innerShadows += shadowCall(inner = true, shapeArgument(), shadow)
        }
    }
    val bounds: Call? = clickBounds(shape, shapeExpression)
    val together: Boolean = clip != null && isCovered
    val fill: Call? = background(shape, shapeExpression.takeIf { !together })
    if (together && clip != null && fill != null) {
        // The border is over the fill and the layers, out of the cut
        modifiers += border(shape, shapeExpression)
        bounds?.let { modifiers += it }
        modifiers += clipOnce(clip)
        modifiers += fill
        modifiers += innerShadows
        return modifiers
    }
    fill?.let { modifiers += it }
    modifiers += innerShadows
    modifiers += border(shape, shapeExpression)
    bounds?.let { modifiers += it }
    if (clip != null) {
        writing.imports += PenpotComponentImports.Clip
        modifiers += Call("clip", listOf(Arg(null, clip)))
    }
    return modifiers
}
