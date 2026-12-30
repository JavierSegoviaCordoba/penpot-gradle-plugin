package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.copy(
    shape: PenpotShape,
    parent: Parent,
    parentShape: PenpotShape?,
): Call? {
    val component: String = shape.component.orEmpty()
    if (!checkCopyMarks(shape)) return null
    val custom: String? = customMark(shape)
    if (custom != null && shape.componentKind != PenpotComponentKind.Icon) {
        val modifiers: List<Call> =
            placement(shape, parent, parentShape) +
                copyEffects(shape) +
                listOfNotNull(notFocusable(shape))
        return customSlot(shape, custom, modifiers)
    }
    return when (shape.componentKind) {
        PenpotComponentKind.Icon -> {
            icon(
                shape,
                crop = covers(shape, parent, parentShape),
                modifiers = coverOrPlacement(shape, parent, parentShape) + copyEffects(shape),
            )
        }
        PenpotComponentKind.Image -> photo(shape, parent, parentShape)
        PenpotComponentKind.Component -> {
            // The overrides of the root style of its component are its parameters
            val targetStyle: RootStyle =
                generator.componentsByName[component]?.let(generator::rootStyle) ?: RootStyle()
            // A hidden copy is drawn or not, which isn't its style: see [checkOptional]
            val touched: List<String> =
                generator.touched(shape).filter {
                    it in StyleOverrides && it != "visibility-group"
                }
            val passed: List<StyleParam> = passedStyles(shape, targetStyle)
            val overrides: List<String> = touched - passed.mapNotNull { it.group }
            if (overrides.isNotEmpty()) {
                problem(
                    PenpotComponentRule.Overrides,
                    "${shape.what()} overrides ${overrides.joinToString { "`$it`" }} " +
                        "of `$component`: add a variant or a parameter to " +
                        "`$component` instead",
                )
            }
            val values: List<String> = passed.map {
                overrideValue(shape, it, targetStyle) ?: return null
            }
            val modifiers: List<Call> =
                placement(shape, parent, parentShape, ownSizes = true) +
                    copyEffects(shape) +
                    listOfNotNull(
                        notFocusable(shape),
                        clickSpaces[shape],
                        fieldMessage(PenpotFieldMessage.measured(generator.themePrefix)).takeIf {
                            shape === passwordCopy
                        },
                    )
            val styles: List<SlotArgument> =
                passed.zip(values) { style, value ->
                    SlotArgument(style.name, style.type, value)
                } + (layerArguments(shape, targetStyle) ?: return null)
            val missing: List<SlotArgument> = missingStyles(shape) ?: return null
            val others: List<SlotArgument> = unspecifiedColors(shape, styles)
            val notClicked: SlotArgument? = notClicked(shape)
            val password: List<SlotArgument> = password(shape)
            val hidden: List<SlotArgument> = hiddenArguments(shape)
            val arguments: List<SlotArgument> =
                ((styles + others).sortedColors(shape) +
                        listOfNotNull(notClicked) +
                        password +
                        hidden +
                        missing)
                    .inSlotOrder(shape)
            writing.imports += arguments.mapNotNull { StyleImports[it.type.removeSuffix("?")] }
            val type: String =
                arguments.joinToString(
                    prefix = "@Composable (",
                    postfix = ") -> Unit",
                ) {
                    "${it.name}: ${it.type}"
                }
            fun List<SlotArgument>.names(): String? = takeIf {
                it.isNotEmpty()
            }
                ?.joinToString { "`${it.name}`" }
            val takes: String =
                listOfNotNull(
                        styles.names()?.let { "the $it it overrides" },
                        notClicked?.let {
                            "a null `${it.name}`, as it isn't clicked"
                        },
                        others.names()?.let {
                            "the $it that other variants override, unspecified here"
                        },
                        missing.names()?.let {
                            "the $it that other variants override, the design's here"
                        },
                        password.names()?.let { "the $it of a password" },
                        hidden
                            .takeIf { it.isNotEmpty() }
                            ?.joinToString { "a ${it.value} `${it.name}`" },
                    )
                    .joinToString()
                    .let { if (it.isEmpty()) "" else ", which takes $it" }
            val without: String =
                hiddenNames(shape).let { if (it.isEmpty()) "" else ", without $it" }
            val slot: String =
                param(
                    shape,
                    type = type,
                    kind = ParamKind.Slot,
                    content =
                        PenpotParameterContent.Slot(layerPath(shape), arguments.map { it.name }),
                    doc =
                        "the content of `${layerPath(shape)}`, a copy of " +
                            "`$component`$without$takes.",
                    name = ownName(shape, ContentKind),
                ) ?: return null
            if (others.isNotEmpty() || missing.isNotEmpty()) {
                unspecified[slot.removeSurrounding("`")] =
                    (others + missing).map { it.name }.toSet()
            }
            slotBox(Call(slot, arguments.map { Arg(null, it.value) }), modifiers)
        }
    }
}

/** The styles of [component] that the [copy] overrides, which its slot takes. */
internal fun PenpotVariantWriter.passedStyles(
    copy: PenpotShape,
    component: RootStyle,
): List<StyleParam> {
    if (copy.overrides == null) return emptyList()
    val touched: List<String> = generator.touched(copy).filter { it in StyleOverrides }
    return component.params.filter { it.group != null && it.group in touched }
}

/**
 * The colors that the slot of [copy] takes in any variant, if some variants give others, as the
 * `containerColor` of a status that only the rows with a band behind them override: its parameter
 * has one type in all of them.
 */
internal fun PenpotVariantWriter.slotColors(copy: PenpotShape): List<String> {
    val name: String = copy.name.trim()
    fun copies(shape: PenpotShape): List<PenpotShape> =
        listOf(shape).filter { it.component != null && it.name.trim() == name } +
            shape.children.flatMap(::copies)
    return writing.component.variants
        .flatMap { copies(it.root) }
        .map { other ->
            val style: RootStyle =
                generator.componentsByName[other.component]?.let(generator::rootStyle)
                    ?: RootStyle()
            passedStyles(other, style).filter { it.type == ColorType }.map { it.name } +
                generator.layerColors(other, style.contentColor).map { (layer) ->
                    layer?.let(::layerColorName) ?: ContentColor
                }
        }
        .distinct()
        .takeIf { it.size > 1 }
        ?.flatten()
        ?.distinct()
        .orEmpty()
}

/** A style that a slot takes, and the one of the design of the copy in it. */
internal class SlotStyle(
    val name: String,
    val type: String,
    val design: () -> String?,
)

/** The styles that a [copy] gives to its slot, besides its colors. */
internal fun PenpotVariantWriter.slotStyles(copy: PenpotShape): List<SlotStyle> {
    val target: PenpotComponent = generator.componentsByName[copy.component] ?: return emptyList()
    val style: RootStyle = generator.rootStyle(target)
    val main: PenpotShape? = generator.variantOf(target, copy)?.root
    val ofRoot: List<SlotStyle> =
        passedStyles(copy, style)
            .filter { it.type != ColorType }
            .map { param ->
                SlotStyle(param.name, param.type) {
                    overrideValue(copy, param, style, main)
                }
            }
    val paddings: List<SlotStyle> =
        copy.layers
            .filter { "layout-padding" in it.touched && it.name in style.paddingLayers }
            .map { layer ->
                SlotStyle(layerPaddingName(layer.name), "PaddingValues") {
                    generator.mainLayer(target, copy, layer)?.let {
                        paddingValues(
                            copy,
                            it.padding,
                            PaddingKeys,
                            "padding",
                            it.tokens,
                        )
                    }
                }
            }
    val ofLayers: List<SlotStyle> =
        generator
            .layerChanges(copy)
            .filter { it.hasToken }
            .map { SlotStyle(it.style.parameter(it.name), it.style.type) { "null" } }
    val hidden: List<SlotStyle> =
        hiddenArguments(copy).map { flag ->
            SlotStyle(flag.name, flag.type) { "${flag.value != "true"}" }
        }
    return ofRoot + paddings + ofLayers + hidden
}

/**
 * The styles that the slot of [copy] takes in other variants and not in this one, whose values are
 * the ones of the design: the slot has one type in all of them.
 */
internal fun PenpotVariantWriter.missingStyles(copy: PenpotShape): List<SlotArgument>? {
    val name: String = copy.name.trim()
    fun copies(shape: PenpotShape): List<PenpotShape> =
        listOf(shape).filter {
            it.componentKind == PenpotComponentKind.Component && it.name.trim() == name
        } + shape.children.flatMap(::copies)
    val own: Set<String> = slotStyles(copy).map { it.name }.toSet()
    return writing.component.variants
        .flatMap { copies(it.root) }
        .filter { it.component != null }
        .flatMap(::slotStyles)
        .distinctBy { it.name }
        .filter { it.name !in own }
        .map { SlotArgument(it.name, it.type, it.design() ?: return null) }
}

/** The [slotColors] of [copy] that aren't in its [styles], as `Color.Unspecified`. */
internal fun PenpotVariantWriter.unspecifiedColors(
    copy: PenpotShape,
    styles: List<SlotArgument>,
): List<SlotArgument> {
    val missing: List<String> = slotColors(copy) - styles.map { it.name }.toSet()
    if (missing.isNotEmpty()) writing.imports += PenpotComponentImports.Color
    return missing.map { SlotArgument(it, ColorType, UnspecifiedColor) }
}
