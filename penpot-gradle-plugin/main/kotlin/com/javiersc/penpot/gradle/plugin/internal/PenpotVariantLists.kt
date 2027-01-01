package com.javiersc.penpot.gradle.plugin.internal

/**
 * The [items] of a [list] that is a row, drawn by [item], each one with the modifier that a
 * parameter gives by its index, as its copies have other widths, and with the other [modifiers] of
 * the design, as its height. An [isOptional] one is of a list that hugs its items in a variant,
 * whose copies that give them other widths fill it: without it each variant draws its own widths.
 */
internal fun PenpotVariantWriter.sizedItems(
    list: PenpotShape,
    items: String,
    item: String,
    modifiers: List<Call>,
    isOptional: Boolean,
): Call? {
    val modifier: String =
        param(
            shape = list,
            type = if (isOptional) "($ItemModifierType)?" else ItemModifierType,
            kind = ParamKind.Style,
            content = PenpotParameterContent.ItemModifier(list.name),
            doc =
                "the modifier of each item of the `${list.name}` list, by its index, " +
                    "as its width: `Modifier.weight(1f)` shares the rest of the row." +
                    if (isOptional) " With it the list fills the width." else "",
            name = itemModifier(item),
            checkLayerName = false,
        ) ?: return null
    val weight: Call? = modifiers.firstOrNull { it.function == "weight" }
    val designed = "Modifier${weight?.let { ".${it.inline()}" }.orEmpty()}"
    paramDefaults[modifier] =
        if (isOptional) ParamDefault("null") else ParamDefault("{ $designed }", isLambda = true)
    val itemModifier: String =
        if (isOptional) "$modifier?.invoke(this, index) ?: $designed" else "$modifier(index)"
    return Call(
        function = "$items.forEachIndexed",
        lambda = listOf("index", "each"),
        children =
            listOf(
                slotBox(
                    content = Call(item, listOf(Arg(null, "each"))),
                    modifiers =
                        listOf(Call("then", listOf(Arg(null, itemModifier)))) +
                            modifiers.filterNot { it === weight },
                )
            ),
    )
}

/**
 * The [layers] of a [board], and the one that leaves with its space, as the message of an error, or
 * the text of a button that its row hides: it is in a [flow] of its own with the one next to it,
 * without a gap, as the gap goes with it.
 */
internal fun PenpotVariantWriter.withoutGap(
    board: PenpotShape,
    layers: List<Pair<PenpotShape, Call>>,
    isRow: Boolean,
    flow: String,
    arguments: List<Arg>,
): List<Call> {
    val calls: List<Call> = layers.map { it.second }
    val index: Int = layers.indexOfFirst { (layer, _) ->
        if (isRow) isCollapsible(layer) else layer in animatedMessages
    }
    if (index < 0) return calls
    val (layer: PenpotShape, call: Call) = layers[index]
    val neighbor: PenpotShape? =
        if (isRow) generator.collapsedNeighbor(board, layer.name.trim())
        else layers.getOrNull(index - 1)?.first
    val next: Int = layers.indexOfFirst { it.first === neighbor }
    if (next < 0) return calls
    val gap: String? = flowGaps[board]
    val condition: String? = conditions[neighbor]
    val spaced: Call =
        if (isRow) {
            val added: List<Arg> =
                listOfNotNull(
                    gap?.let { Arg("gap", it) },
                    Arg("isBefore", "true").takeIf { next > index },
                    condition?.let { Arg("hasIcon", it) },
                )
            call.withArguments(PenpotCollapse.text(generator.themePrefix), added)
        } else {
            val value: String? =
                if (condition == null) gap else gap?.let { "if ($condition) $it else 0.dp" }
            call.withArguments(
                PenpotFieldStates.AnimatedMessage,
                listOfNotNull(value?.let { Arg("gap", it) }),
            )
        }
    if (gap == null) return calls.map { if (it === call) spaced else it }
    val pair: List<Call> =
        if (next < index) listOf(calls[next], spaced) else listOf(spaced, calls[next])
    // The place of both in the board is the one of their flow
    val places: Set<String> =
        setOf("weight", "align", if (isRow) "fillMaxHeight" else "fillMaxWidth")
    val group =
        Call(
            function = flow,
            arguments =
                arguments.filter {
                    it.name == "verticalAlignment" || it.name == "horizontalAlignment"
                },
            modifiers =
                pair
                    .flatMap { drawn ->
                        if (drawn.isCondition()) drawn.children.orEmpty() else listOf(drawn)
                    }
                    .flatMap { it.modifiers }
                    .filter { it.function in places }
                    .distinctBy { it.function },
            children = pair,
        )
    val first: Int = minOf(index, next)
    return calls.take(first) + group + calls.drop(first + 2)
}

/** [shape] is the text that a copy of the component hides in a narrow row. */
internal fun PenpotVariantWriter.isCollapsible(shape: PenpotShape): Boolean =
    shape.type == "text" &&
        shape.name.trim() in generator.collapsedTexts[writing.component.name].orEmpty()

/**
 * The sizes of a board that its content decides, and its layers measure:
 * - Across its flow, of a board that hugs its layers when one of them fills it, as the height of a
 *   row with a divider as tall as the row: in Penpot the other layers decide it. `fillMaxHeight()`
 *   takes the height that the parent of the row has, up to the window's, so the row first has the
 *   intrinsic one of its content. So does a board that [grows][growsWithTexts] over its token, when
 *   a layer fills its height.
 * - The width of a row that hugs its layers when one of them gives way (see [yieldingLayers]): its
 *   `weight` is a part of the width of the row, which has none in a parent that scrolls, as a row
 *   of chips, so the row first has its own one. So does one with a layer that fills it, as the
 *   label of a checkbox: its `weight` would take all the width that the row gets, and its click
 *   with it.
 */
internal fun PenpotVariantWriter.intrinsicSizes(shape: PenpotShape): List<Call> {
    val isRow: Boolean = shape.flexDirection == "row"
    val isLine: Boolean = shape.hasFlow && shape.wrap != "wrap"
    val sizing: String = if (isRow) shape.verticalSizing else shape.horizontalSizing
    val parent: Parent = if (isRow) Parent.Row else Parent.Column
    val fillsAcross: Boolean =
        isLine &&
            sizing == "auto" &&
            shape.children.any { layer ->
                !layer.isAbsolute && fillsAxis(layer, horizontal = !isRow, parent)
            }
    val givesWay: Boolean =
        isLine &&
            isRow &&
            shape.horizontalSizing == "auto" &&
            (shape.children.any { it in yieldingLayers } || hugsFillingLayer(shape))
    // The field fills its box, which is as wide as its text when that is wider
    val growsWithField: Boolean =
        holdsField(shape) &&
            shape.horizontalSizing == "fix" &&
            shape.tokens["width"] != null &&
            growsWithTexts(shape, horizontal = true)
    val width: Boolean =
        (fillsAcross && !isRow) ||
            givesWay ||
            growsWithField ||
            growsWithFill(shape, horizontal = true)
    val height: Boolean = (fillsAcross && isRow) || growsWithFill(shape, horizontal = false)
    return listOfNotNull(
        Call("width", listOf(Arg(null, "IntrinsicSize.Max")))
            .takeIf { width }
            ?.also {
                writing.imports +=
                    listOf(PenpotComponentImports.IntrinsicSize, PenpotComponentImports.Width)
            },
        Call("height", listOf(Arg(null, "IntrinsicSize.Min")))
            .takeIf { height }
            ?.also {
                writing.imports +=
                    listOf(PenpotComponentImports.IntrinsicSize, PenpotComponentImports.Height)
            },
    )
}

/**
 * A layer of the row [shape], which hugs its layers, fills it, and Compose can measure it before.
 */
private fun PenpotVariantWriter.hugsFillingLayer(shape: PenpotShape): Boolean =
    !generator.isMeasuredLate(writing.component) &&
        shape.children.any { !it.isAbsolute && it.horizontalSizing == "fill" }

/**
 * [shape] is larger than its token along one axis with its texts, and one of its layers fills it.
 */
internal fun PenpotVariantWriter.growsWithFill(shape: PenpotShape, horizontal: Boolean): Boolean {
    val sizing: String = if (horizontal) shape.horizontalSizing else shape.verticalSizing
    val token: String? = shape.tokens[if (horizontal) "width" else "height"]
    val isFixed: Boolean = sizing != "fill" && !hugs(shape, horizontal)
    if (!isFixed || token == null || !growsWithTexts(shape, horizontal)) return false
    return boardsOf(shape).any { board ->
        val parent: Parent =
            when {
                !board.hasFlow -> Parent.Box
                board.flexDirection == "row" -> Parent.Row
                else -> Parent.Column
            }
        // The flow of a board with layers over it fills it
        val overlaps: Boolean =
            board.hasFlow &&
                board !== variant.root &&
                (board.clicked != null || board.children.any { it.isAbsolute })
        overlaps ||
            board.children.any { layer ->
                fillsAxis(
                    layer,
                    horizontal = horizontal,
                    parent = if (layer.isAbsolute) Parent.Box else parent,
                )
            }
    }
}

/**
 * If the layers of the flow of [shape] have the same z-index: Compose draws the flow in its order,
 * as Penpot does without a z-index, so another one is a [PenpotComponentRule.Layout] problem.
 */
internal fun PenpotVariantWriter.checkFlowZIndex(shape: PenpotShape): Boolean {
    val flow: List<PenpotShape> = shape.children.filterNot { it.isAbsolute }
    if (flow.map { it.zIndex }.distinct().size <= 1) return true
    flow
        .filter { it.zIndex != 0.0 }
        .forEach { layer ->
            problem(
                PenpotComponentRule.Layout,
                "${layer.what()} has the z-index ${layer.zIndex.designNumber()} in the flow " +
                    "of a layout, which Compose draws in its order: remove it",
            )
        }
    return false
}
