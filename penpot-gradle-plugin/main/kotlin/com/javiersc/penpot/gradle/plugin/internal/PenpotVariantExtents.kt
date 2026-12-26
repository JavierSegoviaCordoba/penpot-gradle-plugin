package com.javiersc.penpot.gradle.plugin.internal

/**
 * The [extent] of [shape], or the size that a copy gives it where the design has none, as
 * `then(figuresWidth?.let { Modifier.width(it) } ?: Modifier.weight(1f))`. A size token, or the
 * least one, is the default of that size: see [styled].
 */
internal fun PenpotVariantWriter.copiedExtent(
    shape: PenpotShape,
    horizontal: Boolean,
    parent: Parent,
): Extent {
    val extent: Extent = extent(shape, horizontal, parent)
    val hasLeast: Boolean =
        if (horizontal) shape.hasMinimum("layoutItemMinW", shape.minWidth)
        else shape.hasMinimum("layoutItemMinH", shape.minHeight)
    if (extent is Extent.Token || extent is Extent.Minimum || hasLeast) return extent
    val parameter: String = styleParameter(shape, sizeStyle(horizontal)) ?: return extent
    val size: String =
        when {
            horizontal -> "width(it)".also { writing.imports += PenpotComponentImports.Width }
            // Its texts can need more, as with a larger font
            growsWithTexts(shape, horizontal = false) ->
                "heightIn(min = it)".also { writing.imports += PenpotComponentImports.HeightIn }
            else -> "height(it)".also { writing.imports += PenpotComponentImports.Height }
        }
    val design: String = extent.call(horizontal)?.let { "Modifier.${it.inline()}" } ?: "Modifier"
    val value = "$parameter?.let { Modifier.$size } ?: $design"
    return Extent.Copied(Call("then", listOf(Arg(null, value))))
}

/** [shape] has the size of its content along one axis. */
internal fun PenpotVariantWriter.hugs(shape: PenpotShape, horizontal: Boolean): Boolean {
    val sizing: String = if (horizontal) shape.horizontalSizing else shape.verticalSizing
    return when {
        shape.type == "text" ->
            shape.growType == "auto-width" || (!horizontal && shape.growType == "auto-height")
        // Penpot hugs the layers of a layout: a board without one has a fixed size
        else -> sizing == "auto" && (shape.component != null || shape.hasFlow)
    }
}

internal fun PenpotVariantWriter.yieldingLayer(row: PenpotShape): PenpotShape? {
    val isRow: Boolean = row.layout == "flex" && row.flexDirection == "row" && row.wrap != "wrap"
    if (!isRow || row.component != null || scrolls(row)) return null
    if (row.name.trim().endsWith(ListMark) || codeCells?.board === row) return null
    val flow: List<PenpotShape> = row.children.filterNot { it.isAbsolute }
    if (flow.any { it.horizontalSizing == "fill" }) return null
    val texts: List<PenpotShape> = flow.filter {
        hugs(it, horizontal = true) && generator.drawsText(it)
    }
    if (PenpotTextLines.areEquals(texts.map { it.component })) return null
    fun wraps(layer: PenpotShape): Boolean =
        if (layer.type == "text") wrapsInCopies(layer)
        else layer.component == null && layer.children.any(::wraps)
    val yielding: PenpotShape =
        texts.firstOrNull(::wraps)
            ?: texts.firstOrNull { !generator.drawsValue(it) }
            ?: texts.firstOrNull()
            ?: return null
    return yielding.takeIf { it !== flow.last() }
}

/**
 * [shape], fixed with a token along one axis, is at least that large, and grows with its texts,
 * which would be cut with a larger font: the height of a board with texts, and the width too of a
 * badge, as wide as it is high, and of the box of a number that is edited, as the one of a stepper:
 * see [holdsField]. Not one whose picture, or whose layer that fills its height, has the size that
 * the texts leave, nor a copy smaller than its main with place for its texts at any font scale: see
 * [holdsLargeTexts].
 */
internal fun PenpotVariantWriter.growsWithTexts(shape: PenpotShape, horizontal: Boolean): Boolean {
    if (shape.type != "frame" || !generator.drawsText(shape)) return false
    if (hasLimits(shape, horizontal = true) || hasLimits(shape, horizontal = false)) {
        return false
    }
    val isSquare: Boolean = shape.tokens["width"] == shape.tokens["height"]
    if (horizontal && !isSquare && !holdsField(shape)) return false
    if (!horizontal && holdsLargeTexts(shape)) return false
    return boardsOf(shape).none { board ->
        val isColumn: Boolean = board.layout == "flex" && board.flexDirection == "column"
        generator.isPicture(board) ||
            board.children.any { layer ->
                isProgressFill(layer) ||
                    fillsWithPicture(layer) ||
                    (isColumn && !layer.isAbsolute && layer.verticalSizing == "fill")
            }
    }
}

/**
 * [shape] is a copy smaller than its main, as a button of 40 of a main of 56, that has place for
 * its texts, of one line, with the largest font scale: its size is exact. As a minimum one, a row
 * that measures its layers first would take the one of the main.
 */
internal fun PenpotVariantWriter.holdsLargeTexts(shape: PenpotShape): Boolean {
    val main: Double = shape.mainHeight ?: return false
    if (shape.component == null || shape === variant.root) return false
    if (shape.height >= main - SizeTolerance) return false
    return boardsOf(shape).all { board -> largeHeight(board) <= shape.height }
}

/** The height that [shape] needs for its texts with the largest font scale. */
internal fun PenpotVariantWriter.largeHeight(shape: PenpotShape): Double {
    if (shape.type == "text") {
        val style: Map<String, String> = shape.textStyles.firstOrNull().orEmpty()
        val fontSize: Double = style["fontSize"]?.toDoubleOrNull() ?: 0.0
        return LargestFontScale * shape.lines * fontSize * lineHeight(style)
    }
    if (shape.component != null && shape !== variant.root && !generator.drawsText(shape)) return 0.0
    val flow: List<PenpotShape> = shape.children.filterNot { it.isAbsolute }
    val heights: List<Double> = flow.map(::largeHeight)
    val isColumn: Boolean = shape.layout == "flex" && shape.flexDirection == "column"
    val padding: Double = listOf("p1", "p3").sumOf { shape.padding[it] ?: 0.0 }
    return padding + if (isColumn) heights.sum() else heights.maxOrNull() ?: 0.0
}

/** The boards that draw [shape]: itself, or the mains of its component if it is a copy. */
internal fun PenpotVariantWriter.boardsOf(shape: PenpotShape): List<PenpotShape> =
    if (shape.component == null || shape === variant.root) listOf(shape)
    else generator.componentsByName[shape.component]?.variants.orEmpty().map { it.root }

/** [layer] is a picture without a height of its own, or a board that one fills. */
internal fun PenpotVariantWriter.fillsWithPicture(layer: PenpotShape): Boolean {
    val hasHeight: Boolean = layer.verticalSizing == "fix" && layer.tokens["height"] != null
    if (hasHeight || hugs(layer, horizontal = false)) return false
    return generator.isPicture(layer) ||
        boardsOf(layer).any { board ->
            generator.isPicture(board) || board.children.any(::fillsWithPicture)
        }
}

/**
 * The size of [component] along one axis is fixed without a token, so it is its caller's (see
 * [extent]), and a copy of it with that size has to say it. One that isn't generated, as it is
 * drawn by hand, decides its own, and so does an official component of Material 3, marked with
 * `@material`, whose size is Material's.
 */
internal fun PenpotVariantWriter.leavesSize(component: String, horizontal: Boolean): Boolean =
    generator.componentsByName[component]
        ?.takeIf { it.marks.material == null }
        ?.variants
        .orEmpty()
        .filterNot { it.marks.isSkipped }
        .any { (_, root) ->
            val sizing: String = if (horizontal) root.horizontalSizing else root.verticalSizing
            val isFixed: Boolean =
                sizing == "fix" &&
                    root.tokens[if (horizontal) "width" else "height"] == null &&
                    !hasLimits(root, horizontal)
            isFixed &&
                (horizontal ||
                    spreadsLayers(root, horizontal = false) ||
                    hasFillingLayer(root, horizontal = false))
        }

/** What a fixed size of [shape] can be in Penpot instead. */
internal fun PenpotVariantWriter.sizeFix(
    shape: PenpotShape,
    horizontal: Boolean,
    parent: Parent,
): String {
    val dimension: String = if (horizontal) "width" else "height"
    val fill: String? =
        when (parent) {
            Parent.Root,
            Parent.Slot -> null
            Parent.Box ->
                "stretch it with the constraint " +
                    if (horizontal) "Left & Right" else "Top & Bottom"
            Parent.Row,
            Parent.Column -> "make it fill"
        }
    val isPicture: Boolean =
        shape.component != null && shape.componentKind != PenpotComponentKind.Component
    val hug: String? =
        when {
            shape.type == "text" && shape.growType == "auto-height" ->
                "apply a max width token to it"
            shape.type != "frame" || isPicture -> null
            shape.component != null || shape.hasFlow -> "make it hug"
            shape.children.isNotEmpty() && generator.croppingPhoto(shape) == null ->
                "give it a flex layout that hugs its layers"
            else -> null
        }
    val fixes: List<String> =
        listOfNotNull(
            fill,
            hug,
            generator.hints.apply(
                PenpotTokenHints.Kind.Size,
                if (horizontal) shape.width else shape.height,
                to = "its $dimension",
            ),
        )
    return if (fixes.size == 1) fixes.single()
    else fixes.dropLast(1).joinToString() + " or " + fixes.last()
}

/**
 * A root with a flex layout that spreads its layers along [horizontal], with `space-between`, as a
 * side panel with its content at the top and its footer at the bottom: Penpot can't make a root
 * fill, so its fixed size there is the caller's, who gives it with `modifier`, as
 * `Modifier.fillMaxHeight()`.
 */
internal fun PenpotVariantWriter.spreadsLayers(shape: PenpotShape, horizontal: Boolean): Boolean =
    shape.layout == "flex" &&
        shape.justifyContent == "space-between" &&
        shape.flexDirection == if (horizontal) "row" else "column"

/**
 * A root with a flex layout along [horizontal] with a layer that fills it, as a column of a chart
 * whose track fills the height above its label: the root can't hug it, so its fixed size there is
 * the caller's, who gives it with `modifier`, and the layer takes what the others leave with
 * `weight(1f)`.
 */
internal fun PenpotVariantWriter.hasFillingLayer(shape: PenpotShape, horizontal: Boolean): Boolean =
    shape.layout == "flex" &&
        shape.wrap != "wrap" &&
        shape.flexDirection == (if (horizontal) "row" else "column") &&
        shape.children.any { layer ->
            !layer.isAbsolute &&
                (if (horizontal) layer.horizontalSizing else layer.verticalSizing) == "fill"
        }

/**
 * [shape] fills its parent along one axis: its sizing is fill, or in a board without layout, where
 * Penpot ignores the sizing, its constraint is both edges, `leftright` or `topbottom`.
 */
internal fun PenpotVariantWriter.fillsAxis(
    shape: PenpotShape,
    horizontal: Boolean,
    parent: Parent,
): Boolean {
    val sizing: String = if (horizontal) shape.horizontalSizing else shape.verticalSizing
    val constraint: String =
        if (horizontal) shape.horizontalConstraint else shape.verticalConstraint
    return if (parent == Parent.Box) {
        constraint == if (horizontal) "leftright" else "topbottom"
    } else {
        sizing == "fill"
    }
}

/**
 * The aspect ratio of a board with Penpot's proportion lock whose other axis fills and this one is
 * fixed without a token, as a cover that fills the width of a column: its size follows the width it
 * gets, as `fillMaxWidth().aspectRatio(472f / 400f)`. Of a board whose height fills, the ratio
 * matches the height first.
 */
internal fun PenpotVariantWriter.aspectRatio(
    shape: PenpotShape,
    horizontal: Boolean,
    parent: Parent,
): Extent.Ratio? {
    if (shape.type != "frame" || !shape.proportionLock || shape === variant.root) {
        return null
    }
    if (shape.width <= 0.0 || shape.height <= 0.0) return null
    val sizing: String = if (horizontal) shape.horizontalSizing else shape.verticalSizing
    val dimension: String = if (horizontal) "width" else "height"
    if (sizing != "fix" || shape.tokens[dimension] != null) return null
    if (!fillsAxis(shape, !horizontal, parent)) return null
    val ratio = Arg(null, "${shape.width.designNumber()}f / ${shape.height.designNumber()}f")
    val arguments: List<Arg> =
        if (horizontal) listOf(ratio, Arg("matchHeightConstraintsFirst", "true")) else listOf(ratio)
    return Extent.Ratio(Call("aspectRatio", arguments))
}
