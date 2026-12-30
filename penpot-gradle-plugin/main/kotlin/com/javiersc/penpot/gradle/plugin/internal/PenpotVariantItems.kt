package com.javiersc.penpot.gradle.plugin.internal

/**
 * Where the items of a list are in it: their size, margin and alignment, as any layer of a board.
 * The items of the design are examples of one item, so all of them have the same ones; else it is a
 * [PenpotComponentRule.Lists] problem, and null.
 */
internal fun PenpotVariantWriter.itemPlacement(list: PenpotShape, parent: Parent): List<Call>? {
    val items: List<PenpotShape> = list.children
    val first: PenpotShape = items.firstOrNull() ?: return emptyList()
    fun share(what: String, fix: String, describe: (PenpotShape) -> String): Boolean {
        val groups: Map<String, List<PenpotShape>> = items.groupBy(describe)
        if (groups.size == 1) return true
        val described: String =
            groups.entries.joinToString("; ") { (description, items) ->
                "${items.map { "`${it.name}`" }.distinct().joinToString()}: $description"
            }
        problem(
            PenpotComponentRule.Lists,
            "the items of ${list.what()} have different $what ($described): $fix",
        )
        return false
    }
    fun size(sizing: String, token: String?): String =
        when {
            sizing == "auto" -> "hug"
            sizing == "fill" -> "fill"
            token != null -> "`$token`"
            else -> sizing
        }
    val checks: List<Boolean> =
        listOf(
            share("sizings", "give all of them the same one") {
                "width ${size(it.horizontalSizing, it.tokens["width"])} and height " +
                    size(it.verticalSizing, it.tokens["height"])
            },
            share(
                "margins",
                "use the gap of the list for the space between them, and the margin or " +
                    "the padding of the list for the space around them",
            ) { item ->
                MarginKeys.zip(listOf("top", "right", "bottom", "left"))
                    .filter { (key, _) -> item.isSet(key, item.margin[key]) }
                    .joinToString { (key, side) ->
                        "$side " +
                            (item.tokens[key]?.let { "`$it`" }
                                ?: (item.margin[key] ?: 0.0).designNumber())
                    }
                    .ifEmpty { "none" }
            },
            share("alignments", "give all of them the same one") {
                it.alignSelf ?: "the one of the list"
            },
        )
    if (false in checks) return null
    if (!items.distinctBy { it.isRedrawn }.all(::checkDrawing)) return null
    if (!checkHiddenLayers(items)) return null
    return placement(first, parent, list)
}

/**
 * The copies that an [item] of a list draws, itself or inside it, as layers of the item, with what
 * they change: the caller draws them, so the documentation of the item says it. Null with a problem
 * if the stroke of an icon can't be drawn.
 */
internal fun PenpotVariantWriter.itemCopies(
    item: PenpotShape,
    layer: String? = null,
): List<ItemCopy>? {
    val component: String =
        item.component
            ?: return item.children.flatMap {
                itemCopies(it, it.name.trim()) ?: return null
            }
    return when (item.componentKind) {
        PenpotComponentKind.Image -> emptyList()
        PenpotComponentKind.Icon -> {
            val stroke: String = iconStroke(item, crop = false) ?: return null
            val tint: String? = item.colors.singleOrNull { !it.startsWith("#") }
            val values: Map<String, PenpotCode?> = buildMap {
                if (tint != null && item.colors.size == 1) {
                    put("tint", describedArgument { colorReference(item, tint) })
                }
                if (stroke.isNotEmpty()) {
                    // Without a token it is a number of the design
                    val hasToken: Boolean = item.iconStroke?.token != null
                    put(
                        "stroke",
                        if (hasToken) PenpotCode(stroke)
                        else PenpotCode(stroke, setOf(PenpotComponentImports.Dp)),
                    )
                }
            }
            if (values.isNotEmpty()) writing.hasIcon = true
            listOf(ItemCopy(layer, component, isIcon = true, values, hidden = ""))
        }
        PenpotComponentKind.Component -> {
            if (customMark(item) != null) return emptyList()
            val style: RootStyle =
                generator.componentsByName[component]?.let(generator::rootStyle) ?: RootStyle()
            val touched: List<String> =
                if (item.overrides == null) emptyList() else generator.touched(item)
            val arguments: Map<String, PenpotCode?> = buildMap {
                style.params
                    .filter { it.group != null && it.group in touched }
                    .forEach { param ->
                        put(
                            param.name,
                            describedArgument { overrideValue(item, param, style) },
                        )
                    }
                generator.layerColors(item, style.contentColor).forEach { (layer, color) ->
                    put(
                        layer?.let(::layerColorName) ?: ContentColor,
                        describedArgument { colorReference(item, color) },
                    )
                }
                generator
                    .layerChanges(item)
                    .filter { it.hasToken }
                    .forEach { change ->
                        put(
                            change.style.parameter(change.name),
                            describedArgument { changeValue(item, change) },
                        )
                    }
            }
            listOf(
                ItemCopy(
                    layer = layer,
                    component = component,
                    isIcon = false,
                    values = arguments,
                    hidden = hiddenNames(item),
                )
            )
        }
    }
}

internal fun PenpotVariantWriter.colorReference(shape: PenpotShape, color: String): String? =
    tokenReference(
        shape,
        color.takeUnless { it.startsWith("#") },
        PenpotTokenKind.Color,
        "fill",
    )

/**
 * The [value] of the design for the documentation, or null if it has none, as a color without a
 * token: it isn't a problem, and the code doesn't use its imports.
 */
internal fun PenpotVariantWriter.described(value: () -> String?): String? =
    describedArgument(value)?.code

/**
 * The [value] of the design that the caller gives a copy that it draws, with the imports that its
 * code needs, even the ones that this component imports too; null if it has none. As [described],
 * it isn't a problem, and this component doesn't import them.
 */
internal fun PenpotVariantWriter.describedArgument(value: () -> String?): PenpotCode? {
    val reported: Int = problems.size
    val usedImports: Set<String> = writing.imports.toSet()
    val usedHelpers: List<String> = writing.helpers.toList()
    writing.imports.clear()
    val code: String? = value()
    val needed: Set<String> = writing.imports.toSet()
    while (problems.size > reported) problems.removeAt(problems.lastIndex)
    writing.imports.clear()
    writing.imports += usedImports
    writing.helpers.retainAll(usedHelpers)
    return code?.let { PenpotCode(it, needed) }
}

/**
 * Copies of one component with the same name, or a generic or a numbered one, as `cell 1` and `cell
 * 2`, don't say if they are a list or different parameters: it is a [PenpotComponentRule.Lists]
 * problem. With different names, as `google` and `apple`, they are different parameters, and a list
 * has its mark, as `cells[]`.
 */
internal fun PenpotVariantWriter.checkRepeatedCopies(shape: PenpotShape) {
    // The cells of a code, which are checked with their field
    if (writing.marks.textField == PenpotTextField.Code && shape.hasCells) return
    shape.children
        .filter {
            it.component != null && it.componentKind == PenpotComponentKind.Component
        }
        .groupBy { it.component to listName(it.name) }
        .filterValues { it.size > 1 }
        .forEach { (key, copies) ->
            repeatedCopies += copies
            val component: String = key.first.orEmpty()
            val list: String =
                if (shape === variant.root) {
                    "put them in a board named as a list, as " +
                        "`${component.substringAfterLast(" / ").trim()}s$ListMark`"
                } else {
                    "name ${shape.what()} as a list, as `${shape.name.trim()}$ListMark`"
                }
            problem(
                PenpotComponentRule.Lists,
                "${shape.what()} repeats `$component` ${copies.size} times, as " +
                    "${copies.joinToString { "`${it.name}`" }}: rename each copy as " +
                    "its parameter, as `cancel` and `confirm`, or $list",
            )
        }
}

/** The name a copy has in a list: without its number, and empty if it is generic. */
internal fun PenpotVariantWriter.listName(name: String): String {
    val trimmed: String = name.trim()
    if (GenericName.matches(trimmed)) return ""
    return trimmed.replace(TrailingNumber, "").lowercase()
}

/**
 * The text with the message of the error, [shape], that the field only shows with one: as the
 * variant with the error draws it.
 */
internal fun PenpotVariantWriter.errorText(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val drawn: PenpotShape = pathOf(shape)?.let { errorState?.layers(it) }?.second ?: return null
    val textStyle: TextStyleCall = textStyle(drawn) ?: return null
    writing.sharedFiles += PenpotSharedFile.BaseText
    val text =
        Call(
            function = PenpotBaseText.function(generator.themePrefix),
            arguments =
                listOf(Arg("text", "it"), Arg("style", call = textStyle.call)) +
                    lineArguments(shape, parent, parentShape).ofBaseText(),
            modifiers = placement(shape, parent, parentShape),
        )
    animatedMessages += shape
    return animatedMessage(PenpotFieldStates.Error, text)
}

/**
 * The [text] of a field that shows a [message], which can be null or change with its error: see
 * [PenpotFieldStates.message].
 */
internal fun PenpotVariantWriter.animatedMessage(message: String, text: Call): Call {
    writing.imports += PenpotFieldStates.MessageImports
    writing.helpers += PenpotFieldStates.message(writing.stateDuration)
    val (place: List<Call>, own: List<Call>) =
        text.modifiers.partition { it.function == "weight" || it.function == "align" }
    return Call(
        function = PenpotFieldStates.AnimatedMessage,
        arguments = listOf(Arg("message", message)),
        modifiers = place + own.filter { it.function == "fillMaxWidth" },
        children = listOf(text.copy(modifiers = own)),
    )
}
