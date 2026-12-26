package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** How the composable of [component] leaves out its [layer], which a copy hides. */
internal fun PenpotComponentGenerator.optionalLayer(
    component: String,
    layer: String,
): OptionalLayer =
    optionalLayers.getOrPut(component to layer) { computeOptionalLayer(component, layer) }

internal fun PenpotComponentGenerator.computeOptionalLayer(
    component: String,
    layer: String,
): OptionalLayer {
    val target: PenpotComponent =
        componentsByName[component]
            ?: return OptionalLayer.Required("its component isn't in this Penpot file")
    // Written by hand, so only its code knows how
    if (target.marks.custom != null || target.variants.all { it.marks.isSkipped }) {
        return OptionalLayer.Nullable
    }
    target.marks.material?.let { material ->
        val mark: String = PenpotMarks.mark(PenpotMarks.Material, material.officialName)
        return OptionalLayer.Required("`$mark` always draws it")
    }
    val fieldLayers: Set<String> =
        when (target.marks.textField) {
            null,
            PenpotTextField.Code -> emptySet()
            else -> setOf(FieldValue, FieldPlaceholder, VisibilityLayer)
        }
    if (layer.lowercase() == FieldPlaceholder && FieldPlaceholder in fieldLayers) {
        // An example that only some copies have is hidden in the main, next to the value
        fun texts(shape: PenpotShape): List<PenpotShape> =
            (if (shape.type == "text") listOf(shape) else emptyList()) +
                shape.children.flatMap(::texts)
        fun PenpotVariant.has(name: String, isHidden: Boolean): Boolean =
            texts(root).any { it.name.trim().lowercase() == name && it.isHidden == isHidden }
        // A variant that hides both only draws its other layers
        val edited: List<PenpotVariant> =
            target.variants.filterNot { variant ->
                variant.has(FieldPlaceholder, isHidden = true) &&
                    variant.has(FieldValue, isHidden = true)
            }
        val isOptional: Boolean =
            edited.isNotEmpty() &&
                edited.all { variant ->
                    variant.has(FieldPlaceholder, isHidden = true) &&
                        variant.has(FieldValue, isHidden = false)
                }
        if (isOptional) return OptionalLayer.Nullable
    }
    if (layer.lowercase() in fieldLayers) {
        return OptionalLayer.Required("the text field needs it")
    }
    val name: String = layer.substringAfterLast(PathSeparator)
    val parent: String? = layer.substringBeforeLast(PathSeparator).takeIf { PathSeparator in layer }
    // Each layer with that name, and the board that it is in; the items of a list are examples
    fun found(board: PenpotShape): List<Pair<PenpotShape, PenpotShape>> =
        if (board.name.trim().endsWith(ListMark)) emptyList()
        else
            board.children.flatMap { child ->
                val isLayer: Boolean =
                    child.name.trim() == name && (parent == null || board.name.trim() == parent)
                listOf(child to board).filter { isLayer } + found(child)
            }
    val layers: List<List<Pair<PenpotShape, PenpotShape>>> =
        target.variants.map { found(it.root) }.filter { it.isNotEmpty() }
    return when {
        layers.isEmpty() -> OptionalLayer.Required("no variant has it")
        layers.any { it.size > 1 } ->
            OptionalLayer.Required("several layers have that name: rename them")
        layers.any { it.single().second.layout == "grid" && !it.single().first.isAbsolute } ->
            OptionalLayer.Required("it is a column of a grid")
        layers.any { (layers) -> croppingPhoto(layers.second) === layers.first } ->
            OptionalLayer.Required("it is the picture of its board: hide the board")
        layers.all { hasOwnParameter(it.single().first) } -> OptionalLayer.Nullable
        else -> {
            val shown: String = layer.removeSuffix(ListMark).removeSuffix(SlotMark).trim()
            OptionalLayer.Flag("show $shown".toCamelName())
        }
    }
}

/** [layer] is a parameter itself: a text, an icon, an image or a copy. */
internal fun PenpotComponentGenerator.hasOwnParameter(layer: PenpotShape): Boolean =
    !layer.name.trim().endsWith(SlotMark) &&
        !layer.name.trim().endsWith(ListMark) &&
        (layer.component != null ||
            layer.type == "text" ||
            isPicture(layer) ||
            croppingPhoto(layer) != null)

internal fun PenpotComponentGenerator.rootStyle(component: PenpotComponent): RootStyle =
    rootStyles.getOrPut(component.name) { computeRootStyle(component) }

/**
 * The style parameters of the root of [component]: the styles its variants have, and the ones its
 * copies override. A root that is a photo has none.
 */
internal fun PenpotComponentGenerator.computeRootStyle(component: PenpotComponent): RootStyle {
    val roots: List<PenpotShape> = component.variants.map { it.root }
    val isContainer: Boolean =
        roots.isNotEmpty() &&
            roots.all { root ->
                root.type in BoardTypes && root.fills.none { it.containsKey("image") }
            }
    if (!isContainer) return RootStyle()
    val overridden: Set<String> = overriddenGroups[component.name].orEmpty()
    val fills: List<JsonObject> = roots.flatMap { it.fills }
    val container: String? =
        when {
            fills.any { it.containsKey("gradient") } -> "Brush"
            fills.isNotEmpty() || "fill-group" in overridden -> "Color"
            else -> null
        }
    val shape: Boolean = roots.any { root ->
        root.type == "circle" || RadiusKeys.any { root.isSet(it, root.radius[it]) }
    }
    val strokes: List<JsonObject> = roots.flatMap { it.strokes }
    val isBorder: Boolean = strokes.none {
        it.containsKey("gradient") || it.containsKey(PenpotSideBorder.Key)
    }
    // A dashed or dotted stroke is a `BorderStroke` only for the copies that change it: each
    // variant draws it in its own style
    val border: Boolean =
        isBorder &&
            if ("stroke-group" in overridden) {
                strokes.all { it.strokeStyle == "solid" || it.isInnerDashes }
            } else {
                strokes.all { it.strokeStyle == "solid" } &&
                    (strokes.isNotEmpty() || fills.isNotEmpty() || shape)
            }
    val contentPadding: Boolean =
        roots.all { it.hasFlow } &&
            (roots.any { root -> PaddingKeys.any { root.isSet(it, root.padding[it]) } } ||
                "layout-padding" in overridden)
    // The gap between the layers, along the direction of a flex layout that spaces them by it
    val gapKey: String? =
        when (roots.map { it.flexDirection }.distinct().singleOrNull()) {
            "row" -> "columnGap"
            "column" -> "rowGap"
            else -> null
        }
    val spacing: String? = gapKey?.takeIf {
        // A root without layers has nothing to space
        roots.all { root ->
            root.hasFlow &&
                root.children.isNotEmpty() &&
                root.justifyContent in SpacedJustifications
        } &&
            (roots.any { root -> root.isSet(gapKey, root.gap[gapKey]) } ||
                "layout-gap" in overridden)
    }
    val overriddenShadows: List<PenpotShape> =
        copiesByComponent[component.name]
            .orEmpty()
            .filter { "shadow-group" in touched(it) }
            .mapNotNull { it.overrides }
    fun hasShadows(inner: Boolean): Boolean =
        (roots + overriddenShadows).any { shape ->
            shape.shadows.any { it.isInner == inner } || hasTokenShadow(shape, inner)
        }
    val hasContentColor: Boolean = roots.all { contentColors(it).size == 1 }
    val shapeLayers: List<String> =
        overriddenLayers(component, "radius-group") { root, layer ->
            root.type != "circle" &&
                layer.type != "circle" &&
                RadiusKeys.any { layer.tokens[it] != null } &&
                RadiusKeys.all { key ->
                    (layer.radius[key] ?: 0.0) == (root.radius[key] ?: 0.0) &&
                        layer.tokens[key] == root.tokens[key]
                }
        }
    val paddingLayers: List<String> =
        overriddenLayers(component, "layout-padding") { _, layer -> layer.hasFlow }
    return RootStyle(
        container = container,
        contentColor = hasContentColor,
        layerColors =
            copiesByComponent[component.name]
                .orEmpty()
                .flatMap { layerColors(it, hasContentColor) }
                .mapNotNull { it.layer }
                .distinct()
                .sorted(),
        border = border,
        shape = shape || "radius-group" in overridden || shapeLayers.isNotEmpty(),
        shapeLayers = shapeLayers,
        paddingLayers = paddingLayers,
        shadows = hasShadows(inner = false) || "shadow-group" in overridden,
        innerShadows = hasShadows(inner = true),
        spacing = spacing,
        contentPadding = contentPadding,
    )
}

/**
 * The layers of [component], by name, whose style [group] its copies override and that can take it
 * as a parameter: every layer with that name in its variants, outside their copies, is [eligible]
 * with the root of its variant.
 */
internal fun PenpotComponentGenerator.overriddenLayers(
    component: PenpotComponent,
    group: String,
    eligible: (root: PenpotShape, layer: PenpotShape) -> Boolean,
): List<String> {
    fun named(shape: PenpotShape, name: String): List<PenpotShape> =
        shape.children
            // A picture is painted by the component, with the corners of its copy
            .filter { it.component == null || isImage(it) }
            .flatMap { child ->
                listOfNotNull(child.takeIf { it.name == name }) +
                    if (child.component == null) named(child, name) else emptyList()
            }
    return copiesByComponent[component.name]
        .orEmpty()
        .flatMap { it.layers }
        .filter { group in it.touched }
        .map { it.name }
        .distinct()
        .filter { name ->
            val layers: List<Pair<PenpotShape, PenpotShape>> =
                component.variants.flatMap { variant ->
                    named(variant.root, name).map { variant.root to it }
                }
            layers.isNotEmpty() && layers.all { (root, layer) -> eligible(root, layer) }
        }
        .sorted()
}

internal fun PenpotComponentGenerator.isImage(shape: PenpotShape): Boolean =
    shape.component != null && shape.componentKind == PenpotComponentKind.Image

/**
 * The color tokens of the texts and the icons of one color in [shape], outside its copies, whose
 * content is the caller's; a text without a color token is a null.
 */
internal fun PenpotComponentGenerator.contentColors(shape: PenpotShape): Set<String?> = buildSet {
    fun collect(layer: PenpotShape) {
        when {
            layer.component != null ->
                if (layer.componentKind == PenpotComponentKind.Icon) {
                    layer.colors.singleOrNull()?.let(::add)
                }
            layer.type == "text" -> {
                add(layer.tokens["fill"])
                // The words in another color of the value of a field keep theirs
                layer.parts.forEach { add(it.tokens["fill"]) }
            }
            else -> layer.children.forEach(::collect)
        }
    }
    shape.children.forEach(::collect)
}
