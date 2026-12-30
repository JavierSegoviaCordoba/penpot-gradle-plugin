package com.javiersc.penpot.gradle.plugin.internal

/**
 * `size(…)` when both axes are size tokens, else the modifiers of each axis, its limits before its
 * size, and the aspect ratio after the axis it follows.
 */
internal fun PenpotVariantWriter.sizes(
    width: Extent,
    height: Extent,
    widthLimits: Call?,
    heightLimits: Call?,
): List<Call> {
    val limited: Boolean = widthLimits != null || heightLimits != null
    if (width is Extent.Minimum && height is Extent.Minimum && !limited) {
        writing.imports += PenpotComponentImports.SizeIn
        val arguments: List<Arg> =
            listOf(
                Arg("minWidth", width.reference),
                Arg("minHeight", height.reference),
            )
        return listOf(Call("sizeIn", arguments))
    }
    if (width is Extent.Token && height is Extent.Token && !limited) {
        writing.imports += PenpotComponentImports.Size
        val arguments: List<Arg> =
            if (width.reference == height.reference) {
                listOf(Arg(null, width.reference))
            } else {
                listOf(Arg("width", width.reference), Arg("height", height.reference))
            }
        return listOf(Call("size", arguments))
    }
    val widths: List<Call> = limited(width, widthLimits, horizontal = true)
    val heights: List<Call> = limited(height, heightLimits, horizontal = false)
    return if (width is Extent.Ratio) heights + widths else widths + heights
}

/**
 * The [limits] of an axis before its size, as `widthIn(max = …).fillMaxWidth()`. A `weight(1f)` is
 * an exact size, which a limit after it can't change, so a limited one is `weight(1f, fill =
 * false).widthIn(max = …).fillMaxWidth()`.
 */
internal fun PenpotVariantWriter.limited(
    extent: Extent,
    limits: Call?,
    horizontal: Boolean,
): List<Call> {
    val size: Call? = extent.call(horizontal)
    if (extent is Extent.Shrink) return listOfNotNull(size, limits)
    if (limits == null || size?.function != "weight") return listOfNotNull(limits, size)
    val fill = Extent.Fill(Call(if (horizontal) "fillMaxWidth" else "fillMaxHeight"))
    return listOfNotNull(
        size.copy(arguments = size.arguments + Arg("fill", "false")),
        limits,
        fill.call(horizontal),
    )
}

/**
 * The size of the root when it grows with its texts: a copy can give it a smaller one, as a button
 * of 48 of a main of 56, so its token is the minimum only without another from its caller, as
 * `defaultMinSize(minHeight = …)`. Null for another size.
 */
internal fun PenpotVariantWriter.defaultSize(
    shape: PenpotShape,
    width: Extent,
    height: Extent,
): List<Call>? {
    if (shape !== variant.root || height !is Extent.Minimum) return null
    writing.imports += PenpotComponentImports.DefaultMinSize
    val minWidth: Arg? = (width as? Extent.Minimum)?.let { Arg("minWidth", it.reference) }
    val size =
        Call(
            "defaultMinSize",
            listOfNotNull(minWidth, Arg("minHeight", height.reference)),
        )
    val fixedWidth: Call? = if (minWidth != null) null else width.call(horizontal = true)
    return listOfNotNull(fixedWidth, size)
}

/**
 * The parameter of the [style] of [shape] if a copy of the component changes it for another token,
 * as `titleColor`, null without it. The ones of the root are the ones of [RootStyle].
 */
internal fun PenpotVariantWriter.styleParameter(
    shape: PenpotShape,
    style: PenpotLayerStyle,
): String? {
    val layer: String = shape.name.trim()
    val ofRoot: RootStyle = writing.style
    val isOfRoot: Boolean =
        (style == PenpotLayerStyle.Color && layer in ofRoot.layerColors) ||
            (style == PenpotLayerStyle.Padding && layer in ofRoot.paddingLayers)
    if (
        shape === variant.root ||
            isOfRoot ||
            PenpotStyledLayer(writing.component.name, layer, style) !in generator.styledLayers
    ) {
        return null
    }
    // The layers with one name are one for the copy that changes them
    styleParameters[layer to style]?.let {
        return it
    }
    val name: String =
        param(
            shape = shape,
            type = style.type,
            kind = ParamKind.Style,
            content = PenpotParameterContent.LayerStyle(layer, style),
            doc = style.doc(layer),
            name = style.parameter(layer),
            checkLayerName = false,
            default = "null",
        ) ?: return null
    styleParameters[layer to style] = name
    writing.imports += StyleImports.getValue(style.type.removeSuffix("?"))
    return name
}

/**
 * The [design] value of the [style] of [shape], or the one that a copy gives it, as `lineHeight ?:
 * SampleTheme.size.row`.
 */
internal fun PenpotVariantWriter.styled(
    shape: PenpotShape,
    style: PenpotLayerStyle,
    design: String,
): String = styleParameter(shape, style)?.let { "$it ?: $design" } ?: design

internal fun PenpotVariantWriter.sizeStyle(horizontal: Boolean): PenpotLayerStyle =
    if (horizontal) PenpotLayerStyle.Width else PenpotLayerStyle.Height

/** [shape] has a minimum or a maximum size in Penpot along one axis. */
internal fun PenpotVariantWriter.hasLimits(shape: PenpotShape, horizontal: Boolean): Boolean =
    if (horizontal) {
        shape.hasMinimum("layoutItemMinW", shape.minWidth) || shape.maxWidth != null
    } else {
        shape.hasMinimum("layoutItemMinH", shape.minHeight) || shape.maxHeight != null
    }

/**
 * The minimum and maximum sizes of [shape] along one axis, with their tokens, as `heightIn(min =
 * size.control.md)` for a control that grows with the font scale, or `widthIn(max = …)` for a text
 * that wraps; null without them.
 */
internal fun PenpotVariantWriter.limits(
    shape: PenpotShape,
    horizontal: Boolean,
    extent: Extent,
): Call? {
    if (!hasLimits(shape, horizontal)) return null
    val dimension: String = if (horizontal) "width" else "height"
    fun limit(value: Double?, key: String, name: String): Arg? {
        if (value == null) return null
        if (name == "min" && !shape.hasMinimum(key, value)) return null
        val what: String = if (name == "min") "minimum" else "maximum"
        return tokenReference(shape, shape.tokens[key], PenpotTokenKind.Dp, key) {
                "${shape.prefix()}its $what $dimension ${value.designNumber()} has no token: " +
                    generator.hints.apply(PenpotTokenHints.Kind.Size, value)
            }
            ?.let {
                val isLeast: Boolean = name == "min"
                Arg(name, if (isLeast) styled(shape, sizeStyle(horizontal), it) else it)
            }
    }
    val min: Arg? =
        if (horizontal) limit(shape.minWidth, "layoutItemMinW", "min")
        else limit(shape.minHeight, "layoutItemMinH", "min")
    val max: Arg? =
        if (horizontal) limit(shape.maxWidth, "layoutItemMaxW", "max")
        else limit(shape.maxHeight, "layoutItemMaxH", "max")
    val weighted: Boolean = (extent as? Extent.Fill)?.call?.function == "weight"
    if (min != null && weighted) {
        problem(
            PenpotComponentRule.Unsupported,
            "${shape.what()} fills with a minimum $dimension, and Compose shares the " +
                "space without it: remove the minimum, or make it hug",
        )
        return null
    }
    val limits: List<Arg> = listOfNotNull(min, max)
    if (limits.isEmpty()) return null
    writing.imports +=
        if (horizontal) PenpotComponentImports.WidthIn else PenpotComponentImports.HeightIn
    return Call(if (horizontal) "widthIn" else "heightIn", limits)
}

/**
 * The size of [shape] along one axis. A fixed size is fine when it is a size token, the root's
 * width (the caller gives it with `modifier`), and its height when it spreads its layers with
 * `space-between` (see [spreadsLayers]) or a layer fills it (see [hasFillingLayer]), the size of
 * the component of a copy, which the called composable owns, the size of a layer marked as a slot,
 * as `value()`, which the caller decides, the size of a layer with a minimum or a maximum one, its
 * limits, the height of a fixed text, its lines, the width of an `fr` column, its weight, the size
 * of the fill of a progress track, its fraction, or the size of a board with the proportion lock
 * whose other axis fills, its aspect ratio; else it is a [PenpotComponentRule.Sizes] problem. The
 * size of its board is never one of them: a layer as large as it is fixed. A copy that covers its
 * board is not placed here: see [coversBoard].
 */
internal fun PenpotVariantWriter.extent(
    shape: PenpotShape,
    horizontal: Boolean,
    parent: Parent,
): Extent {
    if (horizontal) {
        columnWeights[shape]?.let { weight ->
            return Extent.Fill(Call("weight", listOf(Arg(null, weight))))
        }
    }
    progressSizes[shape]?.let { progress ->
        if (progress.horizontal == horizontal) return Extent.Fill(progress.size)
    }
    if (shape in reportedFills) return Extent.Content
    val dimension: String = if (horizontal) "width" else "height"
    val value: Double = if (horizontal) shape.width else shape.height
    val fills: Boolean = fillsAxis(shape, horizontal, parent)
    if (fills) {
        val weighted: Boolean =
            (parent == Parent.Row && horizontal) || (parent == Parent.Column && !horizontal)
        if (weighted) return Extent.Fill(Call("weight", listOf(Arg(null, "1f"))))
        val function: String = if (horizontal) "fillMaxWidth" else "fillMaxHeight"
        return Extent.Fill(Call(function))
    }
    if (hugs(shape, horizontal)) {
        val givesWay: Boolean = horizontal && parent == Parent.Row && shape in yieldingLayers
        return if (givesWay) Extent.Shrink else Extent.Content
    }
    aspectRatio(shape, horizontal, parent)?.let {
        return it
    }
    val token: String? = shape.tokens[dimension]
    // Its height is its least one too, over which it grows with its texts
    val isLeast: Boolean =
        !horizontal &&
            token != null &&
            token == shape.tokens["layoutItemMinH"] &&
            shape.maxHeight == null &&
            shape.type == "frame" &&
            generator.drawsText(shape)
    if (isLeast) return Extent.Content
    if (token != null) {
        val reference: String =
            tokenReference(shape, token, PenpotTokenKind.Dp, dimension) ?: return Extent.Content
        val size: String = styled(shape, sizeStyle(horizontal), reference)
        return if (growsWithTexts(shape, horizontal)) Extent.Minimum(size) else Extent.Token(size)
    }
    if (hasLimits(shape, horizontal)) return Extent.Content
    // The height of a fixed text is its lines: see [fixedLines]
    if (!horizontal && shape.type == "text" && shape.growType == "fixed") {
        return Extent.Content
    }
    // The size of a layer marked as a slot is the caller's
    if (shape in slotLayers) return Extent.Content
    if (shape === variant.root) {
        val callers: Boolean =
            spreadsLayers(shape, horizontal) || hasFillingLayer(shape, horizontal)
        if (!horizontal && !callers) {
            problem(
                PenpotComponentRule.Sizes,
                "${shape.prefix()}height ${value.designNumber()} is fixed: " +
                    sizeFix(shape, horizontal = false, parent),
            )
        }
        return Extent.Content
    }
    val component: String? = shape.component
    if (component != null) {
        val main: Double? = if (horizontal) shape.mainWidth else shape.mainHeight
        val custom: String? = customOf(shape)
        when {
            // No composable has the size that the component has in Penpot
            custom != null -> {
                problem(
                    PenpotComponentRule.Sizes,
                    "${shape.what()}: $dimension ${value.designNumber()} is fixed, and " +
                        "`$component` is written by hand, as " +
                        "`${PenpotFact.Custom(custom).said}`: " +
                        sizeFix(shape, horizontal, parent),
                )
                return Extent.Content
            }
            // A component of another Penpot file
            main == null ->
                if (shape.componentKind == PenpotComponentKind.Icon) {
                    return Extent.Content
                }
            kotlin.math.abs(value - main) <= SizeTolerance -> {
                if (leavesSize(component, horizontal)) {
                    problem(
                        PenpotComponentRule.Sizes,
                        "${shape.what()}: $dimension ${value.designNumber()} is fixed, and " +
                            "`$component` leaves its $dimension to the layout it is " +
                            "in: ${sizeFix(shape, horizontal, parent)}",
                    )
                }
                return Extent.Content
            }
            else -> {
                problem(
                    PenpotComponentRule.Sizes,
                    "${shape.what()}: $dimension ${value.designNumber()} is fixed, and " +
                        "`$component` is ${main.designNumber()}: use that size, " +
                        sizeFix(shape, horizontal, parent) +
                        if (parent != Parent.Row || !horizontal) ""
                        else
                            "; for the columns of a table, use a grid layout with " +
                                "`fr` columns",
                )
                return Extent.Content
            }
        }
    }
    problem(
        PenpotComponentRule.Sizes,
        "${shape.prefix()}$dimension ${value.designNumber()} is fixed: " +
            sizeFix(shape, horizontal, parent),
    )
    return Extent.Content
}
