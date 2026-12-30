package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.board(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    calendarLayers?.let { layers ->
        if (shape === layers.weekdays) {
            return calendarWeekdays(shape, parent, parentShape)
        }
        if (shape === layers.content) {
            return calendarContent(layers, parent, parentShape)
        }
    }
    markClickSpaces(shape)
    generator.croppingPhoto(shape)?.let { photo ->
        return croppedPhoto(shape, photo, parent, parentShape)
    }
    val unlocked: List<PenpotShape> = unlockedCrops(shape)
    unlocked.forEach { picture ->
        problem(
            PenpotComponentRule.Sizes,
            "${picture.what()}, of ${picture.width.designNumber()} × " +
                "${picture.height.designNumber()}, overflows ${shape.what()}, of " +
                "${shape.width.designNumber()} × ${shape.height.designNumber()}, which clips it: " +
                "lock its proportion in Penpot to crop it to the board, or fit it in " +
                "the board",
        )
    }
    if (unlocked.isNotEmpty()) return null
    if (shape.fills.any { it.containsKey("image") }) {
        if (shape.children.isNotEmpty()) {
            problem(
                PenpotComponentRule.Layers,
                "${shape.what()} has an image fill and layers inside: keep the " +
                    "photo in its own layer",
            )
            return null
        }
        return photo(shape, parent, parentShape)
    }
    val isList: Boolean = shape.name.trim().endsWith(ListMark)
    val progressFill: ProgressFill? = progressFill(shape, isList)
    if (progressFill != null) {
        val fill: PenpotShape = progressFill.fill
        val track: String = if (shape === variant.root) "the track" else "`${shape.name}`"
        val baseName: String = if (progressFill.horizontal) ProgressName else FractionName
        val progress: String =
            param(
                shape = shape,
                type = "Float",
                kind = ParamKind.Style,
                content =
                    PenpotParameterContent.Fraction(
                        shape.name.takeIf { shape !== variant.root },
                        fill.name.trim(),
                    ),
                doc =
                    "the fraction of $track that `${fill.name.trim()}` fills, the " +
                        "design's by default.",
                name = if (shape === variant.root) baseName else "${shape.name} $baseName",
                checkLayerName = shape !== variant.root,
            ) ?: return null
        val size: Double = if (progressFill.horizontal) fill.width else fill.height
        paramDefaults[progress] =
            ParamDefault("${size.designNumber()}f / ${progressFill.available.designNumber()}f")
        progressSizes[fill] = progressSize(progressFill, progress)
    }
    val modifiers: MutableList<Call> = mutableListOf()
    modifiers += placement(shape, parent, parentShape)
    modifiers += intrinsicSizes(shape)
    val shapeExpression: String? = shapeOf(shape)
    // Penpot's clip content says if a board cuts its layers to its corners
    val clips: Boolean =
        shapeExpression != null &&
            shape.clipsContent &&
            shape.children.isNotEmpty() &&
            hasCorners(shape)
    // Its layers end under its border too, as a segment that fills the corner
    val clip: String? = if (clips) requireNotNull(fillShape(shape, shapeExpression)) else null
    // The click is out of the clip of the board, as its effects can be larger
    modifiers += click(shape, shapeExpression)
    modifiers += decoration(shape, shapeExpression, clip, isCovered = reachesCorner(shape))
    if (isFieldArea(shape) && writing.component.name in generator.overlaidFields) {
        modifiers += Call(PenpotFieldMessage.box(generator.themePrefix))
    }
    if (isFieldArea(shape) && isChoice) {
        modifiers += choiceArea(isText = false) ?: return null
    } else if (isFieldArea(shape)) {
        usesFieldFocus = true
        writing.helpers += FieldArea
        writing.imports += FieldAreaImports
        modifiers +=
            Call(
                "fieldArea",
                listOf(Arg("focus", FieldFocus), Arg("enabled", "enabled")),
            )
    }
    if (!clips && shape.clipsContent && hasOverflow(shape)) {
        writing.imports += PenpotComponentImports.ClipToBounds
        modifiers += Call("clipToBounds")
    }
    if (shape.layout != "flex" && isList && codeCells?.board !== shape) {
        problem(
            PenpotComponentRule.Lists,
            "${shape.what()} is a list with ${shape.layout ?: "no"} layout: give it a " +
                "flex layout",
        )
        return null
    }
    // A board without layers, as a divider or a spacer, is a box with its decoration
    if (!shape.hasFlow || (shape.children.isEmpty() && !isList)) {
        val children: List<Call> =
            shape.paintedChildren.mapNotNull { child ->
                node(child, Parent.Box, shape)
            }
        writing.imports += PenpotComponentImports.Box
        return Call(
            function = "Box",
            modifiers = modifiers,
            children = children.takeIf { shape.children.isNotEmpty() },
        )
    }

    val isRow: Boolean =
        when (shape.flexDirection) {
            "row" -> true
            "column" -> false
            else -> {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}the flex direction `${shape.flexDirection}` " +
                        "is not supported, use `row` or `column`",
                )
                return null
            }
        }
    if (!checkFlowZIndex(shape)) return null
    // A single layer has nothing to wrap, and a line of Compose gives it no width to
    // fill
    val wraps: Boolean =
        shape.wrap == "wrap" && (isList || shape.children.count { !it.isAbsolute } > 1)
    // The modifiers of the board itself, without its padding, which is the flow's
    val boardModifiers: List<Call> = modifiers.toList()
    // The padding of a list scrolls with its items
    if (scrolls(shape)) modifiers += listScroll(shape, parent, parentShape) ?: return null
    if (shape === variant.root && writing.style.contentPadding) {
        writing.imports += PenpotComponentImports.Padding
        styleDefault("contentPadding") {
            paddingValues(shape, shape.padding, PaddingKeys, "padding")
        }
        modifiers += flowPadding(shape, isRow, "contentPadding")
    } else if (shape.component == null && shape.name in writing.style.paddingLayers) {
        writing.imports += PenpotComponentImports.Padding
        val name: String = layerPaddingName(shape.name)
        styleDefault(name) {
            paddingValues(shape, shape.padding, PaddingKeys, "padding")
        }
        modifiers += flowPadding(shape, isRow, name)
    } else {
        val parameter: String? = styleParameter(shape, PenpotLayerStyle.Padding)
        if (parameter == null) {
            padding(shape, shape.padding, keys = PaddingKeys, what = "padding")?.let {
                modifiers +=
                    if (!paddingYields(shape, isRow)) it
                    else {
                        writing.imports += PenpotComponentImports.Padding
                        flowPadding(
                            shape,
                            isRow,
                            paddingValues(shape, shape.padding, PaddingKeys, "padding"),
                        )
                    }
            }
        } else {
            writing.imports += PenpotComponentImports.Padding
            val design: String = paddingValues(shape, shape.padding, PaddingKeys, "padding")
            modifiers += flowPadding(shape, isRow, "$parameter ?: $design")
        }
    }
    if (isRow && !isList && shape.children.any(generator::isCollapsed)) {
        modifiers += Call(PenpotCollapse.row(generator.themePrefix))
    }
    val arguments: MutableList<Arg> = mutableListOf()
    arrangement(shape, isRow)?.let { arguments += it }
    if (wraps) crossArrangement(shape, isRow)?.let { arguments += it }
    alignment(shape, isRow)?.let { alignment ->
        arguments +=
            if (!wraps) alignment
            else
                alignment.copy(
                    name = if (isRow) "itemVerticalAlignment" else "itemHorizontalAlignment"
                )
    }
    val function: String =
        when {
            wraps && isRow -> "FlowRow".also { writing.imports += PenpotComponentImports.FlowRow }
            wraps -> "FlowColumn".also { writing.imports += PenpotComponentImports.FlowColumn }
            isRow -> "Row".also { writing.imports += PenpotComponentImports.Row }
            else -> "Column".also { writing.imports += PenpotComponentImports.Column }
        }
    val childParent: Parent = if (isRow) Parent.Row else Parent.Column
    // Layers with equal shares are placed by rounded edges, as Penpot does
    val layoutFunction: String = if (isEqualRow(shape, isRow)) equalSharesRow() else function
    codeCells
        ?.takeIf { it.board === shape }
        ?.let { cells ->
            val layout = Call(layoutFunction, arguments, modifiers = flowFill(shape))
            return codeField(cells, layout, modifiers, childParent)
        }

    if (isList) {
        val name: String = shape.name.trim().removeSuffix(ListMark).trim()
        val what = "the `${shape.name}` list"
        val items: String =
            param(
                shape = shape,
                type = "List<$TypeParameter>",
                kind = ParamKind.Value,
                content = PenpotParameterContent.ListItems(shape.name),
                doc = "the items of $what.",
                name = name,
                list = name,
            ) ?: return null
        val itemModifiers: List<Call> = itemPlacement(shape, childParent) ?: return null
        val copies: List<ItemCopy> = shape.children.flatMap { itemCopies(it) ?: return null }
        val item: String =
            param(
                shape = shape,
                type = "@Composable ($TypeParameter) -> Unit",
                kind = ParamKind.Slot,
                content = PenpotParameterContent.ListItem(shape.name),
                doc = "an item of $what.",
                name = singular(name),
                list = name,
            ) ?: return null
        itemCopies[item] = copies
        val isSized: Boolean =
            childParent == Parent.Row &&
                !wraps &&
                shape.children.none { it.horizontalSizing == "fix" } &&
                PenpotSizedList(writing.component.name, shape.name.trim()) in
                    generator.screenSizedLists
        // Its copies share its width between the items, so the list fills it with them
        val fills: Boolean = parent == Parent.Row && shape.horizontalSizing == PenpotItemSizes.Hug
        val forEach: Call =
            if (isSized)
                sizedItems(
                    list = shape,
                    items = items,
                    item = item,
                    modifiers = itemModifiers,
                    isOptional = PenpotItemSizes.isHuggedRow(writing.component, shape.name.trim()),
                ) ?: return null
            else
                Call(
                    function = "$items.forEach",
                    children = listOf(slotBox(Call(item, listOf(Arg(null, "it"))), itemModifiers)),
                )
        if (isSized && fills) {
            val width = "if (${itemModifier(item)} == null) Modifier else Modifier.weight(1f)"
            modifiers.add(0, Call("then", listOf(Arg(null, width))))
        }
        return Call(
            function = layoutFunction,
            arguments = arguments,
            modifiers = modifiers,
            children = listOf(forEach).map { it.withoutShare(layoutFunction) },
        )
    }

    val layers: List<PenpotShape> =
        if (shape.layout == "grid") gridFlow(shape) ?: return null
        else shape.children.filterNot { it.isAbsolute }
    checkRepeatedCopies(shape)
    val drawn: List<Pair<PenpotShape, Call>> = layers.mapNotNull { layer ->
        node(layer, childParent, shape)?.let { layer to it }
    }
    val children: List<Call> =
        (if (wraps) drawn.map { it.second }
            else withoutGap(shape, drawn, isRow, function, arguments))
            .map { it.withoutShare(layoutFunction) }
    // A fill under other layers is a fraction of the whole track, which it measures
    val isMeasured: Boolean = progressFill != null && progressFill.afterLayers
    fun flow(modifiers: List<Call>): Call {
        val layout =
            Call(
                function = layoutFunction,
                arguments = arguments,
                modifiers = if (isMeasured) flowFill(shape) else modifiers,
                children = children,
            )
        if (!isMeasured) return layout
        writing.imports += PenpotComponentImports.BoxWithConstraints
        return Call(
            function = "BoxWithConstraints",
            modifiers = modifiers,
            children = listOf(layout),
        )
    }
    if (shape.children.none { it.isAbsolute }) return flow(modifiers)
    // The flow of the root has the minimum size of its `Box`: see [absoluteLayers]
    val fill: List<Call> = if (shape === variant.root) emptyList() else flowFill(shape)
    return absoluteLayers(
        shape = shape,
        boardModifiers = boardModifiers,
        flow = flow(fill + modifiers.drop(boardModifiers.size)),
    )
}

internal fun PenpotVariantWriter.itemModifier(item: String): String = "${item}Modifier"
