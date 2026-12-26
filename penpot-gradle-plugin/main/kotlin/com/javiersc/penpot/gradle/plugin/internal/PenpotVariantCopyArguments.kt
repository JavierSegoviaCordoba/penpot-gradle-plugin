package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** If the composables of the [copies] can leave out the layers that they hide. */
internal fun PenpotVariantWriter.checkHiddenLayers(copies: List<PenpotShape>): Boolean {
    val required: List<String> =
        copies
            .filter { customMark(it) == null }
            .flatMap { copy ->
                copy.layers
                    .filter { it.isHidden }
                    .mapNotNull { layer ->
                        val component: String = layer.component ?: copy.component.orEmpty()
                        val optional: OptionalLayer =
                            generator.optionalLayer(component, layer.name.trim())
                        if (optional !is OptionalLayer.Required) return@mapNotNull null
                        "${copy.what()} hides `${layer.name}`, a layer of " +
                            "`$component`, which can't be optional, as " +
                            "${optional.reason}: show it, or add a variant without " +
                            "it to `$component`"
                    }
            }
            .distinct()
    required.forEach { problem(PenpotComponentRule.Overrides, it) }
    return required.isEmpty()
}

/** The layers that the [copy] hides, as `icon`, or `label` of `Inputs / button`. */
internal fun PenpotVariantWriter.hiddenNames(copy: PenpotShape): String =
    copy.layers
        .filter { it.isHidden }
        .map { layer ->
            "`${layer.name}`" + layer.component?.let { " of `$it`" }.orEmpty()
        }
        .distinct()
        .joinToString()

/**
 * The Boolean of each layer that the [copy] hides and has no parameter, as false, and of each one
 * hidden in its main that the copy shows, as true.
 */
internal fun PenpotVariantWriter.hiddenArguments(copy: PenpotShape): List<SlotArgument> =
    copy.layers
        .filter { (it.isHidden || it.isShown) && it.component == null }
        .mapNotNull { layer ->
            val optional: OptionalLayer =
                generator.optionalLayer(copy.component.orEmpty(), layer.name.trim())
            if (optional !is OptionalLayer.Flag) return@mapNotNull null
            SlotArgument(optional.parameter, "Boolean", "${layer.isShown}")
        }
        .distinctBy { it.name }

/**
 * The colors of the layers inside its component that the [copy] overrides, which its slot takes, as
 * `contentColor`; the other styles of those layers are a problem.
 */
internal fun PenpotVariantWriter.layerArguments(
    copy: PenpotShape,
    style: RootStyle,
): List<SlotArgument>? {
    val component: String = copy.component.orEmpty()
    val showsAll: Boolean = checkHiddenLayers(listOf(copy))
    val paddings: MutableList<SlotArgument> = mutableListOf()
    val changes: List<LayerChange> = generator.layerChanges(copy)
    val (passed: List<LayerChange>, raw: List<LayerChange>) = changes.partition { it.hasToken }
    val overrides: List<Pair<PenpotComponentRule, String>> =
        copy.layers.flatMap { layer ->
            val what = "`${layer.name}`, a layer of `$component`"
            val padding: PenpotShape? = layer.overrides
            val overridesPadding: Boolean =
                "layout-padding" in layer.touched && layer.name in style.paddingLayers
            if (padding != null && overridesPadding) {
                paddings +=
                    SlotArgument(
                        layerPaddingName(layer.name),
                        "PaddingValues",
                        paddingValues(
                            copy,
                            padding.padding,
                            PaddingKeys,
                            "padding",
                            padding.tokens,
                        ),
                    )
            }
            // A layer with the corners of the root that keeps its own in the copy
            val keepsCorners: Boolean =
                layer.name in style.shapeLayers &&
                    "radius-group" !in layer.touched &&
                    layer.overrides?.radius?.isNotEmpty() == true &&
                    !generator.followsShape(copy, layer, style, isTouched = false)
            val own: List<PenpotLayerStyle> = raw.filter { it.layer === layer }.map { it.style }
            val withoutToken: List<String> =
                listOfNotNull(
                    own.map { it.group }
                        .filter { it in layer.touched }
                        .takeIf { it.isNotEmpty() }
                        ?.joinToString { "`$it`" }
                        ?.let { "overrides $it of $what" },
                    layer.size
                        ?.takeIf {
                            own.any { it.group == PenpotComponents.SizeGroup }
                        }
                        ?.let {
                            "gives the size ${it.designNumber()} to $what, which is " +
                                layer.mainSize?.designNumber().orEmpty()
                        },
                    layer.stroke
                        ?.takeIf { PenpotLayerStyle.Stroke in own }
                        ?.let {
                            "gives the stroke ${it.width.designNumber()} to $what, which is " +
                                it.mainWidth.designNumber()
                        },
                )
            val corners =
                "keeps the corners of $what, which follows the corners of the root, " +
                    "while it gives the root others"
            withoutToken.map { PenpotComponentRule.Tokens to it } +
                listOf(PenpotComponentRule.Overrides to corners).filter { keepsCorners }
        }
    overrides.forEach { (rule, what) ->
        problem(
            rule,
            "${copy.what()} $what: apply a token to it, reset it, or add a variant to " +
                "`$component`",
        )
    }
    val styles: List<SlotArgument> =
        passed
            .groupBy { it.name to it.style }
            .map { (layer, changed) ->
                val (name: String, style: PenpotLayerStyle) = layer
                val values: List<String> = changed.map {
                    changeValue(copy, it) ?: return null
                }
                // The layers with one name take one parameter
                if (values.distinct().size > 1 || changed.size < layersNamed(copy, name)) {
                    problem(
                        PenpotComponentRule.Names,
                        "${copy.prefix()}${PenpotLayerStyles.differ(component, name, style)}",
                    )
                    return null
                }
                SlotArgument(style.parameter(name), style.type, values.first())
            }
    if (overrides.isNotEmpty() || !showsAll) return null
    return (paddings + styles).sortedBy { it.name } +
        generator.layerColors(copy, style.contentColor).map { (layer, color) ->
            val value: String =
                tokenReference(
                    copy,
                    color.takeUnless { it.startsWith("#") },
                    PenpotTokenKind.Color,
                    "fill",
                ) {
                    "${copy.prefix()}the color $color of " +
                        (layer?.let { "its layer `$it`" } ?: "its texts and icons") +
                        " has no token: apply a color token to it"
                } ?: return null
            SlotArgument(layer?.let(::layerColorName) ?: ContentColor, "Color", value)
        }
}

/** How many layers that the component of a [copy] draws have a [name], out of its copies. */
internal fun PenpotVariantWriter.layersNamed(copy: PenpotShape, name: String): Int {
    fun count(shape: PenpotShape): Int =
        shape.children
            .filter { it.component == null && !it.isHidden }
            .sumOf { (if (it.name.trim() == name) 1 else 0) + count(it) }
    val component: PenpotComponent = generator.componentsByName.getValue(copy.component.orEmpty())
    return generator.variantOf(component, copy)?.root?.let(::count) ?: 0
}

/** The code of the token that a [copy] gives to a layer of its component. */
internal fun PenpotVariantWriter.changeValue(copy: PenpotShape, change: LayerChange): String? {
    val component: PenpotComponent = generator.componentsByName.getValue(copy.component.orEmpty())
    val stroke: PenpotStrokeOverride? = change.layer.stroke
    if (change.style == PenpotLayerStyle.Stroke) {
        writing.imports += PenpotComponentImports.DpType
        return if (stroke?.token == null) UnspecifiedDp
        else tokenReference(copy, stroke.token, PenpotTokenKind.Dp, "strokeWidth")
    }
    val values: PenpotShape = change.layer.overrides ?: return null
    fun dp(key: String): String? = tokenReference(copy, values.tokens[key], PenpotTokenKind.Dp, key)
    fun none(): String = "0.dp".also { writing.imports += PenpotComponentImports.Dp }
    return when (change.style) {
        PenpotLayerStyle.Width -> dp("width")
        PenpotLayerStyle.Height -> dp("height")
        PenpotLayerStyle.Spacing -> {
            val key: String = generator.gapKey(component, copy, change.layer)
            if (key in values.tokens) dp(key) else none()
        }
        PenpotLayerStyle.Padding ->
            paddingValues(copy, values.padding, PaddingKeys, "padding", values.tokens)
        PenpotLayerStyle.Shape ->
            designShape(values, where = copy)
                ?: "RectangleShape"
                    .also { writing.imports += PenpotComponentImports.RectangleShape }
        PenpotLayerStyle.Border -> {
            writing.imports += PenpotComponentImports.BorderStroke
            val border: JsonObject? = values.strokes.singleOrNull()
            if (border == null) {
                writing.imports += PenpotComponentImports.Color
                "BorderStroke(${none()}, Color.Transparent)"
            } else {
                borderStroke(copy, border, values.tokens, values.strokeWidthToken)
            }
        }
        PenpotLayerStyle.Text ->
            tokenReference(
                    copy,
                    values.tokens["typography"],
                    PenpotTokenKind.Typography,
                    "typography",
                )
                ?.let { text ->
                    val align: String = generator.alignment(values) ?: return@let text
                    writing.imports += PenpotComponentImports.TextAlign
                    "$text.copy(textAlign = $align)"
                }
        PenpotLayerStyle.Glow -> {
            val shadows: List<PenpotShadow> = values.shadows.filterNot(PenpotShadow::isInner)
            shadowList(values, shadows, inner = false, ofPicture = true)
        }
        PenpotLayerStyle.Color,
        PenpotLayerStyle.Stroke -> null
    }
}
