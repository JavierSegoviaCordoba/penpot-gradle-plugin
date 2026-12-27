package com.javiersc.penpot.gradle.plugin.internal

/**
 * The style groups that [copy] overrides, also with a token that has the value of its main in the
 * active themes and another one in others.
 */
internal fun PenpotComponentGenerator.touched(copy: PenpotShape): List<String> {
    val own: Map<String, String> = copy.overrides?.tokens.orEmpty()
    val byToken: Set<String> =
        copy.mainTokens
            .filter { (group, main) ->
                PenpotComponents.OverridableTokens.getValue(group).any { key ->
                    val token: String? = own[key]
                    val mainToken: String? = main[key]
                    when {
                        token == null || token == mainToken -> false
                        mainToken == null -> !themes.isConstant(token)
                        else -> !themes.hasSameValues(token, mainToken)
                    }
                }
            }
            .keys
    return (copy.touched + byToken).distinct().sorted()
}

/**
 * The [layer] of the [copy] has the corners of the root of its component, which [style] gives to it
 * as `shape`, and the copy gives both the same corners, the ones that it passes as `shape`: its
 * corners are drawn by the parameter. [isTouched] says that it must override them.
 */
internal fun PenpotComponentGenerator.followsShape(
    copy: PenpotShape,
    layer: PenpotLayerOverride,
    style: RootStyle,
    isTouched: Boolean = true,
): Boolean {
    if (layer.name !in style.shapeLayers) return false
    if (isTouched && "radius-group" !in layer.touched) return false
    val corners: PenpotShape = layer.overrides ?: return false
    val root: PenpotShape = copy.overrides ?: return false
    if ("radius-group" !in touched(copy)) return false
    return RadiusKeys.all { key ->
        (corners.radius[key] ?: 0.0) == (root.radius[key] ?: 0.0) &&
            corners.tokens[key] == root.tokens[key]
    }
}

/**
 * The styles that a [copy] changes in the layers of its component, besides the ones that the
 * component takes for all of its copies: see [RootStyle].
 */
internal fun PenpotComponentGenerator.layerChanges(copy: PenpotShape): List<LayerChange> {
    val component: PenpotComponent = componentsByName[copy.component] ?: return emptyList()
    val style: RootStyle = rootStyle(component)
    return copy.layers
        .filter { it.component == null && !it.isHidden }
        .flatMap { layer ->
            val values: PenpotShape? = layer.overrides
            val tokens: Map<String, String> = values?.tokens.orEmpty()
            val size: PenpotSize? =
                layer.size.takeUnless {
                    layer.covers && isCoverPicture(component.name, layer.name)
                }
            val main: PenpotSize? = layer.mainSize
            val changed: List<Pair<PenpotLayerStyle, Boolean>> = buildList {
                if (size != null && main != null) {
                    if (kotlin.math.abs(size.width - main.width) > SizeTolerance) {
                        add(PenpotLayerStyle.Width to ("width" in tokens))
                    }
                    if (kotlin.math.abs(size.height - main.height) > SizeTolerance) {
                        add(PenpotLayerStyle.Height to ("height" in tokens))
                    }
                }
                layer.touched.forEach { group ->
                    when (group) {
                        "layout-padding" ->
                            if (layer.name !in style.paddingLayers) {
                                val isTokened: Boolean = PaddingKeys.all {
                                    it in tokens || (values?.padding?.get(it) ?: 0.0) == 0.0
                                }
                                add(PenpotLayerStyle.Padding to isTokened)
                            }
                        "layout-gap" -> {
                            val key: String = gapKey(component, copy, layer)
                            val isTokened: Boolean =
                                key in tokens || (values?.gap?.get(key) ?: 0.0) == 0.0
                            add(PenpotLayerStyle.Spacing to isTokened)
                        }
                        "radius-group" ->
                            if (!followsShape(copy, layer, style)) {
                                val isTokened: Boolean = RadiusKeys.all {
                                    it in tokens || (values?.radius?.get(it) ?: 0.0) == 0.0
                                }
                                add(PenpotLayerStyle.Shape to isTokened)
                            }
                        PenpotLayerStyle.Glow.group ->
                            // The shadows of a copy that isn't a picture are of its root
                            if (layer.isPicture) add(PenpotLayerStyle.Glow to true)
                        "stroke-group" -> {
                            val isTokened: Boolean =
                                values?.strokes?.isEmpty() == true ||
                                    "strokeColor" in tokens &&
                                        values?.strokeWidthToken != null &&
                                        values.strokes.size == 1
                            add(PenpotLayerStyle.Border to isTokened)
                        }
                        PenpotComponents.TextStyleGroup -> {
                            val designed: PenpotShape? = mainLayer(component, copy, layer)
                            val own: String? = tokens["typography"]
                            // What it changes besides its alignment, as its size, is in its
                            // token
                            val isTokened: Boolean =
                                own != designed?.tokens?.get("typography") ||
                                    values?.let(::alignment) != designed?.let(::alignment)
                            add(PenpotLayerStyle.Text to (own != null && isTokened))
                        }
                    }
                }
                layer.stroke?.let {
                    add(PenpotLayerStyle.Stroke to (it.token != null || it.isScaled))
                }
            }
            changed.map { (changedStyle, hasToken) ->
                LayerChange(layer, changedStyle, hasToken)
            }
        }
}

/** The variant of [component] that a [copy] is of. */
internal fun PenpotComponentGenerator.variantOf(
    component: PenpotComponent,
    copy: PenpotShape,
): PenpotVariant? =
    component.variants.firstOrNull { it.properties == copy.copiedVariant }
        ?: component.variants.firstOrNull()

/** The alignment of a [text], as `TextAlign.End`, null for the one of the start. */
internal fun PenpotComponentGenerator.alignment(text: PenpotShape): String? =
    when (text.textStyles.firstOrNull()?.get("textAlign")) {
        "center" -> "TextAlign.Center"
        "right" -> "TextAlign.End"
        "justify" -> "TextAlign.Justify"
        else -> null
    }

/** The [layer] of a [copy] as its [component] has it. */
internal fun PenpotComponentGenerator.mainLayer(
    component: PenpotComponent,
    copy: PenpotShape,
    layer: PenpotLayerOverride,
): PenpotShape? {
    fun find(shape: PenpotShape): PenpotShape? =
        shape.children.firstNotNullOfOrNull { child ->
            child.takeIf { it.name.trim() == layer.name.trim() }
                ?: child.takeIf { it.component == null }?.let(::find)
        }
    return variantOf(component, copy)?.root?.let(::find)
}

/** The gap of a [layer] of a [copy] along its flow. */
internal fun PenpotComponentGenerator.gapKey(
    component: PenpotComponent,
    copy: PenpotShape,
    layer: PenpotLayerOverride,
): String =
    if (mainLayer(component, copy, layer)?.flexDirection == "column") "rowGap" else "columnGap"

/**
 * How a [copy] passes the colors of the layers inside its component that it overrides: the
 * `contentColor` of the component if it is the color of all its texts and icons and they have one
 * color in the copy, and else the color of each layer, by its name.
 */
internal fun PenpotComponentGenerator.layerColors(
    copy: PenpotShape,
    hasContentColor: Boolean,
): List<LayerColor> {
    val overridden: List<PenpotLayerOverride> =
        copy.layers.filter { layer ->
            val color: String = layer.color ?: return@filter false
            val mainColor: String? = layer.mainColor
            mainColor == null || !themes.hasSameValues(color, mainColor)
        }
    val content: List<PenpotLayerOverride> = copy.layers.filter { it.isContent }
    val contentColor: String? =
        overridden
            .filter { it.isContent }
            .takeIf { hasContentColor && it.size == content.size }
            ?.mapNotNull { it.color }
            ?.distinct()
            ?.singleOrNull()
    val layers: List<PenpotLayerOverride> =
        if (contentColor == null) overridden else overridden.filterNot { it.isContent }
    return listOfNotNull(contentColor?.let { LayerColor(layer = null, color = it) }) +
        layers.map { LayerColor(layer = it.name, color = it.color.orEmpty()) }.sortedBy { it.layer }
}

/**
 * The only layer of [board] if it is a picture with the proportion lock that covers it, in a board
 * that clips it, as a cropped photo: [board] is then drawn as the picture.
 */
internal fun PenpotComponentGenerator.croppingPhoto(board: PenpotShape): PenpotShape? {
    val child: PenpotShape = board.children.singleOrNull() ?: return null
    // A board that hugs its layer has its size: it doesn't crop it
    val hugs: Boolean =
        board.hasFlow && (board.horizontalSizing == "auto" || board.verticalSizing == "auto")
    if (hugs) return null
    if (!isPicture(child)) return null
    // The board has its own color and opacity under the ones of the picture
    val isPainted: Boolean =
        child.component != null &&
            (maskOf(child) != null || child.opacity != 1.0 || child.mainEffects != null)
    // Its shadow, or its glow, is behind it and over the board
    val hasShadow: Boolean =
        child.shadows.isNotEmpty() ||
            PenpotMarks.Glow in PenpotMarks.keysOf(child.copyMarks + child.layerMarks)
    return child.takeIf { !isPainted && !hasShadow && cropsTo(child, board) }
}

/** The colors of the image of a copy, if it is a mask: see [PenpotDrawnComponent.mask]. */
internal fun PenpotComponentGenerator.maskOf(shape: PenpotShape): PenpotMask? {
    if (shape.component == null || shape.componentKind != PenpotComponentKind.Image) return null
    return drawings.images.firstOrNull { it.name == shape.component }?.mask
}

/** A photo, an image fill, or a copy of an icon or an image component. */
internal fun PenpotComponentGenerator.isPicture(shape: PenpotShape): Boolean =
    when (shape.component?.let { shape.componentKind }) {
        null ->
            shape.type == "image" ||
                (shape.children.isEmpty() && shape.fills.any { it.containsKey("image") })
        PenpotComponentKind.Image,
        PenpotComponentKind.Icon -> true
        PenpotComponentKind.Component -> false
    }

/**
 * [shape] is cropped to [board] with `ContentScale.Crop`: it has the proportion lock, the board
 * clips its content, and it covers the board. Penpot's lock is the mark, as the size of a layer
 * doesn't say if it keeps its aspect ratio, or the copies of its component, which resize it to
 * cover their board, see [coverPictures].
 */
internal fun PenpotComponentGenerator.cropsTo(shape: PenpotShape, board: PenpotShape): Boolean =
    shape in coverPictures ||
        (shape.proportionLock && board.clipsContent && isAsLargeAs(shape, board))

internal fun PenpotComponentGenerator.isAsLargeAs(shape: PenpotShape, board: PenpotShape): Boolean =
    shape.width >= board.width - SizeTolerance && shape.height >= board.height - SizeTolerance

/** The icon next to the text [layer] of a [row], the one before it first, or null. */
internal fun PenpotComponentGenerator.collapsedNeighbor(
    row: PenpotShape,
    layer: String,
): PenpotShape? {
    val flow: List<PenpotShape> = row.children.filterNot { it.isAbsolute }
    val index: Int = flow.indexOfFirst { it.type == "text" && it.name.trim() == layer }
    if (index < 0 || row.wrap == "wrap") return null
    return listOfNotNull(flow.getOrNull(index - 1), flow.getOrNull(index + 1))
        .firstOrNull(::isPicture)
}

/** The layer [name] of [component] is one of its [coverPictures]. */
internal fun PenpotComponentGenerator.isCoverPicture(component: String, name: String): Boolean =
    coverPicturesByComponent[component].orEmpty().any { it.name == name }

/** The copy [shape] hides its text in a narrow row. */
internal fun PenpotComponentGenerator.isCollapsed(shape: PenpotShape): Boolean {
    val main: PenpotMarks = componentsByName[shape.component]?.marks ?: return false
    return main.collapse != null || PenpotCollapse.of(shape.component, shape.copyMarks) != null
}

/** [shape] is a text or has one inside, also in its copies of components. */
internal fun PenpotComponentGenerator.drawsText(shape: PenpotShape): Boolean =
    anyText(shape, textsByComponent) { true }

/** [shape] is a value, as an amount, or has one inside: see [PenpotTextLines.isValue]. */
internal fun PenpotComponentGenerator.drawsValue(shape: PenpotShape): Boolean =
    anyText(shape, valuesByComponent) { it.isValue }

/** [shape] has words that say what it is, which a value, as the count of a bell, doesn't. */
internal fun PenpotComponentGenerator.drawsWords(shape: PenpotShape): Boolean =
    anyText(shape, wordsByComponent) { !it.isValue && !it.isHidden }

internal fun PenpotComponentGenerator.anyText(
    shape: PenpotShape,
    found: MutableMap<String, Boolean>,
    test: (PenpotShape) -> Boolean,
): Boolean {
    if (shape.type == "text") return test(shape)
    val component: String =
        shape.component ?: return shape.children.any { anyText(it, found, test) }
    if (shape.componentKind != PenpotComponentKind.Component) return false
    found[component]?.let {
        return it
    }
    // A component inside itself has no more texts
    found[component] = false
    val drawn: Boolean =
        componentsByName[component]
            ?.variants
            .orEmpty()
            .filterNot { it.marks.isSkipped }
            .any { variant -> anyText(variant.root, found, test) }
    found[component] = drawn
    return drawn
}

/** The variant of the copy that hides [hidden] draws that layer, out of the items of lists. */
internal fun PenpotComponentGenerator.drawnByVariant(hidden: PenpotHiddenLayer): Boolean {
    val component: PenpotComponent = componentsByName[hidden.component] ?: return false
    val variant: PenpotVariant =
        component.variants.firstOrNull { it.properties == hidden.properties }
            ?: component.variants.singleOrNull()
            ?: return false
    fun drawn(shape: PenpotShape): Boolean =
        // The main keeps only the layers that it draws
        shape.children.any { child ->
            child.name.trim() == hidden.layer ||
                (!child.name.trim().endsWith(ListMark) && child.component == null && drawn(child))
        }
    return drawn(variant.root)
}
