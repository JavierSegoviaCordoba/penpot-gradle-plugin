package com.javiersc.penpot.gradle.plugin.internal

/**
 * A board with a layout and layers in an absolute position: a `Box` with the [boardModifiers],
 * whose layers are, from the bottom to the top as Penpot paints them (see [inPaintOrder]), the
 * absolute layers below the [flow], the flow, and the absolute layers above it. They are placed as
 * in a board without layout, from the edges of the board; an absolute layer between the layers of
 * the flow is a [PenpotComponentRule.Layout] problem, as Compose draws the flow as one layer.
 *
 * The size of the root can be its caller's, so its flow has the minimum size of the `Box`, as if it
 * was the root, and not the absolute layers, which are in a `Box` of their own then.
 */
internal fun PenpotVariantWriter.absoluteLayers(
    shape: PenpotShape,
    boardModifiers: List<Call>,
    flow: Call,
): Call? {
    val layers: List<PenpotShape> = shape.paintedChildren
    val first: Int = layers.indexOfFirst { !it.isAbsolute }
    val last: Int = layers.indexOfLast { !it.isAbsolute }
    val errors: List<String> = layers.mapIndexedNotNull { index, layer ->
        when {
            !layer.isAbsolute -> null
            isPaintOrderAmbiguous(shape.layout, layer, layers) { it.zIndex } ->
                "${layer.what()} has an absolute position in a grid layout, where " +
                    "Penpot's renderers draw it in different orders: give it a " +
                    "z-index that no other layer has"
            index in first..last ->
                "${layer.what()} has an absolute position between the layers of " +
                    "the flex layout: move it before or after all of them, or " +
                    "give it a z-index"
            else -> null
        }
    }
    errors.forEach { problem(PenpotComponentRule.Layout, it) }
    if (errors.isNotEmpty()) return null
    val (below: List<PenpotShape>, above: List<PenpotShape>) =
        layers.filter { it.isAbsolute }.partition { layers.indexOf(it) < first }
    val isRoot: Boolean = shape === variant.root
    fun nodes(layers: List<PenpotShape>): List<Call> {
        val nodes: List<Call> = layers.mapNotNull { node(it, Parent.Box, shape) }
        // `matchParentSize` doesn't take the minimum size
        val isPlaced: Boolean = nodes.all { node ->
            val layer: Call =
                if (node.function.startsWith("if (")) node.children.orEmpty().single() else node
            layer.modifiers.any { it.function == "matchParentSize" }
        }
        if (!isRoot || isPlaced) return nodes
        return listOf(
            Call(
                function = "Box",
                modifiers = listOf(Call("matchParentSize")),
                children = nodes,
            )
        )
    }
    writing.imports += PenpotComponentImports.Box
    return Call(
        function = "Box",
        arguments = listOfNotNull(Arg("propagateMinConstraints", "true").takeIf { isRoot }),
        modifiers = boardModifiers,
        children = nodes(below) + flow + nodes(above),
    )
}

/**
 * The flow of a flex board in a `Box` fills the axes where the board doesn't hug it, as the board's
 * size is the `Box`'s.
 */
internal fun PenpotVariantWriter.flowFill(shape: PenpotShape): List<Call> =
    listOfNotNull(
        Call("fillMaxWidth")
            .takeIf { shape.horizontalSizing != "auto" }
            ?.also {
                writing.imports += PenpotComponentImports.FillMaxWidth
            },
        Call("fillMaxHeight")
            .takeIf { shape.verticalSizing != "auto" }
            ?.also {
                writing.imports += PenpotComponentImports.FillMaxHeight
            },
    )

/**
 * The layer of a progress track, a rect or a board without layers named `fill`: its size along the
 * track is a fraction of the content of the track, a `Float` parameter with the design's fraction
 * by default, as `progress: Float = 448f / 1344f`. It is the fraction of the width in a row or in a
 * board without layout, `progress`, and of the height in a column, `fraction`. The name is the
 * mark, so one whose size can't be that fraction is a [PenpotComponentRule.Sizes] problem.
 */
internal fun PenpotVariantWriter.progressFill(track: PenpotShape, isList: Boolean): ProgressFill? {
    if (isList || track.layout == "grid") return null
    val fills: List<PenpotShape> = track.children.filter(::isProgressFill)
    val fill: PenpotShape = fills.firstOrNull() ?: return null
    val horizontal: Boolean = !track.hasFlow || track.flexDirection == "row"
    val dimension: String = if (horizontal) "width" else "height"
    val size: Double = if (horizontal) fill.width else fill.height
    val available: Double =
        if (!track.hasFlow) track.width
        else (if (horizontal) track.width else track.height) - track.padding.along(horizontal)
    val token: String? = fill.tokens[dimension]
    val fraction = "is the progress of ${track.what()}, a fraction of its $dimension"
    val hugs: Boolean =
        track.hasFlow &&
            (if (horizontal) track.horizontalSizing else track.verticalSizing) == "auto"
    val parent: Parent =
        when {
            !track.hasFlow -> Parent.Box
            horizontal -> Parent.Row
            else -> Parent.Column
        }
    val error: String? =
        when {
            fills.size > 1 ->
                "${track.what()} has ${fills.size} layers named `fill`, and it has " +
                    "one progress: rename the others, or put each one in its own board"
            track.wrap == "wrap" ->
                "${fill.what()} $fraction, and the flex layout of ${track.what()} " +
                    "wraps: turn off its wrap"
            track.hasFlow && fill.isAbsolute ->
                "${fill.what()} $fraction, and it has an absolute position: put it " +
                    "in the flex layout"
            fillsAxis(fill, horizontal, parent) ->
                "${fill.what()} $fraction, and it fills all of it: give it the fixed " +
                    "$dimension of the progress, or rename it if it isn't one"
            token != null ->
                "${fill.what()} $fraction, and its $dimension has the token " +
                    "`$token`: remove the token, or rename it if it isn't one"
            hugs ->
                "${fill.what()} $fraction, and ${track.what()} hugs it: make the " +
                    "$dimension of ${track.what()} fixed or fill"
            size > available + SizeTolerance ->
                "${fill.what()} $fraction, and its $dimension ${size.designNumber()} is " +
                    "larger than the ${available.designNumber()} of its content: make it " +
                    "${available.designNumber()} or smaller"
            else -> null
        }
    if (error != null) {
        problem(PenpotComponentRule.Sizes, error)
        reportedFills += fills
        return null
    }
    val afterLayers: Boolean = track.hasFlow && track.children.first { !it.isAbsolute } !== fill
    return ProgressFill(fill, horizontal, available, afterLayers)
}

/** [shape] has the mark of the fill of a progress track: see [progressFill]. */
internal fun PenpotVariantWriter.isProgressFill(shape: PenpotShape): Boolean {
    if (shape.component != null) return false
    if (!shape.name.trim().equals(ProgressFillName, ignoreCase = true)) return false
    return shape.type == "rect" ||
        (shape.type == "frame" &&
            shape.children.isEmpty() &&
            shape.fills.none { it.containsKey("image") })
}

/**
 * The size of the fill of a progress track, the fraction [progress] of it, as
 * `fillMaxWidth(progress)`. Compose measures the layers of a row or a column in order, each in the
 * space that the ones before it leave, so the fraction of one under others is of the size of the
 * track, which `BoxWithConstraints` gives.
 */
internal fun PenpotVariantWriter.progressSize(
    progressFill: ProgressFill,
    progress: String,
): ProgressSize {
    val horizontal: Boolean = progressFill.horizontal
    val size: Call =
        if (!progressFill.afterLayers) {
            Call(
                if (horizontal) "fillMaxWidth" else "fillMaxHeight",
                listOf(Arg(null, progress)),
            )
        } else {
            writing.imports +=
                if (horizontal) PenpotComponentImports.Width else PenpotComponentImports.Height
            val track = "this@BoxWithConstraints.max${if (horizontal) "Width" else "Height"}"
            Call(
                if (horizontal) "width" else "height",
                listOf(Arg(null, "$track * $progress")),
            )
        }
    return ProgressSize(size, horizontal)
}

/**
 * The layers of a grid layout, a `Row` of its columns, by column; null with a
 * [PenpotComponentRule.Layout] problem for what the row can't draw. The columns in `fr` share the
 * width that the others leave, in the proportion of their `fr`, so the layer of each one, which
 * fills it, is `weight(columnWeights[i])`, with the `fr` of the design as the default of
 * `columnWeights: List<Float>`; only one is `weight(1f)`. The layer of an `auto` column has its own
 * width, hug or a sizing token. Penpot can't bind a token to a column, so a fixed one fails.
 */
internal fun PenpotVariantWriter.gridFlow(shape: PenpotShape): List<PenpotShape>? {
    val before: Int = problems.size
    fun problem(message: String) {
        problem(PenpotComponentRule.Layout, "${shape.prefix()}$message")
    }
    val columns: List<PenpotGridTrack> = shape.gridColumns
    fun PenpotGridTrack.size(): String =
        when {
            isFraction -> "${(value ?: 1.0).designNumber()}fr"
            type == "percent" -> "${(value ?: 0.0).designNumber()}%"
            type == "auto" -> "auto"
            else -> "fixed ${(value ?: 0.0).designNumber()}"
        }

    if (shape.gridRows.size != 1) {
        problem(
            "its grid layout has ${shape.gridRows.size} rows: use a flex column with a " +
                "board for each row, each one with a grid layout of one row"
        )
    }
    shape.gridRows.singleOrNull()?.let { row ->
        val hugs: Boolean = shape.verticalSizing == "auto"
        if (!row.isFraction && !(row.type == "auto" && hugs)) {
            problem("the row of its grid layout is ${row.size()}: set it to 1fr")
        }
    }
    if (columns.none { it.isFraction }) {
        problem(
            "its grid layout has no `fr` column " +
                "(${columns.joinToString { it.size() }}): set the size of the ones " +
                "that share the width in `fr`, or use a flex row"
        )
    }
    if (shape.horizontalSizing == "auto") {
        problem(
            "it hugs its width, so its `fr` columns have no width to share: make it " +
                "fill, or apply a sizing token to its width"
        )
    }
    columns.forEachIndexed { index, column ->
        val valid: Boolean =
            column.type == "auto" || (column.isFraction && (column.value ?: 1.0) > 0.0)
        if (!valid) {
            problem(
                "the column ${index + 1} of its grid layout is ${column.size()}, and " +
                    "Penpot can't bind a token to it: set it in `fr`, or to auto with " +
                    "a sizing token in its layer"
            )
        }
    }

    val cells: List<PenpotShape> =
        shape.children.filterNot { it.isAbsolute }.sortedBy { it.gridCell?.column ?: 0 }
    val empty: List<Int> =
        columns.indices.map { it + 1 } - cells.mapNotNull { it.gridCell?.column }.toSet()
    if (empty.isNotEmpty()) {
        problem(
            "the column ${empty.joinToString()} of its grid layout has no layer: put " +
                "one in it, or remove the column"
        )
    }
    cells.forEach { layer ->
        val cell: PenpotGridCell? = layer.gridCell
        val column: PenpotGridTrack? = cell?.let { columns.getOrNull(it.column - 1) }
        val fills: Boolean = layer.horizontalSizing == "fill"
        when {
            cell == null || column == null || cell.row != 1 ->
                problem("${layer.what()} is not in a cell of its grid layout: put it in one")
            cell.columnSpan != 1 || cell.rowSpan != 1 ->
                problem(
                    "${layer.what()} spans ${cell.columnSpan} columns and " +
                        "${cell.rowSpan} rows of its grid layout: use one cell"
                )
            cell.alignSelf == "stretch" ->
                problem("${layer.what()} is stretched in its cell: set its height to fill")
            column.isFraction && !fills ->
                problem(
                    "${layer.what()} is ${layer.width.designNumber()} wide in a column of " +
                        "${column.size()}: set its width to fill"
                )
            !column.isFraction && fills ->
                problem(
                    "${layer.what()} fills a column that is ${column.size()}: set the " +
                        "column in `fr`, or make the layer hug"
                )
        }
    }
    if (problems.size > before) return null

    val shared: List<PenpotShape> = cells.filter { cell ->
        cell.gridCell?.let { columns[it.column - 1].isFraction } == true
    }
    if (shared.size == 1) {
        columnWeights[shared.single()] = "1f"
        return cells
    }
    val weights: String =
        param(
            shape = shape,
            type = "List<Float>",
            kind = ParamKind.Style,
            content = PenpotParameterContent.Other,
            doc =
                "the weights of the columns of `${shape.name}`, the `fr` of the " +
                    "design by default.",
            name = if (shape === variant.root) "column weights" else "${shape.name} column weights",
            checkLayerName = shape !== variant.root,
        ) ?: return null
    paramDefaults[weights] =
        ParamDefault(
            columns
                .filter { it.isFraction }
                .joinToString(prefix = "listOf(", postfix = ")") {
                    "${(it.value ?: 1.0).designNumber()}f"
                }
        )
    shared.forEachIndexed { index, cell -> columnWeights[cell] = "$weights[$index]" }
    return cells
}
