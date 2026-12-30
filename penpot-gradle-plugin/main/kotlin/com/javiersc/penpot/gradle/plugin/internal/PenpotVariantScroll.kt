package com.javiersc.penpot.gradle.plugin.internal

/**
 * `wrapContentWidth(unbounded = true)` for a board that hugs its layers and is wider than its
 * [board] in the design, as a row of tabs that goes on out of the screen, and the same for the
 * height: Compose squeezes the layers into the board, and Penpot doesn't.
 */
internal fun PenpotVariantWriter.overflow(
    shape: PenpotShape,
    parent: Parent,
    board: PenpotShape?,
): List<Call> {
    if (board == null || (parent != Parent.Row && parent != Parent.Column)) {
        return emptyList()
    }
    return listOf(true, false).mapNotNull { horizontal ->
        if (!hugsOutOf(shape, board, horizontal)) return@mapNotNull null
        if (horizontal && scrolls(shape)) return@mapNotNull null
        // It goes out of the side where the board doesn't align it
        val isMain: Boolean = (parent == Parent.Row) == horizontal
        val align: String =
            if (isMain) board.justifyContent else shape.alignSelf ?: board.alignItems
        val alignment: String =
            when (align) {
                "center",
                "space-around",
                "space-evenly" -> if (horizontal) "CenterHorizontally" else "CenterVertically"
                "end" -> if (horizontal) "End" else "Bottom"
                else -> if (horizontal) "Start" else "Top"
            }
        writing.imports += PenpotComponentImports.Alignment
        writing.imports +=
            if (horizontal) PenpotComponentImports.WrapContentWidth
            else PenpotComponentImports.WrapContentHeight
        Call(
            if (horizontal) "wrapContentWidth" else "wrapContentHeight",
            listOf(
                Arg(null, "Alignment.$alignment"),
                Arg("unbounded", "true"),
            ),
        )
    }
}

/**
 * [shape] is a row of items that scrolls if they don't fit in its width: they have the width of
 * their content, so they and the row are as wide as what the caller gives, as tabs or chips, or
 * they already don't fit in the design. The items that share the width of the row always fit, the
 * ones of a row that wraps go on in another line, and the ones with a size token that fit in the
 * design are a number of it, as the stars of a rating or the days of a week. A row marked with
 * `@scroll: horizontal`, in the annotation of the main for its root or in the name of a layer,
 * always scrolls them.
 */
internal fun PenpotVariantWriter.scrolls(shape: PenpotShape): Boolean {
    val isRow: Boolean = shape.layout == "flex" && shape.flexDirection == "row"
    val isList: Boolean = shape.name.trim().endsWith(ListMark)
    val items: List<PenpotShape> = shape.children
    if (!isRow || shape.wrap == "wrap" || codeCells?.board === shape) return false
    if (scrollMark(shape) == PenpotScroll.Horizontal) return true
    if (!isList) return false
    // The official bar gives an equal part of its width to each item
    if (writing.marks.material == PenpotMaterial3Component.NavigationBar) return false
    if (items.isEmpty() || items.any { it.horizontalSizing == "fill" }) return false
    if (items.all { it.horizontalSizing == "auto" }) return true
    if (shape.horizontalSizing != "auto") {
        return items.contentWidth(shape) - shape.width > SizeTolerance
    }
    return boardOf(shape)?.let { hugsOutOf(shape, it, horizontal = true) } == true
}

/**
 * The `@scroll` mark of [shape]: the one of the annotation of the main for its root, the one in its
 * name for a layer inside it, as `chips @scroll: horizontal`.
 */
internal fun PenpotVariantWriter.scrollMark(shape: PenpotShape): PenpotScroll? =
    if (shape === variant.root) writing.marks.scroll
    else if (shape.layerMarks.isEmpty()) null
    else PenpotMarks.ofLayer(shape.layerMarks).takeIf { it.errors.isEmpty() }?.scroll

/** The board of [shape], null for the root. */
internal fun PenpotVariantWriter.boardOf(
    shape: PenpotShape,
    board: PenpotShape = variant.root,
): PenpotShape? =
    if (board.children.any { it === shape }) board
    else board.children.firstNotNullOfOrNull { boardOf(shape, it) }

/**
 * The scroll of the items of the [list], with its state as a parameter, and up to the edges of its
 * [board], through its padding, as the design shows the items that don't fit. Null with a problem
 * if the state can't be a parameter.
 */
internal fun PenpotVariantWriter.listScroll(
    list: PenpotShape,
    parent: Parent,
    board: PenpotShape?,
): Call? {
    val name: String = list.name.trim().removeSuffix(ListMark).trim()
    // The design shows the place of a row that it aligns to it
    val place: String? =
        if (board == null || !hugsOutOf(list, board, horizontal = true)) {
            list.justifyContent.takeIf {
                list.children.filterNot { it.isAbsolute || it.isHidden }.contentWidth(list) -
                    list.width > SizeTolerance
            }
        } else if (parent == Parent.Row) {
            board.justifyContent
        } else {
            list.alignSelf ?: board.alignItems
        }
    val initial: String =
        if (place == "center") {
            writing.imports += PenpotScrolledRow.CenteredImports
            writing.helpers += PenpotScrolledRow.Centered
            PenpotScrolledRow.CenteredState
        } else {
            PenpotScrolledRow.state(isAtEnd = place == "end")
        }
    val state: String =
        behavior(
            shape = list,
            name = if (list === variant.root) "scroll state" else "$name scroll state",
            type = "ScrollState",
            default = initial,
            content = PenpotParameterContent.Scroll(list.name),
            doc =
                if (list.name.trim().endsWith(ListMark)) {
                    "the scroll of the `${list.name}` list, which only scrolls if its " +
                        "items don't fit, as to bring one into view."
                } else {
                    "the scroll of `${list.name}`, which only scrolls if its layers " +
                        "don't fit, as to bring one into view."
                },
        ) ?: return null
    // Each variant can show another place of the row
    paramDefaults[state] = initial
    writing.imports += PenpotComponentImports.RememberScrollState
    writing.imports += ScrollIfWiderImports
    writing.helpers += ScrollIfWider
    val edges: Arg? = board?.let { scrollEdges(list, it, parent) }?.let { Arg("edges", it) }
    return Call("scrollIfWider", listOfNotNull(Arg(null, state), edges))
}

/**
 * The padding of the [board] at the sides where no other layer is next to the [list], as
 * `PaddingValues(…)`; null without one.
 */
internal fun PenpotVariantWriter.scrollEdges(
    list: PenpotShape,
    board: PenpotShape,
    parent: Parent,
): String? {
    if (parent != Parent.Row && parent != Parent.Column) return null
    val flow: List<PenpotShape> = board.children.filterNot { it.isAbsolute }
    val isFirst: Boolean = parent == Parent.Column || flow.firstOrNull() === list
    val isLast: Boolean = parent == Parent.Column || flow.lastOrNull() === list
    if (!isFirst && !isLast) return null
    if (board === variant.root && writing.style.contentPadding) {
        if (isFirst && isLast) return "contentPadding"
        writing.imports += PenpotComponentImports.PaddingValues
        writing.imports += "androidx.compose.ui.platform.LocalLayoutDirection"
        val (side: String, function: String) =
            if (isFirst) "start" to "calculateStartPadding" else "end" to "calculateEndPadding"
        writing.imports += "androidx.compose.foundation.layout.$function"
        return "PaddingValues($side = contentPadding.$function(LocalLayoutDirection.current))"
    }
    fun side(name: String, key: String, isNext: Boolean): Arg? {
        val value: Double = board.padding[key] ?: 0.0
        if (!isNext || value <= 0.0 && !generator.canDiffer(board.tokens[key])) return null
        // The padding of the board reports a missing token
        return board.tokens[key]
            ?.let { token ->
                tokenReference(board, token, PenpotTokenKind.Dp, key) { "" }
            }
            ?.let { Arg(name, it) }
    }
    val sides: List<Arg> = listOfNotNull(side("start", "p4", isFirst), side("end", "p2", isLast))
    if (sides.isEmpty()) return null
    writing.imports += PenpotComponentImports.PaddingValues
    return Call("PaddingValues", sides).inline()
}

/** The size of [shape] hugs its layers, and is larger than the space in its [board]. */
internal fun PenpotVariantWriter.hugsOutOf(
    shape: PenpotShape,
    board: PenpotShape,
    horizontal: Boolean,
): Boolean {
    val isInFlow: Boolean = board.layout == "flex" && board.wrap != "wrap" && !shape.isAbsolute
    if (!isInFlow || shape.type != "frame" || hasLimits(shape, horizontal)) return false
    fun PenpotShape.hugs(): Boolean =
        (if (horizontal) horizontalSizing else verticalSizing) == "auto"
    // A board that hugs its layers has the space of all of them
    if (!shape.hugs() || board.hugs()) return false
    if (shape.component == null && !shape.hasFlow) return false
    val (start: String, end: String) = if (horizontal) "p4" to "p2" else "p1" to "p3"
    val space: Double =
        (if (horizontal) board.width else board.height) -
            (board.padding[start] ?: 0.0) -
            (board.padding[end] ?: 0.0)
    return (if (horizontal) shape.width else shape.height) - space > SizeTolerance
}

/** A layer of [board] goes out of it: see [overflow]. */
internal fun PenpotVariantWriter.hasOverflow(board: PenpotShape): Boolean =
    board.children.any { child ->
        hugsOutOf(child, board, horizontal = true) ||
            hugsOutOf(child, board, horizontal = false) ||
            (!child.clipsContent && hasOverflow(child))
    }
