package com.javiersc.penpot.gradle.plugin.internal

/** The alignments of the stroke of the root of [component], `inner` without one. */
internal fun PenpotVariantWriter.borderAlignments(component: String?): Set<String> =
    generator.componentsByName[component]
        ?.variants
        ?.map { variant ->
            variant.root.strokes.singleOrNull()?.text("alignment")?.ifEmpty { null } ?: "inner"
        }
        ?.toSet() ?: setOf("inner")

/** The style of the stroke of the variant that a [copy] is of, `solid` without one. */
internal fun PenpotVariantWriter.strokeStyle(copy: PenpotShape): String =
    generator.componentsByName[copy.component]
        ?.let { generator.variantOf(it, copy) }
        ?.root
        ?.strokes
        ?.singleOrNull()
        ?.strokeStyle ?: "solid"

/**
 * A copy of an icon or an image component with the proportion lock, in a board without flex layout
 * that clips it, which it covers, as the illustration of a cover: its size is only its aspect
 * ratio. It is drawn with `ContentScale.Crop` in the size of the board.
 */
internal fun PenpotVariantWriter.coversBoard(shape: PenpotShape, board: PenpotShape): Boolean {
    if (board.type != "frame" || board.hasFlow) return false
    val kind: PenpotComponentKind = shape.componentKind
    if (shape.component == null) return false
    if (kind != PenpotComponentKind.Icon && kind != PenpotComponentKind.Image) {
        return false
    }
    return generator.cropsTo(shape, board)
}

internal fun PenpotVariantWriter.covers(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Boolean = parent == Parent.Box && parentShape != null && coversBoard(shape, parentShape)

/** `matchParentSize()` for a copy that covers its board, else its [placement]. */
internal fun PenpotVariantWriter.coverOrPlacement(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): List<Call> =
    if (covers(shape, parent, parentShape)) listOf(Call("matchParentSize"))
    else placement(shape, parent, parentShape)

/**
 * Where the shape is in its parent: margin, size and alignment. Of a [slot], whose size is the
 * caller's, only a fill is kept, as the caller can't fill its parent. With [ownSizes], a copy whose
 * component sizes itself isn't sized again: see [hasOwnSize].
 */
internal fun PenpotVariantWriter.placement(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
    slot: Boolean = false,
    ownSizes: Boolean = false,
): List<Call> {
    val modifiers: MutableList<Call> = mutableListOf()
    if (parent == Parent.Row || parent == Parent.Column) {
        padding(shape, shape.margin, keys = MarginKeys, what = "margin")?.let {
            modifiers += it
        }
    }
    fun extentOf(horizontal: Boolean): Extent {
        val extent: Extent = copiedExtent(shape, horizontal, parent)
        val isRepeated: Boolean =
            ownSizes && extent is Extent.Token && hasOwnSize(shape, horizontal)
        return if (isRepeated) Extent.Content else extent
    }
    val width: Extent = extentOf(horizontal = true)
    val height: Extent = extentOf(horizontal = false)
    // An absolute layer of a flex board that fills it has the size of the flow, which
    // it never sizes
    val matchesFlow: Boolean =
        parent == Parent.Box &&
            parentShape?.hasFlow == true &&
            width is Extent.Fill &&
            height is Extent.Fill &&
            !hasLimits(shape, horizontal = true) &&
            !hasLimits(shape, horizontal = false)
    modifiers +=
        when {
            matchesFlow ->
                listOfNotNull(
                    Call("matchParentSize"),
                    fieldMessage(PenpotFieldMessage.above(generator.themePrefix)),
                )
            slot ->
                listOfNotNull(
                    width.takeIf { it is Extent.Fill }?.call(horizontal = true),
                    height.takeIf { it is Extent.Fill }?.call(horizontal = false),
                )
            else ->
                defaultSize(shape, width, height)
                    ?: sizes(
                        width = width,
                        height = height,
                        widthLimits = limits(shape, horizontal = true, width),
                        heightLimits = limits(shape, horizontal = false, height),
                    )
        }
    val isCopy: Boolean = shape.component != null && shape !== variant.root
    if (isCopy && !slot && height is Extent.Minimum) {
        modifiers += intrinsicSizes(shape)
    }
    modifiers += overflow(shape, parent, parentShape)
    when (parent) {
        Parent.Row ->
            when (shape.alignSelf) {
                "start" -> "Alignment.Top"
                "center" -> "Alignment.CenterVertically"
                "end" -> "Alignment.Bottom"
                else -> null
            }
        Parent.Column ->
            when (shape.alignSelf) {
                "start" -> "Alignment.Start"
                "center" -> "Alignment.CenterHorizontally"
                "end" -> "Alignment.End"
                else -> null
            }
        Parent.Box -> parentShape?.let { boxAlignment(shape, it) }
        Parent.Root,
        Parent.Slot -> null
    }?.let { alignment ->
        writing.imports += PenpotComponentImports.Alignment
        modifiers.add(0, Call("align", listOf(Arg(null, alignment))))
    }
    if (parent == Parent.Box && parentShape != null) {
        outsets(shape, parentShape)?.let { modifiers += it }
    }
    if (spins(shape)) {
        writing.helpers += PenpotSpin.helper(writing.functionName)
        writing.imports += PenpotSpin.SpinImports
        modifiers += Call("spin")
    }
    return modifiers
}

/**
 * The sides that [shape] goes out of its [board] by along one axis, each one with the padding that
 * has that distance, as `p1` for the glow of a photo that ends 6 lower: a layer at both edges, or
 * out of them by a padding, whose token is the one of that distance, the one of the opposite side
 * before any other. The band behind a row that is wider than it has both. It is drawn out of the
 * board, as a shadow, and the board keeps its size.
 */
internal fun PenpotVariantWriter.outset(
    shape: PenpotShape,
    board: PenpotShape,
    horizontal: Boolean,
): List<Outset> {
    val isPlaced: Boolean = board.hasFlow && !shape.isAbsolute
    if (isPlaced || !fillsAxis(shape, horizontal, Parent.Box)) return emptyList()
    val near: Double = if (horizontal) shape.x else shape.y
    val far: Double =
        if (horizontal) board.width - shape.width - near else board.height - shape.height - near
    fun isNone(distance: Double): Boolean = kotlin.math.abs(distance) <= EdgeTolerance
    fun padding(opposite: String, distance: Double): String? =
        (listOf(opposite) + OutsetPaddingSides).firstOrNull { key ->
            distance < -EdgeTolerance && isNone((shape.padding[key] ?: 0.0) + distance)
        }
    val (first: String, last: String) = if (horizontal) "p4" to "p2" else "p1" to "p3"
    val start: String? = padding(last, near)
    val end: String? = padding(first, far)
    val isPlacedBy: Boolean = (start != null || isNone(near)) && (end != null || isNone(far))
    if (!isPlacedBy) return emptyList()
    return listOfNotNull(
        start?.let { Outset(if (horizontal) "start" else "top", it) },
        end?.let { Outset(if (horizontal) "end" else "bottom", it) },
    )
}

/** The `outset(bottom = …)` of a layer that goes out of its [board]: see [outset]. */
internal fun PenpotVariantWriter.outsets(shape: PenpotShape, board: PenpotShape): Call? {
    val arguments: List<Arg> =
        listOf(true, false)
            .flatMap { outset(shape, board, horizontal = it) }
            .mapNotNull { outset ->
                val key: String = outset.padding
                val value: String = (shape.padding[key] ?: 0.0).designNumber()
                tokenReference(shape, shape.tokens[key], PenpotTokenKind.Dp, key) {
                        "${shape.prefix()}padding $value has no token: " +
                            generator.hints.apply(
                                PenpotTokenHints.Kind.Spacing,
                                shape.padding[key],
                            )
                    }
                    ?.let { Arg(outset.side, it) }
            }
    if (arguments.isEmpty()) return null
    writing.imports += OutsetImports
    writing.helpers += OutsetHelper
    return Call("outset", arguments)
}

/** [shape] turns, as `@spin` says in the annotation, for its root, or in its name. */
internal fun PenpotVariantWriter.spins(shape: PenpotShape): Boolean =
    when {
        shape === variant.root -> writing.marks.spins
        shape.component != null -> PenpotMarks.ofCopy(shape.copyMarks).spins
        else -> PenpotMarks.ofLayer(shape.layerMarks).spins
    }
