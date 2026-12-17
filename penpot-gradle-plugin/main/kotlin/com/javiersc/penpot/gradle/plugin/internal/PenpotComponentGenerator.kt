package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig.Companion.isIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

internal data class PenpotComponentsConfig(
    val packageName: String,
    /** The theme name, as `Sample` for `SampleTheme`, which the components read the tokens from. */
    val themeName: String,
    /**
     * The components to generate, by Penpot name (`Inputs & controls / tag`) or by group (`Inputs &
     * controls`); all of them when it is empty.
     */
    val includes: List<String> = emptyList(),
    /**
     * The components not to generate nor report, by Penpot name or group, even if [includes] has
     * them.
     */
    val excludes: List<String> = emptyList(),
    /** The group of the icons, the first part of their Penpot names. */
    val iconsGroup: String = PenpotComponents.DefaultIconsGroup,
    /** The group of the images, the first part of their Penpot names. */
    val imagesGroup: String = PenpotComponents.DefaultImagesGroup,
    /**
     * The theme of Material 3, as `Material` of `Style`: the components with the mark `@material`
     * are the official ones in it, and the design in the others.
     */
    val material3Theme: PenpotThemeSelection? = null,
) {
    fun includes(name: String): Boolean = includes.isEmpty() || includes.any { name.isIn(it) }

    fun excludes(name: String): Boolean = excludes.any { name.isIn(it) }

    /** If the component with the Penpot name [name] is included and isn't excluded. */
    fun generates(name: String): Boolean = includes(name) && !excludes(name)

    /**
     * The theme of Material 3, or null if no generated component of [components] is an official one
     * in it.
     */
    fun material3ThemeOf(components: List<PenpotComponent>): PenpotThemeSelection? =
        material3Theme?.takeIf {
            components.any { component ->
                generates(component.name) &&
                    component.marks.material != null &&
                    component.variants.none { it.marks.isSkipped }
            }
        }

    companion object {
        /** If a Penpot name is [pattern], or is in the group [pattern]. */
        fun String.isIn(pattern: String): Boolean {
            val trimmed: String = pattern.trim()
            return this == trimmed || startsWith("$trimmed / ")
        }
    }
}

internal data class PenpotGeneratedFile(val fileName: String, val content: String)

/** The rules a Penpot component must follow to be generated. */
internal enum class PenpotComponentRule(val description: String) {
    Lists("lists need a container mark, as `trips[]`"),
    Names("parameters come from layer names, so they must be named"),
    Sizes("fixed sizes must be fill, hug or a sizing token"),
    Tokens("values must be bound to tokens"),
    Variants("variants are visual; pressed and hover are Compose behaviour"),
    Annotations("the marks of an annotation are valid, and the same in every variant"),
    Overrides("copies can't override the style of their component"),
    Icons("an icon has one color, the one of each copy, and one drawing"),
    Layers("vectors are icons or images"),
    Material("a component marked with `@material` has what the official one needs"),
    Layout("layers are in a layout, or at the edge or the center of their constraints"),
    Unsupported("not supported yet"),
}

/** Why a component is not generated: [message] says where and how to fix it. */
internal data class PenpotComponentViolation(
    val component: String,
    val rule: PenpotComponentRule,
    val message: String,
) {
    override fun toString(): String = "$component: $message"
}

internal data class PenpotGeneratedComponents(
    val files: List<PenpotGeneratedFile>,
    /** The Penpot names of the generated components. */
    val generated: List<String>,
    /** The Penpot names of the excluded components, which are not generated nor reported. */
    val excluded: List<String> = emptyList(),
    /**
     * The Penpot names of the components whose annotation, in every variant, has the line
     * `@codegen: skip`: they are not generated nor reported as violations.
     */
    val skipped: List<String> = emptyList(),
    /**
     * The Penpot names of the components written by hand, with the mark of the project in their
     * annotation, as `heatmap` for `@heatmap`.
     */
    val custom: Map<String, String> = emptyMap(),
    val violations: List<PenpotComponentViolation>,
    val warnings: List<String>,
    /** How the code reads each icon from the theme, as `icon.home`. */
    val icons: List<String> = emptyList(),
    /** How the code reads each image from the theme, as `image.google`. */
    val images: List<String> = emptyList(),
    /** The components that are an official one of Material 3 in its theme. */
    val officials: List<PenpotOfficialComponent> = emptyList(),
)

/**
 * Generates one file per Penpot component with a "dumb" composable: the texts, icons, images,
 * clicks, nested components, lists and the layers marked as slots are parameters, the variants are
 * enums, and every value reads a token of the generated theme. A component that breaks a
 * [PenpotComponentRule] is not generated, and [PenpotGeneratedComponents.violations] says why.
 *
 * The [drawings] are the icons and the images of the theme, which [PenpotDrawingGenerator] writes.
 */
internal class PenpotComponentGenerator(
    private val components: List<PenpotComponent>,
    private val tokens: PenpotTokens,
    private val config: PenpotComponentsConfig,
    private val drawings: PenpotDrawings = PenpotDrawings(),
) {

    private val theme: String = "${config.themeName.toPascalName()}Theme"

    private val tokensByName: Map<String, PenpotToken> =
        tokens.sets.values.flatten().associateBy { it.name }

    private val themes: PenpotThemes = PenpotThemes(tokens)

    /** The theme group that says if a component is the official one of Material 3. */
    private val material3Group: PenpotThemeGroup? = config.material3Theme?.let(themes::group)

    /**
     * The shadow token [name] is the theme's `ShadowLayers`, with its `drop` and `inner` lists, and
     * not a single `Shadow`.
     */
    private fun isShadowLayers(name: String): Boolean = name in themes.layeredShadows

    /**
     * The property [key] of a shape is drawn: its [value] isn't [nothing], as a padding of 0, or
     * its token is other than that in some theme, as the file only has the value of the active
     * ones.
     */
    private fun PenpotShape.isSet(key: String, value: Double?, nothing: Double = 0.0): Boolean =
        (value ?: nothing) != nothing || canDiffer(tokens[key], nothing)

    /** The [token] is other than [nothing] in some theme. A missing one is reported later. */
    private fun canDiffer(token: String?, nothing: Double = 0.0): Boolean =
        token != null && themes.canDiffer(token, nothing)

    /**
     * The shadow token of [shape] has drop or [inner] layers in some theme, and the ones of the
     * design don't say it: it is a token of several layers, or the design has no shadow.
     */
    private fun hasTokenShadow(shape: PenpotShape, inner: Boolean): Boolean {
        val token: String = shape.tokens["shadow"] ?: return false
        return (shape.shadows.isEmpty() || isShadowLayers(token)) &&
            themes.hasShadowLayers(token, inner)
    }

    /**
     * The fill of [shape] lets what is under it show through in some theme: its color token is
     * translucent, or a color of its gradient.
     */
    private fun hasTranslucentFill(shape: PenpotShape): Boolean {
        val token: String? = shape.tokens["fill"]
        fun JsonObject.opacity(): Double = (get("opacity") as? JsonPrimitive)?.doubleOrNull ?: 1.0
        return (token != null && themes.canBeTranslucent(token)) ||
            shape.fills.any { fill ->
                val gradient: JsonObject? = fill["gradient"] as? JsonObject
                val stops: List<JsonObject> =
                    (gradient?.get("stops") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                stops.any { it.opacity() * fill.opacity() < 1.0 }
            }
    }

    /**
     * The style groups that [copy] overrides, also with a token that has the value of its main in
     * the active themes and another one in others.
     */
    private fun touched(copy: PenpotShape): List<String> {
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

    private val componentsByName: Map<String, PenpotComponent> = components.associateBy { it.name }

    /**
     * The root style groups that copies override, by the name of their component, as `stroke-group`
     * for a copy with another border: the component takes them as parameters.
     */
    private val overriddenGroups: Map<String, Set<String>> by lazy {
        copiesByComponent.mapValues { (_, copies) ->
            copies.flatMap { copy -> touched(copy).filter { it in RootStyleGroups } }.toSet()
        }
    }

    /** The copies of each component inside the other components, by the name of its component. */
    private val copiesByComponent: Map<String, List<PenpotShape>> by lazy {
        val copies: MutableMap<String, MutableList<PenpotShape>> = mutableMapOf()
        fun collect(shape: PenpotShape) {
            val component: String? = shape.component
            if (component != null && shape.componentKind == PenpotComponentKind.Component) {
                copies.getOrPut(component, ::mutableListOf) += shape
            }
            shape.children.forEach(::collect)
        }
        components.forEach { component ->
            component.variants.forEach { variant -> variant.root.children.forEach(::collect) }
        }
        copies
    }

    /**
     * How a [copy] passes the colors of the layers inside its component that it overrides: the
     * `contentColor` of the component if it is the color of all its texts and icons and they have
     * one color in the copy, and else the color of each layer, by its name.
     */
    private fun layerColors(copy: PenpotShape, hasContentColor: Boolean): List<LayerColor> {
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
            layers
                .map { LayerColor(layer = it.name, color = it.color.orEmpty()) }
                .sortedBy { it.layer }
    }

    /**
     * The only layer of [board] if it is a picture with the proportion lock that covers it, in a
     * board that clips it, as a cropped photo: [board] is then drawn as the picture.
     */
    private fun croppingPhoto(board: PenpotShape): PenpotShape? {
        val child: PenpotShape = board.children.singleOrNull() ?: return null
        // A board that hugs its layer has its size: it doesn't crop it
        val hugs: Boolean =
            board.hasFlow && (board.horizontalSizing == "auto" || board.verticalSizing == "auto")
        if (hugs) return null
        if (!isPicture(child)) return null
        return child.takeIf { cropsTo(child, board) }
    }

    /** A photo, an image fill, or a copy of an icon or an image component. */
    private fun isPicture(shape: PenpotShape): Boolean =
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
    private fun cropsTo(shape: PenpotShape, board: PenpotShape): Boolean =
        (shape.proportionLock || shape in coverPictures) &&
            board.clipsContent &&
            shape.width >= board.width - SizeTolerance &&
            shape.height >= board.height - SizeTolerance

    /**
     * The copies of images that cover the board that clips them in a component, whose copies resize
     * them to cover their board when they resize it, as the photo of a thumbnail in a cover, and
     * never to another size: Penpot keeps a centered layer at its size, so each copy stretches it,
     * and the code crops it to the board, as with the proportion lock.
     */
    private val coverPictures: Set<PenpotShape> by lazy {
        coverPicturesByComponent.values.flatten().toSet()
    }

    /** The [coverPictures] of each component, by its name. */
    private val coverPicturesByComponent: Map<String, List<PenpotShape>> by lazy {
        components.associate { component ->
            component.name to
                buildList {
                    val resized: List<PenpotLayerOverride> =
                        copiesByComponent[component.name].orEmpty().flatMap { copy ->
                            copy.layers.filter { it.size != null }
                        }
                    val names: Set<String> =
                        resized.filter { it.covers }.map { it.name }.toSet() -
                            resized.filterNot { it.covers }.map { it.name }.toSet()
                    if (names.isEmpty()) return@buildList
                    fun collect(board: PenpotShape) {
                        board.children.forEach { child ->
                            if (child.component == null) collect(child)
                            else if (
                                child.name in names &&
                                    isPicture(child) &&
                                    board.clipsContent &&
                                    child.width >= board.width - SizeTolerance &&
                                    child.height >= board.height - SizeTolerance
                            ) {
                                add(child)
                            }
                        }
                    }
                    component.variants.forEach { collect(it.root) }
                }
        }
    }

    /** The layer [name] of [component] is one of its [coverPictures]. */
    private fun isCoverPicture(component: String, name: String): Boolean =
        coverPicturesByComponent[component].orEmpty().any { it.name == name }

    /**
     * The layers that a copy hides, by the name of the component that draws them: they are optional
     * in it.
     */
    private val hiddenLayers: Map<String, Set<String>> by lazy {
        val hidden: MutableMap<String, MutableSet<String>> = mutableMapOf()
        copiesByComponent.forEach { (component, copies) ->
            copies
                .flatMap { it.layers }
                .filter { it.isHidden }
                .forEach { layer ->
                    hidden.getOrPut(layer.component ?: component, ::mutableSetOf) +=
                        layer.name.trim()
                }
        }
        hidden
    }

    private val optionalLayers: MutableMap<Pair<String, String>, OptionalLayer> = mutableMapOf()

    /** How the composable of [component] leaves out its [layer], which a copy hides. */
    private fun optionalLayer(component: String, layer: String): OptionalLayer =
        optionalLayers.getOrPut(component to layer) { computeOptionalLayer(component, layer) }

    private fun computeOptionalLayer(component: String, layer: String): OptionalLayer {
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
        if (layer.lowercase() in fieldLayers) {
            return OptionalLayer.Required("the text field needs it")
        }
        // Each layer with that name, and the board that it is in; the items of a list are examples
        fun found(board: PenpotShape): List<Pair<PenpotShape, PenpotShape>> =
            if (board.name.trim().endsWith(ListMark)) emptyList()
            else
                board.children.flatMap { child ->
                    listOf(child to board).filter { child.name.trim() == layer } + found(child)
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
                val name: String = layer.removeSuffix(ListMark).removeSuffix(SlotMark).trim()
                OptionalLayer.Flag("show $name".toCamelName())
            }
        }
    }

    /** [layer] is a parameter itself: a text, an icon, an image or a copy. */
    private fun hasOwnParameter(layer: PenpotShape): Boolean =
        !layer.name.trim().endsWith(SlotMark) &&
            !layer.name.trim().endsWith(ListMark) &&
            (layer.component != null ||
                layer.type == "text" ||
                isPicture(layer) ||
                croppingPhoto(layer) != null)

    private val rootStyles: MutableMap<String, RootStyle> = mutableMapOf()

    private fun rootStyle(component: PenpotComponent): RootStyle =
        rootStyles.getOrPut(component.name) { computeRootStyle(component) }

    /**
     * The style parameters of the root of [component]: the styles its variants have, and the ones
     * its copies override. A root that is a photo has none.
     */
    private fun computeRootStyle(component: PenpotComponent): RootStyle {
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
        val solidStrokes: Boolean = roots.all { root ->
            root.strokes.all { stroke ->
                stroke.text("style").ifEmpty { "solid" } == "solid" &&
                    !stroke.containsKey("gradient")
            }
        }
        val border: Boolean =
            solidStrokes &&
                (roots.any { it.strokes.isNotEmpty() } ||
                    fills.isNotEmpty() ||
                    shape ||
                    "stroke-group" in overridden)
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
     * The layers of [component], by name, whose style [group] its copies override and that can take
     * it as a parameter: every layer with that name in its variants, outside their copies, is
     * [eligible] with the root of its variant.
     */
    private fun overriddenLayers(
        component: PenpotComponent,
        group: String,
        eligible: (root: PenpotShape, layer: PenpotShape) -> Boolean,
    ): List<String> {
        fun named(shape: PenpotShape, name: String): List<PenpotShape> =
            shape.children
                .filter { it.component == null }
                .flatMap { child ->
                    listOfNotNull(child.takeIf { it.name == name }) + named(child, name)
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

    /**
     * The color tokens of the texts and the icons of one color in [shape], outside its copies,
     * whose content is the caller's; a text without a color token is a null.
     */
    private fun contentColors(shape: PenpotShape): Set<String?> = buildSet {
        fun collect(layer: PenpotShape) {
            when {
                layer.component != null ->
                    if (layer.componentKind == PenpotComponentKind.Icon) {
                        layer.colors.singleOrNull()?.let(::add)
                    }
                layer.type == "text" -> add(layer.tokens["fill"])
                else -> layer.children.forEach(::collect)
            }
        }
        shape.children.forEach(::collect)
    }

    fun generate(): PenpotGeneratedComponents {
        val warnings: MutableList<String> = mutableListOf()
        val names: List<String> =
            components.map { it.name } + (drawings.icons + drawings.images).map { it.name }
        listOf("include" to config.includes, "exclude" to config.excludes).forEach {
            (function, patterns) ->
            patterns
                .filter { pattern -> names.none { it.isIn(pattern) } }
                .forEach { pattern ->
                    warnings += "`$function(\"$pattern\")` matches no Penpot component"
                }
        }

        val included: List<PenpotComponent> = components.filter { config.includes(it.name) }
        val (excluded: List<PenpotComponent>, selected: List<PenpotComponent>) =
            included.partition { config.excludes(it.name) }

        // A copy of a skipped component in another component is a slot, as any UI component
        val (skipped: List<PenpotComponent>, generating: List<PenpotComponent>) =
            selected.partition { component -> component.variants.all { it.marks.isSkipped } }
        val custom: Map<String, String> = buildMap {
            skipped.forEach { component -> component.marks.custom?.let { put(component.name, it) } }
        }

        val violations: MutableList<PenpotComponentViolation> = mutableListOf()
        // Its content isn't checked, but a wrong mark is one that nobody reads
        skipped.forEach { component ->
            annotationErrors(component).forEach {
                violations +=
                    PenpotComponentViolation(component.name, PenpotComponentRule.Annotations, it)
            }
        }
        val functionNames: Map<String, String> = functionNames(generating)
        val results: List<Pair<PenpotComponent, Generated>> = generating.mapNotNull { component ->
            val generation = ComponentGeneration(component, functionNames)
            val generated: Generated? = generation.generate()
            violations += generation.violations
            generated?.let { component to it }
        }

        val clashes: Set<String> =
            results.groupBy { it.second.functionName }.filterValues { it.size > 1 }.keys
        val files: MutableList<PenpotGeneratedFile> = mutableListOf()
        val generated: MutableList<String> = mutableListOf()
        val valid: Set<String> =
            results.filterNot { it.second.functionName in clashes }.map { it.first.name }.toSet()
        results.forEach { (component, result) ->
            val missing: Set<String> = result.uses - valid
            if (missing.isNotEmpty()) {
                violations +=
                    PenpotComponentViolation(
                        component = component.name,
                        rule = PenpotComponentRule.Layers,
                        message =
                            "it draws ${missing.joinToString { "`$it`" }}, which is not generated: " +
                                "fix its violations, or include it",
                    )
            } else if (result.functionName in clashes) {
                val others: String =
                    results
                        .filter { it.second.functionName == result.functionName }
                        .map { it.first.name }
                        .filterNot { it == component.name }
                        .joinToString { "`$it`" }
                violations +=
                    PenpotComponentViolation(
                        component = component.name,
                        rule = PenpotComponentRule.Names,
                        message =
                            "it is the composable `${result.functionName}`, as $others: rename one",
                    )
            } else {
                files += PenpotGeneratedFile("${result.functionName}.kt", result.content)
                generated += component.name
            }
        }
        if (results.any { (component, it) -> component.name in generated && it.hasIcon }) {
            files += iconFile()
        }
        val drawn: PenpotGeneratedDrawings = PenpotDrawingGenerator(drawings, config).generate()
        return PenpotGeneratedComponents(
            files = (files + drawn.files).sortedBy { it.fileName },
            generated = generated,
            excluded = excluded.map { it.name },
            skipped = skipped.map { it.name }.filterNot { it in custom } + drawn.skipped,
            custom = custom,
            violations = violations + drawn.violations,
            warnings = warnings,
            icons = drawn.icons,
            images = drawn.images,
            officials =
                results.filter { it.first.name in generated }.mapNotNull { it.second.official },
        )
    }

    /** The composable that draws the icons, as `SampleIcon`. */
    private val iconFunction: String = "${config.themeName.toPascalName()}Icon"

    /** The file of the [iconFunction], which the components and their callers use. */
    private fun iconFile(): PenpotGeneratedFile =
        PenpotGeneratedFile(
            fileName = "$iconFunction.kt",
            content =
                buildString {
                    appendLine(
                        "// Generated by the Penpot Gradle plugin for the Penpot icons. Do not edit it."
                    )
                    appendLine()
                    if (config.packageName.isNotBlank()) {
                        appendLine("package ${config.packageName}")
                        appendLine()
                    }
                    IconImports.forEach { appendLine("import $it") }
                    appendLine()
                    append(IconComposable.replace(IconFunction, iconFunction))
                },
        )

    /**
     * What is wrong in the marks of the annotations of [component]: the lines that aren't valid,
     * and else the marks that only some variants have.
     */
    private fun annotationErrors(component: PenpotComponent): List<String> {
        val variants: List<PenpotVariant> = component.variants
        fun List<PenpotVariant>.which(): String =
            if (size == 1) "the variant ${single().label()} has"
            else "the variants ${joinToString { it.label() }} have"
        val errors: Map<String, List<PenpotVariant>> =
            variants
                .flatMap { variant -> variant.marks.errors.map { it to variant } }
                .groupBy({ it.first }, { it.second })
        if (errors.isNotEmpty()) {
            return errors.map { (error, wrong) ->
                val where: String =
                    if (wrong.size == variants.size) ""
                    else wrong.joinToString(prefix = " (", postfix = ")") { it.label() }
                "$error$where"
            }
        }
        val all: List<String> = variants.flatMap { it.marks.marks }.distinct()
        return all.associateWith { mark -> variants.filter { mark in it.marks.marks } }
            .filterValues { it.size < variants.size }
            .map { (mark, having) ->
                "only ${having.which()} `$mark` in its annotation: add it to every variant, or " +
                    "remove it"
            }
    }

    /**
     * The composable name of each component, by its name: its name without its group, as `Segment`
     * for `Inputs & controls / segment`. Components with the same name take the last word of their
     * group as a prefix, as `AndroidSegment` for `Native · Android / segment`, except one that is
     * the only one outside a native group, which keeps it.
     */
    private fun functionNames(components: List<PenpotComponent>): Map<String, String> {
        val segments: Map<String, List<String>> = components.associate { component ->
            component.name to component.name.split(" / ").map(String::trim)
        }
        val plain: Map<String, String> = segments.mapValues { (_, parts) ->
            (if (parts.size > 1) parts.drop(1) else parts).joinToString(" ").toPascalName()
        }
        val names: MutableMap<String, String> = plain.toMutableMap()
        plain.entries
            .groupBy({ it.value }, { it.key })
            .filterValues { it.size > 1 }
            .forEach { (_, clashing) ->
                fun group(name: String): String? =
                    segments.getValue(name).takeIf { it.size > 1 }?.first()
                val outsideNative: List<String> = clashing.filter { name ->
                    group(name)?.words()?.none { it.equals("native", ignoreCase = true) } ?: true
                }
                val keeps: String? = outsideNative.singleOrNull()
                clashing
                    .filter { it != keeps }
                    .forEach { name ->
                        val prefix: String? = group(name)?.words()?.lastOrNull()?.toPascalName()
                        if (prefix != null) names[name] = prefix + plain.getValue(name)
                    }
            }
        return names
    }

    /** A composable, and the components whose generated code it [uses], as the enum of a cell. */
    private data class Generated(
        val functionName: String,
        val content: String,
        val uses: Set<String>,
        val hasIcon: Boolean,
        val official: PenpotOfficialComponent?,
    )

    // region model

    /**
     * A Kotlin argument, positional when [name] is null. Its value is a [call] when the variants
     * can share a part of it, as `type.body.copy(color = …)` with a color for each variant.
     */
    private data class Arg(val name: String?, val value: String = "", val call: Call? = null)

    /**
     * A call in the generated code: a layout with its [children], a text, an image, a slot... The
     * [modifiers] are calls too, chained on `Modifier` (or on the `modifier` parameter at the
     * root).
     */
    private data class Call(
        val function: String,
        val arguments: List<Arg> = emptyList(),
        val modifiers: List<Call> = emptyList(),
        val children: List<Call>? = null,
        /** The parameters of the lambda of the [children], as `index`. */
        val lambda: List<String> = emptyList(),
    )

    private enum class ParamKind {
        Variant,
        Value,
        Click,
        Slot,
        /**
         * A layer that a copy of the component hides, after `modifier`: what it shows, or null, the
         * default, without it; or if it is drawn, when nothing else says what it shows.
         */
        OptionalLayer,
        /**
         * How a click or a text field behaves, as `enabled`, after `modifier`, with the default of
         * Compose as [Param.default].
         */
        Behavior,
        /**
         * A style, after `modifier`, with the design's value as [Param.default]: of the root, the
         * weights of the `fr` columns of a grid, or the fraction of a progress track.
         */
        Style,
        /**
         * A layer marked as a slot, as `value()`, after the style, with the design's content as
         * [Param.default].
         */
        OptionalSlot,
    }

    /**
     * A parameter of the composable; [list] is the list it belongs to, for its type parameter, and
     * [default] its default value, as the design's style for a [ParamKind.Style].
     */
    private data class Param(
        val name: String,
        val type: String,
        val kind: ParamKind,
        val doc: String,
        val list: String? = null,
        val default: String? = null,
    )

    /**
     * A style parameter of a component's root, and the Penpot style group a copy overrides it with,
     * or the color of the layer named [layer], which a copy overrides.
     */
    private data class StyleParam(
        val name: String,
        val type: String,
        val group: String?,
        val layer: String? = null,
    )

    /**
     * How the theme paints a mask: with its [color], over its [background] and inside its [border],
     * which the [modifiers] of its board draw.
     */
    private class MaskPaint(
        val color: String,
        val background: String?,
        val border: String?,
        val modifiers: List<Call>,
    ) {
        /** The documentation of the image of the copy [shape]. */
        fun doc(shape: PenpotShape): String =
            "the image of `${shape.name}`, a mask, as `${shape.component}`: the theme " +
                "paints its opaque pixels with `$color`" +
                (background?.let { " over `$it`" } ?: "") +
                (border?.let { ", inside a border of `$it`" } ?: "") +
                ", so it gives only the shape, never the colors."
    }

    /** The [color] that a copy gives to a [layer], or to all the texts and icons without one. */
    private data class LayerColor(val layer: String?, val color: String)

    /**
     * The style parameters of a component's root, as Compose components take them, with the
     * design's values as defaults: its [container] color (`Color`, or `Brush` with a gradient), the
     * [contentColor] of its texts and icons, its [border], the [shape] of its corners, its drop
     * [shadows] and [innerShadows], the [spacing] between its layers along its flex direction, by
     * the gap key `rowGap` or `columnGap`, and its [contentPadding]. A copy that overrides one of
     * them passes it. The [layerColors] are the layers inside it whose color a copy overrides, the
     * [shapeLayers] the ones with the corners of the root that a copy gives the corners of its root
     * too, so they take [shape], and the [paddingLayers] the boards whose padding a copy overrides.
     */
    private data class RootStyle(
        val container: String? = null,
        val contentColor: Boolean = false,
        val layerColors: List<String> = emptyList(),
        val border: Boolean = false,
        val shape: Boolean = false,
        val shadows: Boolean = false,
        val innerShadows: Boolean = false,
        val spacing: String? = null,
        val contentPadding: Boolean = false,
        val shapeLayers: List<String> = emptyList(),
        val paddingLayers: List<String> = emptyList(),
    ) {
        val containerName: String = if (container == "Brush") "containerBrush" else "containerColor"

        val params: List<StyleParam> =
            listOfNotNull(
                container?.let { StyleParam(containerName, it, "fill-group") },
                StyleParam(ContentColor, "Color", null).takeIf { contentColor },
            ) +
                layerColors.map { layer ->
                    StyleParam(layerColorName(layer), "Color", null, layer = layer)
                } +
                listOfNotNull(
                    StyleParam("border", "BorderStroke?", "stroke-group").takeIf { border },
                    StyleParam("shape", "Shape", "radius-group").takeIf { shape },
                    StyleParam("shadows", "List<Shadow>", "shadow-group").takeIf { shadows },
                    StyleParam("innerShadows", "List<Shadow>", "shadow-group").takeIf {
                        innerShadows
                    },
                    StyleParam("spacing", "Dp", "layout-gap").takeIf { spacing != null },
                    StyleParam("contentPadding", "PaddingValues", "layout-padding").takeIf {
                        contentPadding
                    },
                ) +
                paddingLayers.map { layer ->
                    StyleParam(layerPaddingName(layer), "PaddingValues", null, layer = layer)
                }
    }

    private enum class Parent {
        Root,
        Row,
        Column,
        Box,
        /** The design's content of a slot, as `value()`: a lambda without the scope of a layout. */
        Slot,
    }

    /** An argument that a copy passes to its slot, as `null` for the `onClick` of a button. */
    private class SlotArgument(val name: String, val type: String, val value: String)

    /**
     * A copy of [component] that an item of a list draws, in its [layer], or the item itself if it
     * is null: the [values] that it gives to the parameters of its composable, null for one that
     * the code can't say, and the layers that it hides, as [hidden].
     */
    private class ItemCopy(
        val layer: String?,
        val component: String,
        val isIcon: Boolean,
        val values: Map<String, String?>,
        val hidden: String,
    )

    /**
     * The [board] of the cells of a code, copies of [component], which have a variant of [enum] for
     * each state, [active], [empty] and [filled], and a text, [character]. The design puts
     * [activeText] in the active cell and [emptyText] in the empty ones.
     */
    private class CodeCells(
        val board: PenpotShape,
        val component: String,
        val enum: String,
        val property: String,
        val active: String,
        val empty: String,
        val filled: String,
        val character: String,
        val activeText: String,
        val emptyText: String,
    ) {
        /**
         * The text of the active cell is its cursor: no character is in it yet, and an empty cell
         * doesn't have that text, as a `0` that both have to say that a digit goes there.
         */
        val hasCursor: Boolean = activeText.isNotEmpty() && activeText != emptyText
    }

    /** The style of a text, as `type.body.copy(color = …)`, and its [color]. */
    private data class TextStyleCall(val call: Call, val color: String)

    /** A text of the design, with its [style] and how it grows. */
    private class DrawnText(
        val shape: PenpotShape,
        val style: TextStyleCall,
        val lineArguments: List<Arg>,
    )

    /**
     * An icon of the design, with its color, its [size], as `size(…)`, and its [stroke], or null if
     * it is the one that its size gives it.
     */
    private class DrawnIcon(
        val shape: PenpotShape,
        val color: String,
        val size: List<Call>,
        val stroke: String?,
    )

    /**
     * Where a layer is along one axis of a board without layout, from its constraint: the
     * [alignment] of its edge, as `Start`, and what keeps it from being at it, the [distances] from
     * it, or the [constraint] that Penpot would name for where it is.
     */
    private class AxisPlacement(
        val alignment: String,
        val distances: List<Distance> = emptyList(),
        val constraint: String? = null,
    )

    /** How a composable leaves out a layer that a copy of its component hides. */
    private sealed interface OptionalLayer {
        /** Its parameter is null, as the `icon` of a link. */
        data object Nullable : OptionalLayer

        /** It has no parameter, so it has a Boolean one, [parameter], as `showEventDot`. */
        data class Flag(val parameter: String) : OptionalLayer

        /** It is always there, as [reason] says. */
        data class Required(val reason: String) : OptionalLayer
    }

    /** How far a layer is [from] an edge, as `left`, or the center of its board. */
    private class Distance(val value: Double, val from: String)

    /**
     * The [fill] of a progress track, which fills a fraction of the [available] size of the content
     * of the track along [horizontal]. [afterLayers] says if it is under other layers of its flow.
     */
    private class ProgressFill(
        val fill: PenpotShape,
        val horizontal: Boolean,
        val available: Double,
        val afterLayers: Boolean,
    )

    /** The [size] of the fill of a progress track along [horizontal]. */
    private class ProgressSize(val size: Call, val horizontal: Boolean)

    /** The size of a layer along one axis. */
    private sealed interface Extent {
        /** Fill: `weight(1f)`, `fillMaxWidth()` or `fillMaxHeight()`. */
        data class Fill(val call: Call) : Extent

        /** A size token. */
        data class Token(val reference: String) : Extent

        /**
         * The aspect ratio of a board with the proportion lock whose other axis fills, as
         * `aspectRatio(472f / 400f)`.
         */
        data class Ratio(val call: Call) : Extent

        /** Hug, the size of the component of a copy, or the size the caller gives the root. */
        data object Content : Extent
    }

    // endregion

    private inner class ComponentGeneration(
        private val component: PenpotComponent,
        private val functionNames: Map<String, String>,
    ) {

        private val functionName: String = functionNames.getValue(component.name)

        /** The private composables of a component that is an official one in some theme. */
        private val drawnName: String = "Drawn$functionName"
        private val officialName: String = "Material3$functionName"

        val violations: MutableList<PenpotComponentViolation> = mutableListOf()
        private val imports: MutableSet<String> = sortedSetOf()

        /** The private declarations that the composable uses, after it. */
        private val helpers: MutableSet<String> = linkedSetOf()

        /** It draws an icon, or its caller does in a list, with the [iconFunction]. */
        private var hasIcon: Boolean = false

        private val propertyNames: List<String> =
            component.variants.flatMap { it.properties.keys }.distinct()

        private val style: RootStyle = rootStyle(component)

        /**
         * The fill of the root is translucent in some variant, or in a copy that overrides it: they
         * all draw the same `shadows` parameter.
         */
        private val hasTranslucentRoot: Boolean by lazy {
            component.variants.any { hasTranslucentFill(it.root) } ||
                copiesByComponent[component.name]
                    .orEmpty()
                    .mapNotNull { it.overrides }
                    .any(::hasTranslucentFill)
        }

        /** What the annotation of the component says, as `@clickable: button`. */
        private val marks: PenpotMarks = component.marks

        /** The components whose generated code this one uses. */
        private val uses: MutableSet<String> = mutableSetOf()

        /** The property that says if a variant is selected, and its values that do. */
        private val selectedValues: Pair<String, List<String>>? =
            propertyNames.firstNotNullOfOrNull { property ->
                val values: List<String> =
                    component.variants.mapNotNull { it.properties[property] }.distinct()
                val on: List<String> = values.filter { it.trim().lowercase() in SelectedValues }
                if (on.isEmpty() || on.size == values.size) null else property to on
            }

        /**
         * The variants that are selected, as `state == SegmentState.Active`: the values `selected`,
         * `active`, `checked`, `on`, `true` or `yes` of a property that has other values.
         */
        private val selected: String? = selectedValues?.let { (property, values) ->
            values.joinToString(" || ") {
                "${parameterName(property)} == ${enumName(property)}.${entryName(it)}"
            }
        }

        private fun isSelected(variant: PenpotVariant): Boolean =
            selectedValues?.let { (property, values) -> variant.properties[property] in values }
                ?: false

        private fun enumName(property: String): String = "$functionName${property.toPascalName()}"

        private fun parameterName(property: String): String = property.toCamelName()

        private fun entryName(value: String): String = value.toPascalName()

        private fun violation(rule: PenpotComponentRule, message: String) {
            violations += PenpotComponentViolation(component.name, rule, message)
        }

        fun generate(): Generated? {
            checkName()
            checkVariants()
            checkMarks()
            if (violations.isNotEmpty()) return null

            val builds: List<VariantBuild> =
                component.variants.map { variant ->
                    VariantBuild(variant).apply { build() }
                }
            val messages: Map<String, List<VariantBuild>> =
                builds
                    .flatMap { build -> build.problems.map { it to build } }
                    .groupBy({ it.first.second }, { it.second })
                    .mapValues { (_, inVariants) -> inVariants.distinct() }
            val rules: Map<String, PenpotComponentRule> =
                builds.flatMap { it.problems }.associate { it.second to it.first }
            messages.forEach { (message, inVariants) ->
                val where: String =
                    if (inVariants.size == builds.size || builds.size == 1) ""
                    else inVariants.joinToString(prefix = " (", postfix = ")") { it.label }
                violation(rules.getValue(message), "$message$where")
            }
            if (marks.shadowFromImage && builds.none { it.usesImageColor }) {
                violation(
                    PenpotComponentRule.Annotations,
                    "the annotation has `${PenpotMarks.mark(PenpotMarks.ShadowFromImage)}`, and " +
                        "the component has no drop shadow nor gradient: add one, in the color of " +
                        "an example photo, or remove the mark",
                )
            }
            if (violations.isNotEmpty()) return null

            val photo: String? =
                builds
                    .firstNotNullOfOrNull { it.imagePhoto?.takeIf { _ -> it.usesImageColor } }
                    ?.name
            val params: List<Param> =
                mergeParams(builds)?.map { param ->
                    if (param.name != photo) param
                    else
                        param.copy(
                            doc =
                                "${param.doc.removeSuffix(".")}; its most vivid color is the color " +
                                    "of the shadows and glows of the component."
                        )
                } ?: return null
            val body: String =
                renderClickSources(builds) + renderImageColor(builds) + renderBody(builds)
            val component: PenpotMaterial3Component? = marks.material
            val official: PenpotMaterial3Call? =
                if (component == null) null else official(component, builds, params) ?: return null
            return Generated(
                functionName = functionName,
                content = file(params, body, official),
                uses = uses,
                hasIcon = hasIcon,
                official = component?.let { officialComponent(it, builds) },
            )
        }

        private fun checkName() {
            when {
                functionName.isEmpty() ->
                    violation(
                        PenpotComponentRule.Names,
                        "the name `${component.name}` has no letters: rename it",
                    )
                functionName.first().isDigit() ->
                    violation(
                        PenpotComponentRule.Names,
                        "`$functionName` starts with a number: rename it in Penpot",
                    )
            }
        }

        private fun checkVariants() {
            val variants: List<PenpotVariant> = component.variants
            if (variants.size > 1 && variants.any { it.properties.isEmpty() }) {
                violation(
                    PenpotComponentRule.Names,
                    "${variants.size} components have this name: rename them, or make them " +
                        "variants of one component",
                )
                return
            }
            variants
                .filter { it.properties.keys != propertyNames.toSet() }
                .forEach { variant ->
                    violation(
                        PenpotComponentRule.Variants,
                        "the variant ${variant.label()} doesn't have the properties " +
                            "${propertyNames.joinToString { "`$it`" }}: add the ones it lacks",
                    )
                }
            variants
                .groupBy { it.properties }
                .filterValues { it.size > 1 }
                .keys
                .forEach { properties ->
                    violation(
                        PenpotComponentRule.Variants,
                        "${properties.entries.joinToString { "${it.key}=${it.value}" }} is two " +
                            "variants: change a property of one, or delete it",
                    )
                }
            variants.forEach { variant ->
                variant.properties.forEach { (property, value) ->
                    if (value.trim().lowercase() in InteractionStates) {
                        violation(
                            PenpotComponentRule.Variants,
                            "the variant `$property=$value` is an interaction state: Compose " +
                                "handles pressed, hover and focus, remove it",
                        )
                    }
                }
            }
            propertyNames.forEach { property ->
                val parameter: String = parameterName(property)
                if (parameter.isEmpty() || parameter.first().isDigit()) {
                    violation(
                        PenpotComponentRule.Names,
                        "the variant property `$property` is not a valid parameter name: rename " +
                            "it, starting with a letter",
                    )
                }
                variants
                    .mapNotNull { it.properties[property] }
                    .distinct()
                    .groupBy(::entryName)
                    .forEach { (entry, values) ->
                        if (entry.isEmpty() || entry.first().isDigit()) {
                            violation(
                                PenpotComponentRule.Names,
                                "the variant `$property=${values.first()}` is not a valid enum " +
                                    "entry: start it with a letter",
                            )
                        } else if (values.size > 1) {
                            violation(
                                PenpotComponentRule.Names,
                                "the variants ${values.joinToString { "`$property=$it`" }} are " +
                                    "the same enum entry `$entry`: rename one",
                            )
                        }
                    }
            }
        }

        /** The marks of the annotation are valid, and what they say can be generated. */
        private fun checkMarks() {
            val variants: List<PenpotVariant> = component.variants
            val errors: List<String> = annotationErrors(component)
            errors.forEach { violation(PenpotComponentRule.Annotations, it) }
            if (errors.isNotEmpty()) return

            marks.material?.let { material ->
                if (material3Group == null) {
                    violation(
                        PenpotComponentRule.Material,
                        "it is `${PenpotMarks.mark(PenpotMarks.Material, material.officialName)}`, " +
                            "and the build doesn't say in which theme, nor has Material 3: add " +
                            "`material3(themeGroup = \"…\", theme = \"…\")` to `components {}` in " +
                            "`penpot {}`, with one of ${themes.groupNames}, or remove the mark",
                    )
                }
            }
            marks.notClickable.forEach(::checkNotClickable)
            val clickable: PenpotClickable? = marks.clickable
            if (clickable == null && variants.any { "click" in it.root.interactions }) {
                violation(
                    PenpotComponentRule.Annotations,
                    "the root board has a click interaction, and the component isn't clickable: add " +
                        "the line `@clickable`, or `@clickable: button`, to its annotation, or " +
                        "remove the interaction",
                )
            }
            val needsSelection: Boolean =
                clickable != null && (clickable.isSelectable || clickable.isToggleable)
            if (needsSelection && selected == null) {
                val mark: String = PenpotMarks.mark(PenpotMarks.Clickable, clickable.value)
                violation(
                    PenpotComponentRule.Annotations,
                    "it is `$mark`, which is selected or not, and no variant says it: add a " +
                        "variant property with the values `selected=yes` and `selected=no`, or " +
                        "another value of `${PenpotMarks.mark(PenpotMarks.Clickable)}`",
                )
            }
        }

        /** `@not-clickable: action` names a copy of a clickable component. */
        private fun checkNotClickable(name: String) {
            val mark: String = PenpotMarks.mark(PenpotMarks.NotClickable, name)
            fun layers(shape: PenpotShape, inList: Boolean): List<Pair<PenpotShape, Boolean>> =
                shape.children.flatMap { child ->
                    val isItem: Boolean = inList || shape.name.trim().endsWith(ListMark)
                    listOf(child to isItem) + layers(child, isItem)
                }
            val found: List<Pair<PenpotShape, Boolean>> =
                component.variants
                    .flatMap { layers(it.root, inList = false) }
                    .filter { it.first.name.trim() == name }
            val target: PenpotShape? = found.firstOrNull { it.first.component != null }?.first
            val error: String? =
                when {
                    found.isEmpty() ->
                        "there is no layer `$name`: write the name of the copy that isn't clicked, " +
                            "or remove the line"
                    target == null ->
                        "the layer `$name` isn't a copy of a component, so it isn't clicked: remove " +
                            "the line"
                    componentsByName[target.component]?.marks?.clickable == null ->
                        "the copy `$name` is of `${target.component}`, which isn't `@clickable`: " +
                            "remove the line"
                    found.any { it.second } ->
                        "the copy `$name` is an item of a list, which the caller draws: remove the " +
                            "line"
                    else -> null
                }
            if (error != null) {
                violation(
                    PenpotComponentRule.Annotations,
                    "the annotation has `$mark`, and $error",
                )
            }
        }

        // region official components

        /**
         * The call to the official [material] component with the parameters of this one, or null
         * with the violations of what it needs and this one lacks, or has and it can't show.
         */
        private fun official(
            material: PenpotMaterial3Component,
            builds: List<VariantBuild>,
            params: List<Param>,
        ): PenpotMaterial3Call? {
            val mark: String = PenpotMarks.mark(PenpotMarks.Material, material.officialName)
            val before: Int = violations.size
            fun problem(message: String) {
                violation(PenpotComponentRule.Material, "it is `$mark`, $message")
            }

            if (material.needsContainer && style.container != "Color") {
                problem(
                    if (style.container == null) {
                        "whose background is a color: apply a color token to the fill of the root"
                    } else {
                        "whose background is a color, and the root has a gradient: use a color token"
                    }
                )
            }
            val lists: List<String> = params.mapNotNull { it.list }.distinct()
            if (material.needsList && lists.size != 1) {
                problem(
                    "whose content is the items of one list, and it has ${lists.size}: name the " +
                        "board of its items as a list, as `items$ListMark`"
                )
            }
            if (material.clickable != null && marks.clickable != material.clickable) {
                problem(
                    "which is clicked as a `${material.clickable.value}`: add the line " +
                        "`${PenpotMarks.mark(PenpotMarks.Clickable, material.clickable.value)}`"
                )
            }
            fun checkLayer(name: String?, what: String, drawn: (VariantBuild) -> Set<String>) {
                val without: List<VariantBuild> = builds.filter {
                    name != null && name !in drawn(it)
                }
                if (without.isNotEmpty()) {
                    problem("which has $what: name its layer `$name`${without.where(builds)}")
                }
            }
            checkLayer(material.icon, "an icon") { it.drawnIcons.keys }
            checkLayer(material.text, "a text") { it.drawnTexts.keys }
            val indicators: Map<VariantBuild, String?> =
                if (material.indicator == null) emptyMap()
                else
                    builds
                        .filter { isSelected(it.variant) }
                        .associateWith { it.fillOf(material.indicator) }
            val withoutIndicator: List<VariantBuild> =
                indicators.filterValues { it == null }.keys.toList()
            if (withoutIndicator.isNotEmpty()) {
                problem(
                    "which has a color behind the icon when it is selected: name its board " +
                        "`${material.indicator}`, with a color token as its fill" +
                        withoutIndicator.where(builds)
                )
            }
            // What it would not show is not dropped in silence
            params
                .filter { it.isContent && it.list == null }
                .filterNot { it.name == material.icon || it.name == material.text }
                .forEach { param ->
                    problem(
                        "which has no place for the layer of `${param.name}`: remove the layer, or " +
                            "the mark"
                    )
                }
            if (violations.size > before) return null

            return when (material) {
                PenpotMaterial3Component.NavigationBar ->
                    PenpotNavigationBarCall(
                        containerColor = style.containerName,
                        items = params.first { it.list != null && it.kind == ParamKind.Value }.name,
                        item = params.first { it.list != null && it.kind == ParamKind.Slot }.name,
                    )
                PenpotMaterial3Component.NavigationBarItem -> {
                    val icons: List<DrawnIcon> = builds.map {
                        it.drawnIcons.getValue(material.icon.orEmpty())
                    }
                    val texts: List<DrawnText> = builds.map {
                        it.drawnTexts.getValue(material.text.orEmpty())
                    }
                    val indicator: String = indicators.values.filterNotNull().first()
                    PenpotNavigationBarItemCall(
                        selected = selected.orEmpty(),
                        iconFunction = iconFunction,
                        icon = material.icon.orEmpty(),
                        iconStroke =
                            if (icons.all { it.stroke == null }) null
                            else {
                                if (icons.any { it.stroke == null }) imports += Imports.DpType
                                value(icons.map { it.stroke ?: "Dp.Unspecified" })
                            },
                        iconColor = value(icons.map { it.color }),
                        iconModifier =
                            if (icons.all { it.size.isEmpty() }) null
                            else
                                value(
                                    icons.map { icon ->
                                        (listOf("Modifier") + icon.size.map { it.inline() })
                                            .joinToString(".")
                                    }
                                ),
                        label = material.text.orEmpty(),
                        labelColor = value(texts.map { it.style.color }),
                        labelStyle = value(texts.map { it.style.withoutColor() }),
                        labelArguments = lineArguments(texts),
                        indicatorColor = value(builds.map { indicators[it] ?: indicator }),
                        styles = setOf("contentColor").filter { style.contentColor }.toSet(),
                    )
                }
            }
        }

        /** The variants of a problem, as ` (`state=active`)`, or nothing if it is in all. */
        private fun List<VariantBuild>.where(builds: List<VariantBuild>): String =
            if (size == builds.size) "" else joinToString(prefix = " (", postfix = ")") { it.label }

        /** A layer that the caller fills, as a text, and not a style nor how it behaves. */
        private val Param.isContent: Boolean
            get() =
                when (kind) {
                    ParamKind.Value,
                    ParamKind.Slot,
                    ParamKind.OptionalLayer,
                    ParamKind.OptionalSlot -> true
                    ParamKind.Click -> name != "onClick"
                    ParamKind.Style -> style.params.none { it.name == name }
                    ParamKind.Variant,
                    ParamKind.Behavior -> false
                }

        /** The style of a text whose color is an argument of the official component. */
        private fun TextStyleCall.withoutColor(): String {
            val arguments: List<Arg> = call.arguments.filterNot { it.name == "color" }
            return if (arguments.isEmpty()) call.function.removeSuffix(".copy")
            else call.copy(arguments = arguments).inline()
        }

        /** How the text of each variant grows, as `maxLines = 1`. */
        private fun lineArguments(texts: List<DrawnText>): List<String> {
            val defaults: Map<String, String> =
                mapOf(
                    "maxLines" to "Int.MAX_VALUE",
                    "softWrap" to "true",
                    "overflow" to "TextOverflow.Clip",
                )
            return texts
                .flatMap { text -> text.lineArguments.mapNotNull { it.name } }
                .distinct()
                .map { name ->
                    val values: List<String> = texts.map { text ->
                        text.lineArguments.firstOrNull { it.name == name }?.text()
                            ?: defaults.getValue(name).also {
                                if (name == "overflow") imports += Imports.TextOverflow
                            }
                    }
                    "$name = ${value(values)}"
                }
        }

        /** The tokens of the design that the official [material] component doesn't take. */
        private fun officialComponent(
            material: PenpotMaterial3Component,
            builds: List<VariantBuild>,
        ): PenpotOfficialComponent {
            val used: Set<String?> =
                builds
                    .flatMap { build ->
                        val root: PenpotShape = build.variant.root
                        val icon: DrawnIcon? = build.drawnIcons[material.icon]
                        val text: PenpotShape? = build.drawnTexts[material.text]?.shape
                        listOf(
                            root.tokens["fill"].takeIf { material.needsContainer },
                            text?.tokens?.get("typography"),
                            text?.tokens?.get("fill"),
                            icon?.shape?.tokens?.get("width"),
                            icon?.shape?.tokens?.get("height"),
                            material.indicator
                                ?.takeIf { isSelected(build.variant) }
                                ?.let { build.layerOf(it)?.tokens?.get("fill") },
                        ) + icon?.shape?.colors.orEmpty()
                    }
                    .toSet()
            return PenpotOfficialComponent(
                component = component.name,
                official = material.officialName,
                unusedTokens =
                    builds
                        .flatMap { build -> build.allLayers() }
                        // The tokens of a copy are the ones of its component
                        .filter { layer ->
                            layer.component == null ||
                                layer.componentKind == PenpotComponentKind.Icon
                        }
                        .flatMap { it.tokens.values + it.colors.filterNot { it.startsWith("#") } }
                        .distinct()
                        .filterNot { it in used }
                        .sorted(),
            )
        }

        // endregion

        // region parameters

        /**
         * What the [copies] of the items of a list change, as `, a copy of `Inputs / link` with
         * `contentColor = color.ink``, or empty: the items of the design are examples, so it says
         * what only some of them have.
         */
        private fun itemsDoc(copies: List<ItemCopy>): String =
            copies
                .groupBy { it.layer to it.component }
                .map { (key, same) ->
                    val (layer: String?, component: String) = key
                    fun inSome(has: (ItemCopy) -> Boolean): String =
                        if (same.all(has)) "" else " in some of them"
                    val values: List<String> =
                        same
                            .flatMap { it.values.keys }
                            .distinct()
                            .map { name ->
                                val options: List<String?> =
                                    same
                                        .filter { name in it.values }
                                        .map { it.values[name] }
                                        .distinct()
                                val value: String = options.joinToString("` or `")
                                // A shadow without a token is too long for a line of documentation
                                val isLong: Boolean =
                                    null in options ||
                                        options.size > MaxItemValues ||
                                        value.length > MaxItemValueLength
                                (if (isLong) "its own `$name`" else "`$name = $value`") +
                                    inSome { name in it.values }
                            }
                    val hidden: String =
                        same
                            .map { it.hidden }
                            .filter { it.isNotEmpty() }
                            .distinct()
                            .joinToString()
                            .let { names ->
                                if (names.isEmpty()) ""
                                else ", without $names" + inSome { it.hidden.isNotEmpty() }
                            }
                    val drawn: String =
                        if (same.first().isIcon) "drawn by [$iconFunction]"
                        else "a copy of `$component`"
                    val with: String =
                        if (values.isEmpty()) "" else " with ${values.joinToString(" and ")}"
                    when {
                        values.isEmpty() && hidden.isEmpty() -> ""
                        layer != null -> ", its `$layer` $drawn$with$hidden"
                        values.isEmpty() -> hidden
                        else -> ", $drawn$with$hidden"
                    }
                }
                .distinct()
                .joinToString("")

        private fun mergeParams(builds: List<VariantBuild>): List<Param>? {
            val variantParams: List<Param> = propertyNames.map { property ->
                Param(
                    name = parameterName(property),
                    type = enumName(property),
                    kind = ParamKind.Variant,
                    doc = "the `$property` variant.",
                )
            }
            val merged: MutableMap<String, Param> = linkedMapOf()
            variantParams.forEach { merged[it.name] = it }
            var valid = true
            builds.forEach { build ->
                build.params.forEach { param ->
                    val previous: Param? = merged[param.name]
                    if (previous == null) {
                        merged[param.name] = param
                    } else if (previous.type != param.type || previous.kind != param.kind) {
                        val what: String =
                            if (previous.kind == ParamKind.Variant) "the variant property"
                            else "`${previous.type}` in another variant"
                        violation(
                            PenpotComponentRule.Names,
                            "the layer `${param.name}` of ${build.label} is a `${param.type}` " +
                                "parameter, and $what has the same name: rename one",
                        )
                        valid = false
                    }
                }
            }
            // The design's value of a parameter that has one, as the weights of the columns
            builds
                .flatMap { it.paramDefaults.keys }
                .distinct()
                .forEach { name ->
                    val param: Param = merged[name] ?: return@forEach
                    val design: String = builds.firstNotNullOf { it.paramDefaults[name] }
                    merged[name] =
                        param.copy(default = value(builds.map { it.paramDefaults[name] ?: design }))
                }
            // The caller draws the items of a list, so it gives them what the design does
            builds
                .flatMap { it.itemCopies.keys }
                .distinct()
                .forEach { name ->
                    val param: Param = merged[name] ?: return@forEach
                    val copies: List<ItemCopy> = builds.flatMap { it.itemCopies[name].orEmpty() }
                    val doc: String = param.doc.removeSuffix(".") + itemsDoc(copies) + "."
                    merged[name] = param.copy(doc = doc)
                }
            // The design's content of each slot marked with `()`, in every variant
            builds
                .flatMap { it.slotDefaults.keys }
                .distinct()
                .forEach { name ->
                    val param: Param = merged[name] ?: return@forEach
                    merged[name] =
                        param.copy(default = slotDefault(builds.map { it.slotDefaults[name] }))
                }
            if ("modifier" in merged) {
                violation(PenpotComponentRule.Names, "a layer is named `modifier`: rename it")
                valid = false
            }
            style.params.forEach { param ->
                if (param.name in merged) {
                    violation(
                        PenpotComponentRule.Names,
                        "a layer is named `${param.name}`, as the style parameter of the root: " +
                            "rename it",
                    )
                    valid = false
                }
            }
            if (!valid) return null
            style.params.forEach { param ->
                when (param.type) {
                    "Dp" -> imports += Imports.DpType
                    "List<Shadow>" -> imports += Imports.Shadow
                }
                merged[param.name] =
                    Param(
                        name = param.name,
                        type = param.type,
                        kind = ParamKind.Style,
                        doc =
                            param.layer?.let { layer ->
                                val what: String = if (param.type == "Color") "color" else "padding"
                                "the $what of `$layer`, the design's by default."
                            } ?: styleDoc(param.name),
                        default =
                            value(
                                builds.map { build ->
                                    build.styleDefaults[param.name]
                                        // A variant without the layer doesn't draw its color
                                        ?: builds
                                            .takeIf { param.layer != null }
                                            ?.firstNotNullOfOrNull { it.styleDefaults[param.name] }
                                        ?: styleFallback(param.name)
                                }
                            ),
                    )
            }
            val order: List<ParamKind> = ParamKind.entries
            return merged.values.sortedBy { order.indexOf(it.kind) }
        }

        private fun styleDoc(name: String): String =
            when (name) {
                "containerColor" -> "the color of the background, the design's by default."
                "containerBrush" -> "the brush of the background, the design's by default."
                "contentColor" -> "the color of the texts and icons, the design's by default."
                "border" -> "the stroke, the design's by default, or null without one."
                "shape" -> "the shape of the corners, the design's by default."
                "shadows" ->
                    if (marks.shadowFromImage) {
                        "the drop shadows, the top one first, the design's by default, in the most " +
                            "vivid color of the photo once it is read, each one with its opacity."
                    } else {
                        "the drop shadows, the top one first, the design's by default."
                    }
                "innerShadows" -> "the inner shadows, the top one first, the design's by default."
                "spacing" -> "the space between the layers, the design's by default."
                else -> "the padding inside the component, the design's by default."
            }

        /** The default of a style that a variant doesn't have, as a background without fill. */
        private fun styleFallback(name: String): String =
            when (name) {
                "containerColor" -> "Color.Transparent"
                "containerBrush" ->
                    "SolidColor(Color.Transparent)"
                        .also {
                            imports += Imports.SolidColor
                        }
                "border" -> "null"
                "shape" -> "RectangleShape".also { imports += Imports.RectangleShape }
                "contentColor" -> "Color.Unspecified"
                "shadows",
                "innerShadows" -> "emptyList()"
                "spacing" -> "0.dp".also { imports += Imports.Dp }
                else -> "PaddingValues(0.dp)".also { imports += Imports.Dp }
            }

        // endregion

        // region rendering

        /** The interaction source of each click whose press is drawn by another layer. */
        /**
         * `imageColor`, the most vivid color of the photo, read once for its drop shadows and its
         * gradients, only in the variants that draw them.
         */
        private fun renderImageColor(builds: List<VariantBuild>): String {
            val using: List<VariantBuild> = builds.filter { it.usesImageColor }
            val photo: String = using.firstNotNullOfOrNull { it.imagePhoto }?.name ?: return ""
            imports += listOf(Imports.Composable, Imports.Color, Imports.Painter)
            imports += "com.materialkolor.palette.rememberPainterThemeColor"
            helpers += RememberImageColor
            val read = "rememberImageColor($photo)"
            if (using.size == builds.size) return "    val $ImageColor: Color = $read\n"
            val condition: String =
                using.joinToString(" || ") { build ->
                    val test: String =
                        build.variant.properties.entries.joinToString(" && ") { (property, value) ->
                            "${parameterName(property)} == ${enumName(property)}.${entryName(value)}"
                        }
                    if (using.size > 1 && build.variant.properties.size > 1) "($test)" else test
                }
            return "    val $ImageColor: Color = if ($condition) $read else Color.Transparent\n"
        }

        private fun renderClickSources(builds: List<VariantBuild>): String = buildString {
            val sources: Map<String, String> =
                builds.flatMap { it.clickSources.entries }.associate { it.key to it.value }
            if (sources.isEmpty()) return@buildString
            imports += listOf(Imports.InteractionSource, Imports.Remember)
            sources.forEach { (name, source) ->
                appendLine("    val $name: MutableInteractionSource =")
                appendLine("        ${source}remember { MutableInteractionSource() }")
            }
        }

        private fun renderBody(builds: List<VariantBuild>): String {
            val roots: List<Call> = builds.map { requireNotNull(it.root) }
            val merged: Call? =
                if (roots.all { it.sameShape(roots.first()) }) merge(roots) else null
            return buildString {
                if (merged != null) {
                    renderCall(merged, indent = "    ", isRoot = true)
                } else {
                    appendLine("    ${whenHeader()} {")
                    builds.forEachIndexed { index, build ->
                        append("        ${branch(build.variant, index == builds.lastIndex)} -> ")
                        renderCall(
                            requireNotNull(build.root),
                            indent = "        ",
                            isRoot = true,
                            inline = true,
                        )
                    }
                    appendLine("    }")
                }
            }
        }

        private fun whenHeader(): String =
            if (propertyNames.size == 1) "when (${parameterName(propertyNames.single())})"
            else "when"

        private fun branch(variant: PenpotVariant, isLast: Boolean): String =
            if (propertyNames.size == 1) {
                val property: String = propertyNames.single()
                "${enumName(property)}.${entryName(variant.properties.getValue(property))}"
            } else if (isLast) {
                "else"
            } else {
                variant.properties.entries.joinToString(" && ") { (property, value) ->
                    "${parameterName(property)} == ${enumName(property)}.${entryName(value)}"
                }
            }

        /** One value per variant, as a `when` if they differ. */
        private fun value(values: List<String>): String {
            if (values.distinct().size == 1) return values.first()
            val variants: List<PenpotVariant> = component.variants
            return if (propertyNames.size == 1) {
                val branches: String =
                    variants.indices
                        .groupBy { values[it] }
                        .entries
                        .joinToString("; ") { (value, indexes) ->
                            indexes.joinToString { branch(variants[it], isLast = false) } +
                                " -> $value"
                        }
                "${whenHeader()} { $branches }"
            } else {
                val branches: String =
                    variants.indices.joinToString("; ") { index ->
                        "${branch(variants[index], index == variants.lastIndex)} -> ${values[index]}"
                    }
                "when { $branches }"
            }
        }

        /**
         * The default of a slot marked with `()`: a lambda with the design's content of each
         * variant, one call if they can share it, else a `when` of the variant, empty in the
         * variants without the layer.
         */
        private fun slotDefault(calls: List<Call?>): String {
            val present: List<Call> = calls.filterNotNull()
            val variants: List<PenpotVariant> = component.variants
            val body: String = buildString {
                if (present.size == calls.size && present.all { it.sameShape(present.first()) }) {
                    renderCall(merge(present), indent = "        ")
                } else {
                    appendLine("        ${whenHeader()} {")
                    calls.forEachIndexed { index, call ->
                        val isLast: Boolean = index == calls.lastIndex
                        append("            ${branch(variants[index], isLast)} -> ")
                        if (call == null) appendLine("{}")
                        else renderCall(call, indent = "            ", inline = true)
                    }
                    appendLine("        }")
                }
            }
            return "{\n$body    }"
        }

        private fun Call.sameShape(other: Call): Boolean =
            function == other.function &&
                arguments.map { it.name } == other.arguments.map { it.name } &&
                modifiers.size == other.modifiers.size &&
                modifiers.zip(other.modifiers).all { (a, b) -> a.sameShape(b) } &&
                (children == null) == (other.children == null) &&
                children.orEmpty().size == other.children.orEmpty().size &&
                children.orEmpty().zip(other.children.orEmpty()).all { (a, b) -> a.sameShape(b) }

        private fun merge(calls: List<Call>): Call {
            val first: Call = calls.first()
            return first.copy(
                arguments =
                    first.arguments.indices.map { index ->
                        val arguments: List<Arg> = calls.map { it.arguments[index] }
                        val nested: List<Call> = arguments.mapNotNull { it.call }
                        val name: String? = first.arguments[index].name
                        if (
                            nested.size == arguments.size &&
                                nested.all { it.sameShape(nested.first()) }
                        ) {
                            Arg(name = name, call = merge(nested))
                        } else {
                            Arg(name = name, value = value(arguments.map { it.text() }))
                        }
                    },
                modifiers =
                    first.modifiers.indices.map { i -> merge(calls.map { it.modifiers[i] }) },
                children =
                    first.children?.indices?.map { i ->
                        merge(calls.map { requireNotNull(it.children)[i] })
                    },
            )
        }

        private fun StringBuilder.renderCall(
            call: Call,
            indent: String,
            isRoot: Boolean = false,
            inline: Boolean = false,
        ) {
            if (!inline) append(indent)
            val chain: List<String> = call.modifiers.map { it.inline() }
            val base: String = if (isRoot) "modifier" else "Modifier"
            val modifier: List<String>? =
                when {
                    chain.isEmpty() && isRoot -> listOf("modifier = modifier")
                    chain.isEmpty() -> null
                    chain.size == 1 -> "modifier = $base.${chain.single()}".lines()
                    else ->
                        listOf("modifier =", "    $base") +
                            chain.flatMap { part -> ".$part".lines().map { "        $it" } }
                }
            val leading: List<Arg> =
                call.arguments.filter { it.name == null || it.name in LeadingArguments }
            val trailing: List<Arg> = call.arguments - leading.toSet()
            val count: Int = leading.size + trailing.size + if (modifier != null) 1 else 0
            val inlineArguments: String = (leading + trailing).joinToString { it.inline() }
            when {
                count == 0 -> {
                    append(call.function)
                    if (call.children == null) append("()")
                }
                modifier == null && inlineArguments.length <= InlineLength ->
                    append("${call.function}($inlineArguments)")
                else -> {
                    appendLine("${call.function}(")
                    leading.forEach { appendLine("$indent    ${it.inline()},") }
                    if (modifier != null) {
                        modifier.dropLast(1).forEach { appendLine("$indent    $it") }
                        appendLine("$indent    ${modifier.last()},")
                    }
                    trailing.forEach { appendLine("$indent    ${it.inline()},") }
                    append("$indent)")
                }
            }
            val children: List<Call>? = call.children
            if (children != null) {
                val lambda: String =
                    if (call.lambda.isEmpty()) "" else call.lambda.joinToString(postfix = " ->")
                appendLine(if (lambda.isEmpty()) " {" else " { $lambda")
                children.forEach { child -> renderCall(child, "$indent    ") }
                append("$indent}")
            }
            appendLine()
        }

        private fun Arg.text(): String = call?.inline() ?: value

        private fun Arg.inline(): String = if (name == null) text() else "$name = ${text()}"

        private fun Call.inline(): String = "$function(${arguments.joinToString { it.inline() }})"

        private fun file(
            params: List<Param>,
            body: String,
            official: PenpotMaterial3Call?,
        ): String {
            official?.let { imports += it.imports }
            imports += Imports.Composable
            imports += Imports.Modifier
            params.forEach { param -> imports += typeImports(param.type) }
            val lists: List<String> = params.mapNotNull { it.list }.distinct()
            val typeParameters: Map<String, String> =
                lists.withIndex().associate { (index, list) ->
                    list to if (lists.size == 1) "T" else "T${index + 1}"
                }
            fun Param.kotlinType(): String =
                list?.let { type.replace(TypeParameter, typeParameters.getValue(it)) } ?: type
            return buildString {
                appendLine(
                    "// Generated by the Penpot Gradle plugin from the Penpot component `${component.name}`. " +
                        "Do not edit it."
                )
                appendLine()
                if (config.packageName.isNotBlank()) {
                    appendLine("package ${config.packageName}")
                    appendLine()
                }
                imports.forEach { appendLine("import $it") }
                appendLine()
                propertyNames.forEach { property ->
                    appendLine(
                        "/** The `$property` variants of [$functionName], as Penpot names them. */"
                    )
                    appendLine("public enum class ${enumName(property)} {")
                    component.variants
                        .mapNotNull { it.properties[property] }
                        .distinct()
                        .forEach { appendLine("    ${entryName(it)},") }
                    appendLine("}")
                    appendLine()
                }
                // Required, modifier, optional and the content slot, as Compose components
                val trailing: Param? =
                    params
                        .filter {
                            it.kind == ParamKind.Slot ||
                                it.kind == ParamKind.OptionalSlot ||
                                (it.kind == ParamKind.OptionalLayer && "@Composable" in it.type)
                        }
                        .singleOrNull()
                        ?.takeIf { it.kind != ParamKind.OptionalLayer }
                val optionalKinds: Set<ParamKind> =
                    setOf(
                        ParamKind.OptionalLayer,
                        ParamKind.Behavior,
                        ParamKind.Style,
                        ParamKind.OptionalSlot,
                    )
                val (optional: List<Param>, required: List<Param>) =
                    params.filter { it != trailing }.partition { it.kind in optionalKinds }
                val theme: PenpotThemeSelection? = config.material3Theme.takeIf { official != null }
                fun doc(param: Param) {
                    val unused: Boolean =
                        official != null &&
                            param.name in style.params.map { it.name } &&
                            param.name !in official.styles
                    val note: String = if (unused) " Not used in `${theme?.theme}`." else ""
                    appendLine(" * @param ${param.name.removeSurrounding("`")} ${param.doc}$note")
                }
                fun declaration(param: Param) {
                    val default: String = param.default?.let { " = $it" }.orEmpty()
                    appendLine("    ${param.name}: ${param.kotlinType()}$default,")
                }
                appendLine("/**")
                appendLine(" * The Penpot component `${component.name}`.")
                if (official != null && theme != null) {
                    appendLine(" *")
                    appendLine(
                        " * In the `${theme.theme}` theme of `${theme.group}` it is the " +
                            "`${marks.material?.officialName}` of Material 3, and the design in the " +
                            "others."
                    )
                }
                appendLine(" *")
                required.forEach(::doc)
                appendLine(" * @param modifier the modifier of the component's root layer.")
                optional.forEach(::doc)
                trailing?.let(::doc)
                appendLine(" */")
                appendLine("@Composable")
                val generics: String =
                    if (typeParameters.isEmpty()) ""
                    else typeParameters.values.joinToString(prefix = "<", postfix = "> ")
                appendLine("public fun $generics$functionName(")
                required.forEach(::declaration)
                appendLine("    modifier: Modifier = Modifier,")
                optional.forEach(::declaration)
                trailing?.let(::declaration)
                appendLine(") {")
                if (official == null) {
                    append(body)
                    appendLine("}")
                } else {
                    val all: List<Param> = required + optional + listOfNotNull(trailing)
                    val styles: Set<String> = style.params.map { it.name }.toSet()
                    val officialParams: List<Param> = all.filter { param ->
                        when (param.kind) {
                            ParamKind.Variant ->
                                official.body.contains("${param.name} ==") ||
                                    official.body.contains("when (${param.name})")
                            ParamKind.Style ->
                                param.name !in styles || param.name in official.styles
                            else -> true
                        }
                    }
                    append(implementations(all, officialParams))
                    appendLine("}")
                    fun implementation(
                        doc: String,
                        name: String,
                        params: List<Param>,
                        body: String,
                    ) {
                        appendLine()
                        appendLine("/** $doc */")
                        appendLine("@Composable")
                        appendLine("private fun $generics$name(")
                        appendLine("    modifier: Modifier,")
                        params.forEach { appendLine("    ${it.name}: ${it.kotlinType()},") }
                        appendLine(") {")
                        append(body)
                        appendLine("}")
                    }
                    implementation(
                        doc = "[$functionName] as the official `${marks.material?.officialName}`.",
                        name = officialName,
                        params = officialParams,
                        body = official.body,
                    )
                    implementation(
                        doc = "[$functionName] as it is drawn in Penpot.",
                        name = drawnName,
                        params = all,
                        body = body,
                    )
                }
                helpers.forEach { helper ->
                    appendLine()
                    append(helper)
                }
            }
        }

        /** The implementation of each theme, so another one has its own without a new API. */
        private fun implementations(all: List<Param>, official: List<Param>): String {
            val group: PenpotThemeGroup = requireNotNull(material3Group)
            val enum: String = group.enumName(config.themeName.toPascalName())
            val (materials: List<PenpotTheme>, others: List<PenpotTheme>) =
                group.themes.partition { it.name == config.material3Theme?.theme }
            return buildString {
                appendLine("    when ($theme.${group.parameter}) {")
                listOf(
                        Triple(materials, officialName, official),
                        Triple(others, drawnName, all),
                    )
                    .filter { (themes, _, _) -> themes.isNotEmpty() }
                    .forEach { (themes, name, params) ->
                        val entries: String =
                            themes.joinToString(",\n        ") { "$enum.${it.entryName}" }
                        appendLine("        $entries ->")
                        appendLine("            $name(")
                        appendLine("                modifier = modifier,")
                        params.forEach { appendLine("                ${it.name} = ${it.name},") }
                        appendLine("            )")
                    }
                appendLine("    }")
            }
        }

        // endregion

        /** The composable of one variant, and what keeps it from being generated. */
        private inner class VariantBuild(val variant: PenpotVariant) {

            val label: String = variant.label()
            val params: MutableList<Param> = mutableListOf()
            val problems: MutableList<Pair<PenpotComponentRule, String>> = mutableListOf()
            var root: Call? = null

            /** The texts and the icons that are parameters, by parameter. */
            val drawnTexts: MutableMap<String, DrawnText> = mutableMapOf()
            val drawnIcons: MutableMap<String, DrawnIcon> = mutableMapOf()

            /** The design's value of each style parameter of the root in this variant. */
            val styleDefaults: MutableMap<String, String> = mutableMapOf()

            /**
             * The design's value of the parameters that have one in this variant, as the `fr` of
             * `columnWeights`, by parameter.
             */
            val paramDefaults: MutableMap<String, String> = mutableMapOf()

            /** The weight of the layer of each `fr` column of a grid, as `columnWeights[0]`. */
            private val columnWeights: MutableMap<PenpotShape, String> = mutableMapOf()

            /** The size of each fill of a progress track, as `fillMaxWidth(progress)`. */
            private val progressSizes: MutableMap<PenpotShape, ProgressSize> = mutableMapOf()

            /** The fills of a progress track that were reported, so their size isn't again. */
            private val reportedFills: MutableSet<PenpotShape> = mutableSetOf()

            /**
             * The interaction sources of the clicks whose press is drawn over the content, by name,
             * with what they are before a remembered one, as `interactionSource ?: `.
             */
            val clickSources: MutableMap<String, String> = mutableMapOf()

            /** The design's content of each slot marked with `()` in this variant, by parameter. */
            val slotDefaults: MutableMap<String, Call> = mutableMapOf()

            /** The copies that the items of each list draw, by the parameter of the item. */
            val itemCopies: MutableMap<String, List<ItemCopy>> = mutableMapOf()

            /** The layers marked as slots, as `value()`, whose size is the caller's. */
            private val slotLayers: MutableSet<PenpotShape> = mutableSetOf()

            /** The layers that a copy hides whose parameter is null without them. */
            private val nullableLayers: MutableSet<PenpotShape> = mutableSetOf()

            /** When a layer that a copy hides is drawn, as `icon != null`. */
            private val conditions: MutableMap<PenpotShape, String> = mutableMapOf()

            private val paramLayers: MutableMap<String, String> = mutableMapOf()

            /** The copies reported as neither a list nor different parameters, once. */
            private val repeatedCopies: MutableSet<PenpotShape> = mutableSetOf()

            /**
             * The editable texts of a text field: its `value` and its `placeholder`. The ones of a
             * code are in its cells.
             */
            private val hasTexts: Boolean =
                marks.textField != null && marks.textField != PenpotTextField.Code
            private val valueLayer: PenpotShape? =
                if (hasTexts) textLayer(variant.root, FieldValue) else null
            private val placeholderLayer: PenpotShape? =
                if (hasTexts) textLayer(variant.root, FieldPlaceholder) else null

            private val isPassword: Boolean = marks.textField == PenpotTextField.Password

            /** The copy of a text field that a password without its own `value` hides. */
            private val passwordCopy: PenpotShape? =
                if (isPassword && valueLayer == null && placeholderLayer == null) {
                    copies(variant.root)
                        .filter { copy ->
                            val field: PenpotTextField? =
                                componentsByName[copy.component]?.marks?.textField
                            field != null &&
                                field != PenpotTextField.Password &&
                                field != PenpotTextField.Code
                        }
                        .singleOrNull()
                } else null

            /** The layer that shows and hides the text of a password. */
            private val visibilityLayer: PenpotShape? =
                if (isPassword) {
                    layers(variant.root).firstOrNull {
                        it.name.trim().equals(VisibilityLayer, ignoreCase = true)
                    }
                } else null

            /** The cells of a code. */
            private var codeCells: CodeCells? = null

            private fun layers(shape: PenpotShape): List<PenpotShape> =
                shape.children.flatMap { listOf(it) + layers(it) }

            /** The root and every layer inside, but the ones of the copies. */
            fun allLayers(): List<PenpotShape> = listOf(variant.root) + layers(variant.root)

            /** The only layer named [name]. */
            fun layerOf(name: String): PenpotShape? =
                layers(variant.root).singleOrNull { it.name.trim().equals(name, ignoreCase = true) }

            /** The color token of the fill of the layer [name], or null without one. */
            fun fillOf(name: String): String? {
                val layer: PenpotShape = layerOf(name) ?: return null
                val token: String = layer.tokens["fill"] ?: return null
                return tokenReference(layer, token, TokenKind.Color, "fill")
            }

            /** The copies of UI components in [shape]. */
            private fun copies(shape: PenpotShape): List<PenpotShape> =
                layers(shape).filter {
                    it.component != null && it.componentKind == PenpotComponentKind.Component
                }

            private fun textLayer(shape: PenpotShape, name: String): PenpotShape? =
                shape.children.firstNotNullOfOrNull { child ->
                    when {
                        child.component != null -> null
                        child.type == "text" ->
                            child.takeIf { it.name.trim().equals(name, ignoreCase = true) }
                        else -> textLayer(child, name)
                    }
                }

            private fun styleDefault(name: String, value: () -> String) {
                if (name !in styleDefaults) styleDefaults[name] = value()
            }

            fun build() {
                checkTextField()
                root = node(variant.root, Parent.Root, parentShape = null)
                if (marks.shadowFromImage) root = root?.let(::shadowsFromImage)
            }

            /**
             * The photo whose color its drop shadows and gradients take, with `@shadow-from-image`.
             */
            var imagePhoto: Param? = null

            /** Its drop shadows or gradients take the color of [imagePhoto]. */
            var usesImageColor: Boolean = false

            /**
             * The drop shadows of [root], of a component marked with `@shadow-from-image`, in the
             * most vivid color of its photo, the only `Painter` parameter, `imageColor`; or null
             * with a violation, without a single photo, or with a drop shadow without a token.
             */
            private fun shadowsFromImage(root: Call): Call? {
                val mark: String = PenpotMarks.mark(PenpotMarks.ShadowFromImage)
                val photos: List<Param> = params.filter {
                    it.list == null && it.type.removeSuffix("?") == "Painter"
                }
                val photo: Param =
                    photos.singleOrNull()
                        ?: run {
                            problem(
                                PenpotComponentRule.Annotations,
                                if (photos.isEmpty()) {
                                    "the annotation has `$mark`, and the component has no photo " +
                                        "nor copy of an image to take the color of its shadows " +
                                        "and glows from: add one, or remove the mark"
                                } else {
                                    "the annotation has `$mark`, and the component has the " +
                                        "photos ${photos.joinToString(" and ") { "`${it.name}`" }}: " +
                                        "keep one, to take the color of its shadows and glows from"
                                },
                            )
                            return null
                        }
                imagePhoto = photo
                var hasShadows = false
                fun Call.colored(): Call {
                    val isShadows: Boolean =
                        function in DropShadowsFunctions &&
                            arguments.getOrNull(1)?.value == "shadows"
                    if (isShadows) hasShadows = true
                    return copy(
                        arguments =
                            if (!isShadows) arguments
                            else
                                arguments.mapIndexed { index, arg ->
                                    if (index == 1)
                                        arg.copy(value = "shadows.inImageColor($ImageColor)")
                                    else arg
                                },
                        modifiers = modifiers.map { it.colored() },
                        children = children?.map { it.colored() },
                    )
                }
                val colored: Call = root.colored()
                // A variant without drop shadows, as `effect=none`, doesn't read the color
                val drawsShadows: Boolean =
                    variant.root.shadows.any { !it.isInner } ||
                        hasTokenShadow(variant.root, inner = false)
                // Its color is the photo's, so it can be raw, as a negative spread needs it to be
                if (hasShadows && drawsShadows) {
                    usesImageColor = true
                    imports += listOf(Imports.Color, Imports.Shadow)
                    helpers += ShadowsInImageColor
                }
                return colored
            }

            private fun problem(rule: PenpotComponentRule, message: String) {
                problems += rule to message
            }

            private fun PenpotShape.what(): String =
                when {
                    this === variant.root -> "the root ${if (type == "frame") "board" else type}"
                    component != null -> "the copy `$name`"
                    type == "frame" -> "board `$name`"
                    else -> "$type `$name`"
                }

            private fun PenpotShape.prefix(): String = "${what()}: "

            // region parameters

            /** A parameter named after [shape], or null if its name can't be one. */
            private fun param(
                shape: PenpotShape,
                type: String,
                kind: ParamKind,
                doc: String,
                name: String = shape.name,
                list: String? = null,
                checkLayerName: Boolean = true,
                default: String? = null,
            ): String? {
                val parameter: String = name.toCamelName()
                val layerName: String =
                    shape.name.trim().removeSuffix(ListMark).removeSuffix(SlotMark).trim()
                val generic: Boolean =
                    checkLayerName && (GenericName.matches(layerName) || layerName.contains(" / "))
                when {
                    // The name of a root is the one of its component
                    generic && shape === variant.root -> {
                        problem(
                            PenpotComponentRule.Names,
                            "the root board is a photo, so its parameter has no name: put the " +
                                "photo in a layer inside it, named as its parameter, as `photo`",
                        )
                        return null
                    }
                    generic -> {
                        problem(
                            PenpotComponentRule.Names,
                            "${shape.what()} has a generic name: name it as its parameter, as " +
                                "`${exampleName(shape)}`",
                        )
                        return null
                    }
                    parameter.isEmpty() || parameter.first().isDigit() -> {
                        problem(
                            PenpotComponentRule.Names,
                            "${shape.what()} is not a valid parameter name: rename it, starting with a " +
                                "letter",
                        )
                        return null
                    }
                }
                val previous: String? = paramLayers.put(parameter, shape.name)
                if (previous != null) {
                    if (shape in repeatedCopies) return null
                    problem(
                        PenpotComponentRule.Names,
                        "the layers `$previous` and `${shape.name}` are the same parameter " +
                            "`$parameter`: rename one",
                    )
                    return null
                }
                if (
                    shape in nullableLayers && (kind == ParamKind.Value || kind == ParamKind.Slot)
                ) {
                    conditions[shape] = "$parameter != null"
                    params +=
                        Param(
                            name = parameter,
                            type = if (kind == ParamKind.Slot) "($type)?" else "$type?",
                            kind = ParamKind.OptionalLayer,
                            doc = "${doc.removeSuffix(".")}, or null without it.",
                            default = "null",
                        )
                    return parameter
                }
                params +=
                    Param(
                        name = parameter,
                        type = type,
                        kind = kind,
                        doc = doc,
                        list = list,
                        default = default,
                    )
                return parameter
            }

            /** A parameter of Compose that a click or a text field also takes, as `enabled`. */
            private fun behavior(
                shape: PenpotShape,
                name: String,
                type: String,
                default: String,
                doc: String,
            ): String? =
                param(
                    shape,
                    type = type,
                    kind = ParamKind.Behavior,
                    doc = doc,
                    name = name,
                    checkLayerName = false,
                    default = default,
                )

            private fun exampleName(shape: PenpotShape): String =
                when {
                    shape.component != null -> shape.component.substringAfterLast(" / ").trim()
                    shape.type == "text" -> "title"
                    else -> "photo"
                }

            // endregion

            // region nodes

            private fun node(shape: PenpotShape, parent: Parent, parentShape: PenpotShape?): Call? {
                if (shape !== variant.root) checkOptional(shape)
                val call: Call? =
                    when {
                        shape !== variant.root && shape.name.trim().endsWith(SlotMark) ->
                            markedSlot(shape, parent, parentShape)
                        shape === visibilityLayer ->
                            layer(shape, parent, parentShape)?.let { visibilityToggle(shape, it) }
                        else -> layer(shape, parent, parentShape)
                    }
                val condition: String =
                    conditions[shape] ?: croppingPhoto(shape)?.let(conditions::get) ?: return call
                // Nothing is drawn without it, so it has no space, nor a gap
                return call?.let { Call("if ($condition)", children = listOf(it)) }
            }

            /** Makes [shape] optional if a copy of the component hides it: see [hiddenLayers]. */
            private fun checkOptional(shape: PenpotShape) {
                val name: String = shape.name.trim()
                if (name !in hiddenLayers[component.name].orEmpty()) return
                when (val optional: OptionalLayer = optionalLayer(component.name, name)) {
                    OptionalLayer.Nullable -> nullableLayers += shape
                    is OptionalLayer.Flag ->
                        param(
                                shape,
                                type = "Boolean",
                                kind = ParamKind.OptionalLayer,
                                doc = "if `$name` is drawn, as in the design by default.",
                                name = optional.parameter,
                                default = "true",
                            )
                            ?.let { conditions[shape] = it }
                    // The copy that hides it reports it
                    is OptionalLayer.Required -> Unit
                }
            }

            /**
             * A layer marked as a slot, as `value()`: a `value: @Composable () -> Unit` parameter
             * whose default is what the layer generates without the mark, as a list board is marked
             * with `[]`. The caller decides its content and its size, so the fixed sizes of the
             * layer don't fail and are not drawn; where it is in its parent, its margin, its
             * alignment and a fill, stays in the component. The parameters of its default content
             * stay parameters of the component, and the layer's own one takes its kind after the
             * name, as `valueText: String` for a text: the hand-written component that passes its
             * own content passes them too. A copy of a UI component is a slot already: the mark
             * only lets its size be the caller's.
             */
            private fun markedSlot(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                slotLayers += shape
                if (
                    shape.component != null && shape.componentKind == PenpotComponentKind.Component
                ) {
                    return copy(shape, parent, parentShape)
                }
                val content: Call = layer(shape, Parent.Slot, parentShape) ?: return null
                val name: String = slotName(shape)
                val slot: String =
                    param(
                        shape,
                        type = "@Composable () -> Unit",
                        kind = ParamKind.OptionalSlot,
                        doc = "the content of `$name`, the design's by default.",
                        name = name,
                    ) ?: return null
                slotDefaults[slot] = content
                return slotBox(Call(slot), placement(shape, parent, parentShape, slot = true))
            }

            /**
             * The [content] of a slot, a copy, an item of a list or a layer marked as a slot, where
             * its [modifiers] place it. If they size it, the content has that size, as the layer in
             * Penpot: the `Box` gives it as the minimum one too.
             */
            private fun slotBox(content: Call, modifiers: List<Call>): Call {
                if (modifiers.isEmpty()) return content
                imports += Imports.Box
                val isSized: Boolean = modifiers.any { it.function !in PositionFunctions }
                return Call(
                    function = "Box",
                    arguments =
                        listOfNotNull(Arg("propagateMinConstraints", "true").takeIf { isSized }),
                    modifiers = modifiers,
                    children = listOf(content),
                )
            }

            /** The name of a layer marked as a slot, without the mark, as `value` for `value()`. */
            private fun slotName(shape: PenpotShape): String =
                shape.name.trim().removeSuffix(SlotMark).trim()

            /**
             * The name of the parameter of [shape] itself: its name, or for a layer marked as a
             * slot, whose name is the slot's, its name and its [kind], as `value text`.
             */
            private fun ownName(shape: PenpotShape, kind: String): String =
                if (shape in slotLayers) "${slotName(shape)} $kind" else shape.name

            private fun vectorFix(): String =
                "make it a copy of a component of the group `${config.iconsGroup}`, or " +
                    "`${config.imagesGroup}` if it has its own colors"

            private fun layer(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                if (shape !== variant.root && shape.component != null) {
                    return copy(shape, parent, parentShape)
                }
                if (drawsIcon(shape)) {
                    problem(
                        PenpotComponentRule.Layers,
                        "${shape.what()} draws an icon: " +
                            if (shape === variant.root) {
                                "move the component to the group `${config.iconsGroup}`, or to " +
                                    "`${config.imagesGroup}` if it has its own colors"
                            } else vectorFix(),
                    )
                    return null
                }
                return when (shape.type) {
                    "frame",
                    "rect",
                    "circle" -> board(shape, parent, parentShape)
                    "text" -> text(shape, parent, parentShape)
                    "image" -> photo(shape, parent, parentShape)
                    "path",
                    "svg-raw",
                    "bool" -> {
                        problem(
                            PenpotComponentRule.Layers,
                            "${shape.what()} is a vector: ${vectorFix()}",
                        )
                        null
                    }
                    "group" -> {
                        problem(
                            PenpotComponentRule.Layout,
                            "${shape.what()} is a group: use a board with a flex layout",
                        )
                        null
                    }
                    else -> {
                        problem(
                            PenpotComponentRule.Unsupported,
                            "`${shape.name}` is a `${shape.type}` layer: use a board, a text, an " +
                                "image or a copy of a component",
                        )
                        null
                    }
                }
            }

            /**
             * A layer named as an icon, a logo or a mark, as `google mark`, that is only vectors:
             * an icon drawn in place.
             */
            private fun drawsIcon(shape: PenpotShape): Boolean {
                fun parts(layer: PenpotShape): List<PenpotShape> =
                    listOf(layer) + layer.children.flatMap(::parts)
                val words: List<String> = shape.name.lowercase().split(NonLetters)
                if (words.none { it in IconNames }) return false
                val parts: List<PenpotShape> = parts(shape)
                return parts.any { it.type in Vectors } &&
                    parts.all { it.type in Vectors || it.type in DrawingContainers }
            }

            private fun overflows(shape: PenpotShape, board: PenpotShape): Boolean =
                shape.width > board.width + SizeTolerance ||
                    shape.height > board.height + SizeTolerance

            /**
             * The pictures of [board] that overflow it, which it clips, without the proportion
             * lock: a [PenpotComponentRule.Sizes] problem each, as only the lock crops them. The
             * layers of a flex layout are sized by it, so only the ones placed by their position
             * count.
             */
            private fun unlockedCrops(board: PenpotShape): List<PenpotShape> =
                if (!board.clipsContent) emptyList()
                else
                    board.children.filter { child ->
                        (!board.hasFlow || child.isAbsolute) &&
                            !child.proportionLock &&
                            isPicture(child) &&
                            overflows(child, board)
                    }

            /**
             * A board that crops a picture, drawn with `ContentScale.Crop`: a `Painter` for a photo
             * or a copy of an image component, and an `ImageVector` for a copy of an icon one. The
             * kind of the component says which, not its size.
             */
            private fun croppedPhoto(
                shape: PenpotShape,
                photo: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                val modifiers: MutableList<Call> = mutableListOf()
                modifiers += placement(shape, parent, parentShape)
                val shapeExpression: String? = shapeOf(shape)
                // The photo covers the board, its corners too
                modifiers += decoration(shape, shapeExpression, shapeExpression, isCovered = true)
                modifiers += click(shape, clipShape = null)
                if (shape in nullableLayers) nullableLayers += photo
                if (photo.component != null && photo.componentKind == PenpotComponentKind.Icon) {
                    return icon(
                        photo,
                        crop = true,
                        modifiers,
                        what = ", cropped to `${shape.name}`",
                    )
                }
                val what: String = photo.component?.let { ", a copy of `$it`" }.orEmpty()
                val painter: String =
                    param(
                        photo,
                        type = "Painter",
                        kind = ParamKind.Value,
                        doc = "the image of `${photo.name}`$what, cropped to `${shape.name}`.",
                    ) ?: return null
                imports += listOf(Imports.Image, Imports.Painter, Imports.ContentScale)
                return Call(
                    function = "Image",
                    arguments =
                        listOf(
                            Arg("painter", painter),
                            Arg("contentDescription", "null"),
                            Arg("contentScale", "ContentScale.Crop"),
                        ),
                    modifiers = modifiers,
                )
            }

            private fun board(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                croppingPhoto(shape)?.let { photo ->
                    return croppedPhoto(shape, photo, parent, parentShape)
                }
                val unlocked: List<PenpotShape> = unlockedCrops(shape)
                unlocked.forEach { picture ->
                    problem(
                        PenpotComponentRule.Sizes,
                        "${picture.what()}, of ${picture.width.format()} × " +
                            "${picture.height.format()}, overflows ${shape.what()}, of " +
                            "${shape.width.format()} × ${shape.height.format()}, which clips it: " +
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
                    val track: String =
                        if (shape === variant.root) "the track" else "`${shape.name}`"
                    val baseName: String =
                        if (progressFill.horizontal) ProgressName else FractionName
                    val progress: String =
                        param(
                            shape = shape,
                            type = "Float",
                            kind = ParamKind.Style,
                            doc =
                                "the fraction of $track that `${fill.name.trim()}` fills, the " +
                                    "design's by default.",
                            name =
                                if (shape === variant.root) baseName else "${shape.name} $baseName",
                            checkLayerName = shape !== variant.root,
                        ) ?: return null
                    val size: Double = if (progressFill.horizontal) fill.width else fill.height
                    paramDefaults[progress] =
                        "${size.format()}f / ${progressFill.available.format()}f"
                    progressSizes[fill] = progressSize(progressFill, progress)
                }
                val modifiers: MutableList<Call> = mutableListOf()
                modifiers += placement(shape, parent, parentShape)
                intrinsicSize(shape)?.let { modifiers += it }
                val shapeExpression: String? = shapeOf(shape)
                // Penpot's clip content says if a board cuts its layers to its corners
                val clips: Boolean =
                    shapeExpression != null &&
                        shape.clipsContent &&
                        shape.children.isNotEmpty() &&
                        hasCorners(shape)
                // Its layers end under its border too, as a segment that fills the corner
                val clip: String? =
                    if (clips) requireNotNull(fillShape(shape, shapeExpression)) else null
                modifiers +=
                    decoration(shape, shapeExpression, clip, isCovered = reachesCorner(shape))
                if (!clips && shape.clipsContent && hasOverflow(shape)) {
                    imports += Imports.ClipToBounds
                    modifiers += Call("clipToBounds")
                }
                // The press is drawn in the corners of the board too. A board that shows its
                // content
                // out of them, as a badge, isn't clipped, so the press is a layer over it
                val press: Call? =
                    shapeExpression
                        ?.takeIf { !shape.clipsContent && shape.children.isNotEmpty() && !isList }
                        ?.let { press(shape, it) }
                modifiers +=
                    click(
                        shape,
                        clipShape = shapeExpression.takeIf { !clips && press == null },
                        source = press?.let { clickSource(shape) },
                    )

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
                    imports += Imports.Box
                    return Call(
                        function = "Box",
                        modifiers = modifiers,
                        children =
                            (children + listOfNotNull(press)).takeIf {
                                shape.children.isNotEmpty()
                            },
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
                val wraps: Boolean = shape.wrap == "wrap"
                // The modifiers of the board itself, without its padding, which is the flow's
                val boardModifiers: List<Call> = modifiers.toList()
                // The padding of a list scrolls with its items
                if (scrolls(shape))
                    modifiers += listScroll(shape, parent, parentShape) ?: return null
                if (shape === variant.root && style.contentPadding) {
                    imports += Imports.Padding
                    styleDefault("contentPadding") {
                        paddingValues(shape, shape.padding, PaddingKeys, "padding")
                    }
                    modifiers += Call("padding", listOf(Arg(null, "contentPadding")))
                } else if (shape.component == null && shape.name in style.paddingLayers) {
                    imports += Imports.Padding
                    val name: String = layerPaddingName(shape.name)
                    styleDefault(name) {
                        paddingValues(shape, shape.padding, PaddingKeys, "padding")
                    }
                    modifiers += Call("padding", listOf(Arg(null, name)))
                } else {
                    padding(shape, shape.padding, keys = PaddingKeys, what = "padding")?.let {
                        modifiers += it
                    }
                }
                val arguments: MutableList<Arg> = mutableListOf()
                arrangement(shape, isRow)?.let { arguments += it }
                if (wraps) crossArrangement(shape, isRow)?.let { arguments += it }
                alignment(shape, isRow)?.let { alignment ->
                    arguments +=
                        if (!wraps) alignment
                        else
                            alignment.copy(
                                name =
                                    if (isRow) "itemVerticalAlignment"
                                    else "itemHorizontalAlignment"
                            )
                }
                val function: String =
                    when {
                        wraps && isRow -> "FlowRow".also { imports += Imports.FlowRow }
                        wraps -> "FlowColumn".also { imports += Imports.FlowColumn }
                        isRow -> "Row".also { imports += Imports.Row }
                        else -> "Column".also { imports += Imports.Column }
                    }
                val childParent: Parent = if (isRow) Parent.Row else Parent.Column
                codeCells
                    ?.takeIf { it.board === shape }
                    ?.let { cells ->
                        val layout = Call(function, arguments, modifiers = flowFill(shape))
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
                            doc = "the items of $what.",
                            name = name,
                            list = name,
                        ) ?: return null
                    val itemModifiers: List<Call> = itemPlacement(shape, childParent) ?: return null
                    val copies: List<ItemCopy> =
                        shape.children.flatMap { itemCopies(it) ?: return null }
                    val item: String =
                        param(
                            shape = shape,
                            type = "@Composable ($TypeParameter) -> Unit",
                            kind = ParamKind.Slot,
                            doc = "an item of $what.",
                            name = singular(name),
                            list = name,
                        ) ?: return null
                    itemCopies[item] = copies
                    val itemCall = Call(item, listOf(Arg(null, "it")))
                    return Call(
                        function = function,
                        arguments = arguments,
                        modifiers = modifiers,
                        children =
                            listOf(
                                Call(
                                    function = "$items.forEach",
                                    children = listOf(slotBox(itemCall, itemModifiers)),
                                )
                            ),
                    )
                }

                val layers: List<PenpotShape> =
                    if (shape.layout == "grid") gridFlow(shape) ?: return null
                    else shape.children.filterNot { it.isAbsolute }
                checkRepeatedCopies(shape)
                val children: List<Call> = layers.mapNotNull { node(it, childParent, shape) }
                // A fill under other layers is a fraction of the whole track, which it measures
                val isMeasured: Boolean = progressFill != null && progressFill.afterLayers
                fun flow(modifiers: List<Call>): Call {
                    val layout =
                        Call(
                            function = function,
                            arguments = arguments,
                            modifiers = if (isMeasured) flowFill(shape) else modifiers,
                            children = children,
                        )
                    if (!isMeasured) return layout
                    imports += Imports.BoxWithConstraints
                    return Call(
                        function = "BoxWithConstraints",
                        modifiers = modifiers,
                        children = listOf(layout),
                    )
                }
                if (press == null && shape.children.none { it.isAbsolute }) return flow(modifiers)
                // The flow of the root has the minimum size of its `Box`: see [absoluteLayers]
                val fill: List<Call> = if (shape === variant.root) emptyList() else flowFill(shape)
                return absoluteLayers(
                    shape = shape,
                    boardModifiers = boardModifiers,
                    flow = flow(fill + modifiers.drop(boardModifiers.size)),
                    press = press,
                )
            }

            /**
             * The size across the flow of a board that hugs its layers when one of them fills it,
             * as the height of a row with a divider as tall as the row: in Penpot the other layers
             * decide it. `fillMaxHeight()` takes the height that the parent of the row has, up to
             * the window's, so the row first has the intrinsic one of its content.
             */
            private fun intrinsicSize(shape: PenpotShape): Call? {
                if (!shape.hasFlow || shape.wrap == "wrap") return null
                val isRow: Boolean = shape.flexDirection == "row"
                val sizing: String = if (isRow) shape.verticalSizing else shape.horizontalSizing
                if (sizing != "auto") return null
                val parent: Parent = if (isRow) Parent.Row else Parent.Column
                val fills: Boolean =
                    shape.children.any { layer ->
                        !layer.isAbsolute && fillsAxis(layer, horizontal = !isRow, parent)
                    }
                if (!fills) return null
                imports +=
                    listOf(Imports.IntrinsicSize, if (isRow) Imports.Height else Imports.Width)
                return if (isRow) Call("height", listOf(Arg(null, "IntrinsicSize.Min")))
                else Call("width", listOf(Arg(null, "IntrinsicSize.Max")))
            }

            /**
             * If the layers of the flow of [shape] have the same z-index: Compose draws the flow in
             * its order, as Penpot does without a z-index, so another one is a
             * [PenpotComponentRule.Layout] problem.
             */
            private fun checkFlowZIndex(shape: PenpotShape): Boolean {
                val flow: List<PenpotShape> = shape.children.filterNot { it.isAbsolute }
                if (flow.map { it.zIndex }.distinct().size <= 1) return true
                flow
                    .filter { it.zIndex != 0.0 }
                    .forEach { layer ->
                        problem(
                            PenpotComponentRule.Layout,
                            "${layer.what()} has the z-index ${layer.zIndex.format()} in the flow " +
                                "of a layout, which Compose draws in its order: remove it",
                        )
                    }
                return false
            }

            /**
             * A board with a layout and layers in an absolute position: a `Box` with the
             * [boardModifiers], whose layers are, from the bottom to the top as Penpot paints them
             * (see [inPaintOrder]), the absolute layers below the [flow], the flow, and the
             * absolute layers above it. They are placed as in a board without layout, from the
             * edges of the board; an absolute layer between the layers of the flow is a
             * [PenpotComponentRule.Layout] problem, as Compose draws the flow as one layer. The
             * [press] is over all of them.
             *
             * The size of the root can be its caller's, so its flow has the minimum size of the
             * `Box`, as if it was the root, and not the absolute layers, which are in a `Box` of
             * their own then.
             */
            private fun absoluteLayers(
                shape: PenpotShape,
                boardModifiers: List<Call>,
                flow: Call,
                press: Call?,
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
                            if (node.function.startsWith("if (")) node.children.orEmpty().single()
                            else node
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
                imports += Imports.Box
                return Call(
                    function = "Box",
                    arguments =
                        listOfNotNull(Arg("propagateMinConstraints", "true").takeIf { isRoot }),
                    modifiers = boardModifiers,
                    children = nodes(below) + flow + nodes(above) + listOfNotNull(press),
                )
            }

            /**
             * The flow of a flex board in a `Box` fills the axes where the board doesn't hug it, as
             * the board's size is the `Box`'s.
             */
            private fun flowFill(shape: PenpotShape): List<Call> =
                listOfNotNull(
                    Call("fillMaxWidth")
                        .takeIf { shape.horizontalSizing != "auto" }
                        ?.also {
                            imports += Imports.FillMaxWidth
                        },
                    Call("fillMaxHeight")
                        .takeIf { shape.verticalSizing != "auto" }
                        ?.also {
                            imports += Imports.FillMaxHeight
                        },
                )

            /**
             * The layer of a progress track, a rect or a board without layers named `fill`: its
             * size along the track is a fraction of the content of the track, a `Float` parameter
             * with the design's fraction by default, as `progress: Float = 448f / 1344f`. It is the
             * fraction of the width in a row or in a board without layout, `progress`, and of the
             * height in a column, `fraction`. The name is the mark, so one whose size can't be that
             * fraction is a [PenpotComponentRule.Sizes] problem.
             */
            private fun progressFill(track: PenpotShape, isList: Boolean): ProgressFill? {
                if (isList || track.layout == "grid") return null
                val fills: List<PenpotShape> = track.children.filter(::isProgressFill)
                val fill: PenpotShape = fills.firstOrNull() ?: return null
                val horizontal: Boolean = !track.hasFlow || track.flexDirection == "row"
                val dimension: String = if (horizontal) "width" else "height"
                val size: Double = if (horizontal) fill.width else fill.height
                val available: Double =
                    if (!track.hasFlow) track.width
                    else
                        (if (horizontal) track.width else track.height) -
                            track.padding.along(horizontal)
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
                            "${fill.what()} $fraction, and its $dimension ${size.format()} is " +
                                "larger than the ${available.format()} of its content: make it " +
                                "${available.format()} or smaller"
                        else -> null
                    }
                if (error != null) {
                    problem(PenpotComponentRule.Sizes, error)
                    reportedFills += fills
                    return null
                }
                val afterLayers: Boolean =
                    track.hasFlow && track.children.first { !it.isAbsolute } !== fill
                return ProgressFill(fill, horizontal, available, afterLayers)
            }

            /** [shape] has the mark of the fill of a progress track: see [progressFill]. */
            private fun isProgressFill(shape: PenpotShape): Boolean {
                if (shape.component != null) return false
                if (!shape.name.trim().equals(ProgressFillName, ignoreCase = true)) return false
                return shape.type == "rect" ||
                    (shape.type == "frame" &&
                        shape.children.isEmpty() &&
                        shape.fills.none { it.containsKey("image") })
            }

            /**
             * The size of the fill of a progress track, the fraction [progress] of it, as
             * `fillMaxWidth(progress)`. Compose measures the layers of a row or a column in order,
             * each in the space that the ones before it leave, so the fraction of one under others
             * is of the size of the track, which `BoxWithConstraints` gives.
             */
            private fun progressSize(progressFill: ProgressFill, progress: String): ProgressSize {
                val horizontal: Boolean = progressFill.horizontal
                val size: Call =
                    if (!progressFill.afterLayers) {
                        Call(
                            if (horizontal) "fillMaxWidth" else "fillMaxHeight",
                            listOf(Arg(null, progress)),
                        )
                    } else {
                        imports += if (horizontal) Imports.Width else Imports.Height
                        val track =
                            "this@BoxWithConstraints.max${if (horizontal) "Width" else "Height"}"
                        Call(
                            if (horizontal) "width" else "height",
                            listOf(Arg(null, "$track * $progress")),
                        )
                    }
                return ProgressSize(size, horizontal)
            }

            /** The sum of the two sides of a padding along [horizontal]. */
            private fun Map<String, Double>.along(horizontal: Boolean): Double {
                val (start: String, end: String) = if (horizontal) "p4" to "p2" else "p1" to "p3"
                return (this[start] ?: 0.0) + (this[end] ?: 0.0)
            }

            /**
             * The layers of a grid layout, a `Row` of its columns, by column; null with a
             * [PenpotComponentRule.Layout] problem for what the row can't draw. The columns in `fr`
             * share the width that the others leave, in the proportion of their `fr`, so the layer
             * of each one, which fills it, is `weight(columnWeights[i])`, with the `fr` of the
             * design as the default of `columnWeights: List<Float>`; only one is `weight(1f)`. The
             * layer of an `auto` column has its own width, hug or a sizing token. Penpot can't bind
             * a token to a column, so a fixed one fails.
             */
            private fun gridFlow(shape: PenpotShape): List<PenpotShape>? {
                val before: Int = problems.size
                fun problem(message: String) {
                    problem(PenpotComponentRule.Layout, "${shape.prefix()}$message")
                }
                val columns: List<PenpotGridTrack> = shape.gridColumns
                fun PenpotGridTrack.size(): String =
                    when {
                        isFraction -> "${(value ?: 1.0).format()}fr"
                        type == "percent" -> "${(value ?: 0.0).format()}%"
                        type == "auto" -> "auto"
                        else -> "fixed ${(value ?: 0.0).format()}"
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
                    columns.indices.map { it + 1 } -
                        cells.mapNotNull { it.gridCell?.column }.toSet()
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
                            problem(
                                "${layer.what()} is not in a cell of its grid layout: put it in one"
                            )
                        cell.columnSpan != 1 || cell.rowSpan != 1 ->
                            problem(
                                "${layer.what()} spans ${cell.columnSpan} columns and " +
                                    "${cell.rowSpan} rows of its grid layout: use one cell"
                            )
                        cell.alignSelf == "stretch" ->
                            problem(
                                "${layer.what()} is stretched in its cell: set its height to fill"
                            )
                        column.isFraction && !fills ->
                            problem(
                                "${layer.what()} is ${layer.width.format()} wide in a column of " +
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
                        doc =
                            "the weights of the columns of `${shape.name}`, the `fr` of the " +
                                "design by default.",
                        name =
                            if (shape === variant.root) "column weights"
                            else "${shape.name} column weights",
                        checkLayerName = shape !== variant.root,
                    ) ?: return null
                paramDefaults[weights] =
                    columns
                        .filter { it.isFraction }
                        .joinToString(prefix = "listOf(", postfix = ")") {
                            "${(it.value ?: 1.0).format()}f"
                        }
                shared.forEachIndexed { index, cell -> columnWeights[cell] = "$weights[$index]" }
                return cells
            }

            /**
             * Where the items of a list are in it: their size, margin and alignment, as any layer
             * of a board. The items of the design are examples of one item, so all of them have the
             * same ones; else it is a [PenpotComponentRule.Lists] problem, and null.
             */
            private fun itemPlacement(list: PenpotShape, parent: Parent): List<Call>? {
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
                                            ?: (item.margin[key] ?: 0.0).format())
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
             * The copies that an [item] of a list draws, itself or inside it, as layers of the
             * item, with what they change: the caller draws them, so the documentation of the item
             * says it. Null with a problem if the stroke of an icon can't be drawn.
             */
            private fun itemCopies(item: PenpotShape, layer: String? = null): List<ItemCopy>? {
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
                        val values: Map<String, String?> = buildMap {
                            if (tint != null && item.colors.size == 1) {
                                put("tint", described { colorReference(item, tint) })
                            }
                            if (stroke.isNotEmpty()) put("stroke", stroke)
                        }
                        if (values.isNotEmpty()) hasIcon = true
                        listOf(ItemCopy(layer, component, isIcon = true, values, hidden = ""))
                    }
                    PenpotComponentKind.Component -> {
                        if (customMark(item) != null) return emptyList()
                        val style: RootStyle =
                            componentsByName[component]?.let(::rootStyle) ?: RootStyle()
                        val touched: List<String> =
                            if (item.overrides == null) emptyList() else touched(item)
                        val values: Map<String, String?> = buildMap {
                            style.params
                                .filter { it.group != null && it.group in touched }
                                .forEach { param ->
                                    put(
                                        param.name,
                                        described { overrideValue(item, param, style) },
                                    )
                                }
                            layerColors(item, style.contentColor).forEach { (layer, color) ->
                                put(
                                    layer?.let(::layerColorName) ?: ContentColor,
                                    described { colorReference(item, color) },
                                )
                            }
                        }
                        listOf(
                            ItemCopy(layer, component, isIcon = false, values, hiddenNames(item))
                        )
                    }
                }
            }

            private fun colorReference(shape: PenpotShape, color: String): String? =
                tokenReference(
                    shape,
                    color.takeUnless { it.startsWith("#") },
                    TokenKind.Color,
                    "fill",
                )

            /**
             * The [value] of the design for the documentation, or null if it has none, as a color
             * without a token: it isn't a problem, and the code doesn't use its imports.
             */
            private fun described(value: () -> String?): String? {
                val reported: Int = problems.size
                val usedImports: List<String> = imports.toList()
                val usedHelpers: List<String> = helpers.toList()
                val described: String? = value()
                while (problems.size > reported) problems.removeAt(problems.lastIndex)
                imports.retainAll(usedImports)
                helpers.retainAll(usedHelpers)
                return described
            }

            /**
             * Copies of one component with the same name, or a generic or a numbered one, as `cell
             * 1` and `cell 2`, don't say if they are a list or different parameters: it is a
             * [PenpotComponentRule.Lists] problem. With different names, as `google` and `apple`,
             * they are different parameters, and a list has its mark, as `cells[]`.
             */
            private fun checkRepeatedCopies(shape: PenpotShape) {
                // The cells of a code, which are checked with their field
                if (marks.textField == PenpotTextField.Code && shape.hasCells) return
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
            private fun listName(name: String): String {
                val trimmed: String = name.trim()
                if (GenericName.matches(trimmed)) return ""
                return trimmed.replace(TrailingNumber, "").lowercase()
            }

            private fun text(shape: PenpotShape, parent: Parent, parentShape: PenpotShape?): Call? {
                // The placeholder of a field with a value is drawn by the field
                if (shape === placeholderLayer && valueLayer != null) return null
                if (shape === valueLayer || shape === placeholderLayer) {
                    return textField(shape, parent, parentShape)
                }
                val modifiers: MutableList<Call> = mutableListOf()
                modifiers += placement(shape, parent, parentShape)
                val lineArguments: List<Arg> = lineArguments(shape, parent, parentShape)
                val textStyle: TextStyleCall? = textStyle(shape)
                val text: String =
                    param(
                        shape,
                        type = "String",
                        kind = ParamKind.Value,
                        doc = "the text of `${shape.name}`.",
                        name = ownName(shape, "text"),
                    ) ?: return null
                if (textStyle == null) return null
                drawnTexts[text] = DrawnText(shape, textStyle, lineArguments)
                imports += Imports.BasicText
                val arguments: List<Arg> =
                    listOf(Arg("text", text), Arg("style", call = textStyle.call)) + lineArguments
                return Call(function = "BasicText", arguments = arguments, modifiers = modifiers)
            }

            /**
             * A text field, the `value` or the `placeholder` text of a component marked as
             * `@text-field`: a `BasicTextField` with the style of the text, which shows the
             * placeholder in its own style while the value is empty. It has one line, unless it is
             * `multiline`, and takes the parameters of Compose's one.
             */
            private fun textField(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                val modifiers: List<Call> = placement(shape, parent, parentShape)
                val textStyle: TextStyleCall? = textStyle(shape)
                val placeholderStyle: TextStyleCall? = placeholderLayer?.let {
                    if (it === shape) textStyle else textStyle(it)
                }
                val value: String =
                    param(
                        shape,
                        type = "String",
                        kind = ParamKind.Value,
                        doc = "the text of the field `${shape.name}`.",
                        name = FieldValue,
                        checkLayerName = false,
                    ) ?: return null
                val onValueChange: String =
                    param(
                        shape,
                        type = "(String) -> Unit",
                        kind = ParamKind.Click,
                        doc = "called with the new text when the field `${shape.name}` is edited.",
                        name = "on value change",
                        checkLayerName = false,
                    ) ?: return null
                val placeholder: String? = placeholderLayer?.let { layer ->
                    param(
                        layer,
                        type = "String",
                        kind = ParamKind.Value,
                        doc = "the text of `${layer.name}`, shown while the field is empty.",
                        name = FieldPlaceholder,
                    ) ?: return null
                }
                val behavior: List<Arg> = textFieldBehavior(shape) ?: return null
                val transformation: String =
                    if (isPassword) passwordTransformation()
                    else
                        behavior(
                            shape,
                            name = "visualTransformation",
                            type = "VisualTransformation",
                            default = "VisualTransformation.None",
                            doc = "how the text is shown, as a date with its separators.",
                        ) ?: return null
                val interactionSource: String = interactionSource(shape) ?: return null
                if (textStyle == null) return null
                imports += listOf(Imports.BasicTextField, Imports.SolidColor)
                val singleLine: Arg? =
                    Arg("singleLine", "true").takeIf {
                        marks.textField != PenpotTextField.Multiline
                    }
                val arguments: MutableList<Arg> =
                    (listOf(
                            Arg("value", value),
                            Arg("onValueChange", onValueChange),
                            Arg("textStyle", call = textStyle.call),
                        ) +
                            behavior +
                            listOfNotNull(singleLine) +
                            Arg("visualTransformation", transformation) +
                            Arg("interactionSource", interactionSource) +
                            Arg("cursorBrush", "SolidColor(${textStyle.color})"))
                        .toMutableList()
                if (placeholder != null && placeholderStyle != null) {
                    imports += PlaceholderDecorationImports
                    helpers += PlaceholderDecoration
                    arguments +=
                        Arg(
                            "decorationBox",
                            call =
                                Call(
                                    "placeholderDecoration",
                                    listOf(
                                        Arg("value", value),
                                        Arg("placeholder", placeholder),
                                        Arg("style", call = placeholderStyle.call),
                                    ),
                                ),
                        )
                }
                return Call(
                    function = "BasicTextField",
                    arguments = arguments,
                    modifiers = modifiers,
                )
            }

            /**
             * The parameters that every text field takes from Compose's one, and passes to it: if
             * it is enabled and can be edited, and what its keyboard is and does. The mark decides
             * the default keyboard: one with a search key, or one for passwords.
             */
            private fun textFieldBehavior(shape: PenpotShape): List<Arg>? {
                val keyboard: String =
                    when (marks.textField) {
                        PenpotTextField.Search -> {
                            imports += Imports.ImeAction
                            "KeyboardOptions(imeAction = ImeAction.Search)"
                        }
                        PenpotTextField.Password -> passwordKeyboard()
                        else -> "KeyboardOptions.Default"
                    }
                val options: List<ComposeOption> =
                    listOf(
                        ComposeOption(
                            name = "enabled",
                            type = "Boolean",
                            default = "true",
                            doc = "if it can be focused and edited.",
                        ),
                        ComposeOption(
                            name = "readOnly",
                            type = "Boolean",
                            default = "false",
                            doc = "if its text can be selected but not edited.",
                        ),
                        ComposeOption(
                            name = "keyboardOptions",
                            type = "KeyboardOptions",
                            default = keyboard,
                            doc = "the keyboard, as the one for numbers, and its action key.",
                        ),
                        ComposeOption(
                            name = "keyboardActions",
                            type = "KeyboardActions",
                            default = "KeyboardActions.Default",
                            doc = "what the action key of the keyboard does.",
                        ),
                    )
                return options.map { option ->
                    val name: String =
                        behavior(shape, option.name, option.type, option.default, option.doc)
                            ?: return null
                    Arg(name, name)
                }
            }

            private fun passwordKeyboard(): String {
                imports += Imports.KeyboardType
                return "KeyboardOptions(keyboardType = KeyboardType.Password)"
            }

            /**
             * How the text of a password is drawn: as dots, unless its visibility layer shows it.
             */
            private fun passwordTransformation(): String {
                imports += Imports.PasswordVisualTransformation
                val hidden = "PasswordVisualTransformation()"
                if (visibilityLayer == null) return hidden
                imports += Imports.VisualTransformation
                return "if ($IsTextVisible) VisualTransformation.None else $hidden"
            }

            /** The layer `toggle visibility` of a password, which shows and hides its text. */
            private fun visibilityToggle(shape: PenpotShape, call: Call): Call? {
                val isVisible: String =
                    param(
                        shape,
                        type = "Boolean",
                        kind = ParamKind.Value,
                        doc = "if the text of the password is shown.",
                        name = IsTextVisible,
                        checkLayerName = false,
                    ) ?: return null
                val onChange: String =
                    param(
                        shape,
                        type = "(Boolean) -> Unit",
                        kind = ParamKind.Click,
                        doc = "called when a click on `${shape.name}` shows or hides the text.",
                        name = "onTextVisibleChange",
                        checkLayerName = false,
                    ) ?: return null
                imports += listOf(Imports.Toggleable, Imports.Role)
                val toggle =
                    Call(
                        "toggleable",
                        listOf(
                            Arg("value", isVisible),
                            Arg("role", "Role.Checkbox"),
                            Arg("onValueChange", onChange),
                        ),
                    )
                return call.copy(modifiers = call.modifiers + toggle)
            }

            /** The layers that a component marked as `@text-field` edits. */
            private fun checkTextField() {
                val textField: PenpotTextField = marks.textField ?: return
                val isSlot: Boolean =
                    visibilityLayer?.component != null &&
                        visibilityLayer.componentKind == PenpotComponentKind.Component
                if (isSlot) {
                    textFieldProblem(
                        "`$VisibilityLayer` is a copy of `${visibilityLayer.component}`, whose " +
                            "click is its own: make it a copy of an icon, or a board with one"
                    )
                }
                if (textField == PenpotTextField.Code) {
                    codeCells = codeCells()
                } else if (valueLayer == null && placeholderLayer == null && passwordCopy == null) {
                    val copy: String =
                        if (!isPassword) ""
                        else ", or put in it one copy of a component marked as `@text-field`"
                    textFieldProblem(
                        "it has no text `$FieldValue`: name the text that is edited " +
                            "`$FieldValue`, and the one shown while it is empty " +
                            "`$FieldPlaceholder`$copy"
                    )
                }
            }

            private fun textFieldProblem(message: String) {
                val mark: String = PenpotMarks.mark(PenpotMarks.TextField, marks.textField?.value)
                problem(PenpotComponentRule.Annotations, "it is a `$mark`, and $message")
            }

            /** If all its layers are copies of one component, as the cells of a code. */
            private val PenpotShape.hasCells: Boolean
                get() =
                    children.size > 1 &&
                        children.all {
                            it.component != null &&
                                it.componentKind == PenpotComponentKind.Component
                        } &&
                        children.map { it.component }.distinct().size == 1

            /**
             * The cells of a code: the copies of one component that are all the layers of a board.
             */
            private fun codeCells(): CodeCells? {
                val boards: List<PenpotShape> =
                    (listOf(variant.root) + layers(variant.root)).filter { it.hasCells }
                val board: PenpotShape? = boards.singleOrNull()
                if (board == null || !board.hasFlow) {
                    textFieldProblem(
                        "it has ${boards.size} boards of cells: put its cells in one board with a " +
                            "flex layout, a copy of the same component for each character"
                    )
                    return null
                }
                val name: String = board.children.first().component.orEmpty()
                val cell: PenpotComponent? = componentsByName[name]
                val functionName: String? = functionNames[name]
                if (cell == null || functionName == null) {
                    textFieldProblem(
                        "the component of its cells, `$name`, is not generated: include it"
                    )
                    return null
                }
                val property: String? =
                    cell.variants.flatMap { it.properties.keys }.distinct().singleOrNull()
                val values: List<String> =
                    cell.variants.mapNotNull { it.properties[property] }.distinct()
                val states: List<String> =
                    listOf("active", "empty", "filled").mapNotNull { state ->
                        values.firstOrNull { it.trim().lowercase() == state }?.toPascalName()
                    }
                if (property == null || states.size != 3 || values.size != 3) {
                    textFieldProblem(
                        "its cells are copies of `$name`, with the variants " +
                            "${cell.variants.joinToString { it.label() }}: give it one property " +
                            "with the values `active`, `empty` and `filled`, the states of a cell"
                    )
                    return null
                }
                val texts: List<String> =
                    cell.variants
                        .flatMap { variant -> layers(variant.root).filter { it.type == "text" } }
                        .map { it.name.toCamelName() }
                        .distinct()
                if (texts.size != 1) {
                    textFieldProblem(
                        "`$name`, its cell, has ${texts.size} texts: leave one, the character of " +
                            "the cell, with the same name in every variant"
                    )
                    return null
                }
                variant.cellTexts
                    .filterValues { it.size > 1 }
                    .forEach { (state, different) ->
                        textFieldProblem(
                            "its cells in the state `$state` have different texts, " +
                                "${different.joinToString { "`$it`" }}: give them the same one"
                        )
                        return null
                    }
                fun cellText(state: String): String =
                    variant.cellTexts[state]?.singleOrNull().orEmpty()
                return CodeCells(
                    board = board,
                    component = name,
                    enum = "$functionName${property.toPascalName()}",
                    property = property.toCamelName(),
                    active = states[0],
                    empty = states[1],
                    filled = states[2],
                    character = texts.single(),
                    activeText = cellText("active"),
                    emptyText = cellText("empty"),
                )
            }

            /**
             * A code: one text field, with the [modifiers] of the board of its [cells], which draws
             * them in the [layout] of the board, one for each character. The cell is a slot that
             * takes its state and its character.
             */
            private fun codeField(
                cells: CodeCells,
                layout: Call,
                modifiers: List<Call>,
                parent: Parent,
            ): Call? {
                val board: PenpotShape = cells.board
                val copies: List<PenpotShape> = board.children
                val placements: List<List<Call>> = copies.map { placement(it, parent, board) }
                if (placements.distinct().size > 1) {
                    problem(
                        PenpotComponentRule.Sizes,
                        "the cells of ${board.what()} have different sizes or alignments: give " +
                            "all of them the same ones",
                    )
                    return null
                }
                val overrides: List<String> =
                    copies.flatMap(::touched).distinct().filter { it in StyleOverrides }
                if (overrides.isNotEmpty()) {
                    problem(
                        PenpotComponentRule.Overrides,
                        "the cells of ${board.what()} override " +
                            "${overrides.joinToString { "`$it`" }} of `${cells.component}`: change " +
                            "it in its variants instead",
                    )
                    return null
                }
                uses += cells.component
                val value: String =
                    param(
                        board,
                        type = "String",
                        kind = ParamKind.Value,
                        doc = "the characters of the code that are written.",
                        name = FieldValue,
                        checkLayerName = false,
                    ) ?: return null
                val onValueChange: String =
                    param(
                        board,
                        type = "(String) -> Unit",
                        kind = ParamKind.Click,
                        doc = "called with the new code, of up to ${copies.size} characters.",
                        name = "onValueChange",
                        checkLayerName = false,
                    ) ?: return null
                val cell: String =
                    param(
                        board,
                        type =
                            "@Composable (${cells.property}: ${cells.enum}, " +
                                "${cells.character}: String) -> Unit",
                        kind = ParamKind.Slot,
                        doc =
                            "a cell, a copy of `${cells.component}`, with its state and its " +
                                "${codeCellsDoc(cells)}.",
                        name = "cell",
                        checkLayerName = false,
                    ) ?: return null
                val behavior: List<Arg> = textFieldBehavior(board) ?: return null
                val interactionSource: String = interactionSource(board) ?: return null
                imports += CodeFieldImports
                helpers += if (cells.hasCursor) CodeFieldWithCursor else CodeField
                val isActive = "isFocused && index == $value.length"
                val state: String =
                    "when { index < $value.length -> ${cells.enum}.${cells.filled}; " +
                        "$isActive -> ${cells.enum}.${cells.active}; " +
                        "else -> ${cells.enum}.${cells.empty} }"
                val hasTexts: Boolean =
                    cells.activeText.isNotEmpty() || cells.emptyText.isNotEmpty()
                val activeText: String = cells.activeText.literal()
                val character: String =
                    if (!hasTexts) "$value.getOrNull(index)?.toString().orEmpty()"
                    else
                        "when { index < $value.length -> $value[index].toString(); $isActive -> " +
                            (if (cells.hasCursor) "if (isCursorShown) $activeText else \"\""
                            else activeText) +
                            "; else -> ${cells.emptyText.literal()} }"
                val cellModifiers: MutableList<Call> = placements.first().toMutableList()
                if (cells.hasCursor) {
                    imports += CodeCursorImports
                    val hasWidth: Boolean = cellModifiers.any {
                        it.function in WidthFunctions ||
                            (it.function == "weight" && layout.function == "Row")
                    }
                    if (!hasWidth) {
                        imports += KeepSizeImports
                        helpers += KeepSize
                        cellModifiers +=
                            Call("keepSize", listOf(Arg(null, "$isActive && !isCursorShown")))
                    }
                }
                if (hasTexts) {
                    imports += "androidx.compose.ui.semantics.clearAndSetSemantics"
                    cellModifiers +=
                        Call(
                            function = "then",
                            arguments =
                                listOf(
                                    Arg(
                                        null,
                                        "if (index < $value.length) Modifier " +
                                            "else Modifier.clearAndSetSemantics {}",
                                    )
                                ),
                        )
                }
                val content =
                    Call(
                        function = cell,
                        arguments =
                            listOf(
                                Arg(null, state),
                                Arg(null, character),
                            ),
                    )
                val item: Call = slotBox(content, cellModifiers)
                val repeat =
                    Call(
                        function = "repeat",
                        arguments = listOf(Arg(null, "${copies.size}")),
                        lambda = listOf("index"),
                        children = listOf(item),
                    )
                return Call(
                    function = "CodeField",
                    arguments =
                        listOf(
                            Arg("value", value),
                            Arg("onValueChange", onValueChange),
                            Arg("length", "${copies.size}"),
                        ) + behavior + Arg("interactionSource", interactionSource),
                    modifiers = modifiers,
                    lambda =
                        if (cells.hasCursor) listOf("isFocused", "isCursorShown")
                        else listOf("isFocused"),
                    children = listOf(layout.copy(children = listOf(repeat))),
                )
            }

            /** What the [cells] show, for the documentation. */
            private fun codeCellsDoc(cells: CodeCells): String {
                fun text(value: String): String = if (value.isEmpty()) "nothing" else "`$value`"
                return when {
                    cells.hasCursor ->
                        "text: its character in a filled cell, the cursor of the design, " +
                            "`${cells.activeText}`, which blinks, in the active one and " +
                            "${text(cells.emptyText)} in the empty ones"
                    cells.activeText != cells.emptyText ->
                        "text: its character in a filled cell, ${text(cells.activeText)} in the " +
                            "active one and ${text(cells.emptyText)} in the empty ones"
                    cells.emptyText.isEmpty() -> "character, empty in the cells that aren't filled"
                    else -> "character, or `${cells.emptyText}` in the cells that aren't filled"
                }
            }

            /** This text in the code, as `"|"`. */
            private fun String.literal(): String =
                asIterable().joinToString(separator = "", prefix = "\"", postfix = "\"") {
                    when (it) {
                        '\\',
                        '"',
                        '$' -> "\\$it"
                        '\n' -> "\\n"
                        else -> it.toString()
                    }
                }

            /** The style of a text: its typography token with its color and alignment. */
            private fun textStyle(shape: PenpotShape): TextStyleCall? {
                val styles: List<Map<String, String>> = shape.textStyles
                if (styles.size > 1) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.what()} mixes ${styles.size} text styles: use one style per " +
                            "text layer",
                    )
                }
                val style: Map<String, String> = styles.firstOrNull().orEmpty()
                val typography: String? =
                    token(shape, key = "typography", kind = TokenKind.Typography) {
                        "${shape.what()} has no typography token: apply one"
                    }
                val color: String? =
                    token(shape, key = "fill", kind = TokenKind.Color) {
                            "${shape.what()} color${style["fill"]?.let { " $it" }.orEmpty()} has " +
                                "no token: apply a color token to its fill"
                        }
                        ?.let { layerColor(shape, it) }
                style["textTransform"]
                    ?.takeUnless { it.isEmpty() || it == "none" }
                    ?.let { transform ->
                        problem(
                            PenpotComponentRule.Tokens,
                            "${shape.what()} has the text transform `$transform`, which no token " +
                                "has: write the text as it is shown",
                        )
                    }
                style["textDecoration"]
                    ?.takeUnless { it.isEmpty() || it == "none" }
                    ?.let { decoration ->
                        problem(
                            PenpotComponentRule.Tokens,
                            "${shape.what()} has the text decoration `$decoration`, which its " +
                                "typography token doesn't have: remove it",
                        )
                    }
                if (typography == null || color == null) return null
                val copyArguments: MutableList<Arg> = mutableListOf(Arg("color", color))
                when (style["textAlign"]) {
                    "center" -> "TextAlign.Center"
                    "right" -> "TextAlign.End"
                    "justify" -> "TextAlign.Justify"
                    else -> null
                }?.let { align ->
                    imports += Imports.TextAlign
                    copyArguments += Arg("textAlign", align)
                }
                return TextStyleCall(Call("$typography.copy", copyArguments), color)
            }

            /**
             * `contentColor` for the color of a text or an icon when the component takes it, with
             * [token] as its default; else [token].
             */
            private fun contentColor(token: String): String {
                if (!style.contentColor) return token
                styleDefault("contentColor") { token }
                return "contentColor"
            }

            /**
             * The color of a text, an icon or a fill whose token is [token]: the parameter of its
             * layer if a copy of the component overrides it, as `iconColor`, with the design's as
             * its default, else the [contentColor] of a text or an icon, or the token.
             */
            private fun layerColor(shape: PenpotShape, token: String): String {
                val isContent: Boolean = shape.type == "text" || shape.component != null
                val color: String = if (isContent) contentColor(token) else token
                if (shape.name !in style.layerColors) return color
                val name: String = layerColorName(shape.name)
                styleDefault(name) { color }
                return name
            }

            private fun photo(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                val modifiers: MutableList<Call> = mutableListOf()
                modifiers += coverOrPlacement(shape, parent, parentShape)
                val shapeExpression: String? = shapeOf(shape)
                if (shapeExpression != null) {
                    imports += Imports.Clip
                    modifiers += Call("clip", listOf(Arg(null, shapeExpression)))
                }
                // The theme paints a mask, so the caller only gives its shape
                val mask: MaskPaint? =
                    maskOf(shape)?.let { maskPaint(shape, it, shapeExpression) ?: return null }
                mask?.let { modifiers += it.modifiers }
                val painter: String =
                    param(
                        shape,
                        type = "Painter",
                        kind = ParamKind.Value,
                        doc = mask?.doc(shape) ?: "the image of `${shape.name}`.",
                        name = ownName(shape, "image"),
                    ) ?: return null
                imports += listOf(Imports.Image, Imports.Painter)
                val arguments: MutableList<Arg> =
                    mutableListOf(Arg("painter", painter), Arg("contentDescription", "null"))
                if (mask != null) {
                    imports += Imports.ColorFilter
                    arguments += Arg("colorFilter", "ColorFilter.tint(${mask.color})")
                }
                // The image is cropped to the layer only with the proportion lock, else it fits
                if (shape.proportionLock || covers(shape, parent, parentShape)) {
                    imports += Imports.ContentScale
                    arguments += Arg("contentScale", "ContentScale.Crop")
                }
                return Call(function = "Image", arguments = arguments, modifiers = modifiers)
            }

            /** The colors of the image of a copy, if it is a mask: see [PenpotDrawing.mask]. */
            private fun maskOf(shape: PenpotShape): PenpotMask? {
                if (shape.componentKind != PenpotComponentKind.Image) return null
                return drawings.images
                    .firstOrNull { it.name == shape.component }
                    ?.drawings
                    ?.singleOrNull()
                    ?.mask
            }

            /**
             * The colors of the theme for the [mask] of the image of [shape]: the background and
             * the border of its board as modifiers, after its clip to [shapeExpression].
             */
            private fun maskPaint(
                shape: PenpotShape,
                mask: PenpotMask,
                shapeExpression: String?,
            ): MaskPaint? {
                val what = "${shape.prefix()}its image, `${shape.component}`, is a mask, and"
                val color: String =
                    tokenReference(shape, mask.color, TokenKind.Color, "fill") ?: return null
                val modifiers: MutableList<Call> = mutableListOf()
                val background: String? =
                    mask.background?.let {
                        tokenReference(shape, it, TokenKind.Color, "fill") ?: return null
                    }
                if (background != null) {
                    imports += Imports.Background
                    modifiers += Call("background", listOf(Arg("color", background)))
                }
                val border: String? =
                    mask.border?.let { stroke ->
                        val width: String =
                            tokenReference(shape, stroke.widthToken, TokenKind.Dp, "strokeWidth") {
                                "$what the width of its stroke has no token: apply a border token"
                            } ?: return null
                        val borderColor: String =
                            tokenReference(
                                shape,
                                stroke.paint.token,
                                TokenKind.Color,
                                "strokeColor",
                            ) ?: return null
                        val outline: String =
                            shapeExpression
                                ?: "RectangleShape"
                                    .also {
                                        imports += Imports.RectangleShape
                                    }
                        imports += Imports.Border
                        modifiers +=
                            Call(
                                "border",
                                listOf(
                                    Arg("width", width),
                                    Arg("color", borderColor),
                                    Arg("shape", outline),
                                ),
                            )
                        borderColor
                    }
                return MaskPaint(color, background, border, modifiers)
            }

            /**
             * A copy of an icon component: an `ImageVector` parameter, tinted with the color token
             * of the copy.
             */
            private fun icon(
                shape: PenpotShape,
                crop: Boolean,
                modifiers: List<Call>,
                what: String = "",
            ): Call? {
                val component: String = shape.component.orEmpty()
                val color: String? = shape.colors.singleOrNull()
                if (shape.colors.size > 1) {
                    problem(
                        PenpotComponentRule.Icons,
                        "${shape.what()}, the icon `$component`, has the colors " +
                            "${shape.colors.joinToString { "`$it`" }}, and an icon has one: apply " +
                            "one color token to its drawing",
                    )
                    return null
                }
                if (!checkDrawing(shape)) return null
                if (color == null || color.startsWith("#")) {
                    val value: String = color?.let { " $it" }.orEmpty()
                    problem(
                        PenpotComponentRule.Tokens,
                        "${shape.what()}: the color$value of the icon `$component` has no token: " +
                            "apply a color token to its drawing",
                    )
                    return null
                }
                val tint: String =
                    tokenReference(shape, color, TokenKind.Color, "fill")?.let {
                        layerColor(shape, it)
                    } ?: return null
                val icon: String =
                    param(
                        shape,
                        type = "ImageVector",
                        kind = ParamKind.Value,
                        doc =
                            "the icon of `${shape.name}`, a copy of `${shape.component}`" +
                                "$what.",
                        name = ownName(shape, "icon"),
                    ) ?: return null
                val stroke: String = iconStroke(shape, crop) ?: return null
                val hasOwnStroke: Boolean = stroke.isNotEmpty()
                drawnIcons[icon] =
                    DrawnIcon(
                        shape = shape,
                        color = tint,
                        size = modifiers.filter { it.function in SizeFunctions },
                        stroke = stroke.takeIf { hasOwnStroke },
                    )
                imports += Imports.ImageVector
                if (!crop) {
                    hasIcon = true
                    if (hasOwnStroke && shape.iconStroke?.token == null) imports += Imports.Dp
                    val arguments: List<Arg> =
                        listOfNotNull(
                            Arg("imageVector", icon),
                            Arg("tint", tint),
                            Arg("stroke", stroke).takeIf { hasOwnStroke },
                        )
                    return Call(iconFunction, arguments, modifiers = modifiers)
                }
                // `Image` crops it to its bounds
                imports += listOf(Imports.Image, Imports.ContentScale, Imports.ColorFilter)
                val arguments: List<Arg> =
                    listOf(
                        Arg("imageVector", icon),
                        Arg("contentDescription", "null"),
                        Arg("contentScale", "ContentScale.Crop"),
                        Arg("colorFilter", "ColorFilter.tint($tint)"),
                    )
                return Call(function = "Image", arguments = arguments, modifiers = modifiers)
            }

            /**
             * The stroke of the copy of an icon, [shape], as `1.dp` or its token: empty if it is
             * the one that its size gives it, or null with a problem if it can't be drawn.
             */
            private fun iconStroke(shape: PenpotShape, crop: Boolean): String? {
                val stroke: PenpotIconStroke = shape.iconStroke ?: return ""
                val reason: String? =
                    when {
                        stroke.unsupported != null ->
                            "it has ${stroke.unsupported}: give it one stroke, centered"
                        crop -> "its board crops it: remove its proportion lock"
                        else -> null
                    }
                if (reason != null) {
                    problem(
                        PenpotComponentRule.Icons,
                        "${shape.what()}: the stroke ${stroke.width.format()} of the icon " +
                            "`${shape.component}` isn't in proportion to its size, and can't be " +
                            "drawn, as $reason",
                    )
                    return null
                }
                return if (stroke.token == null) dp(stroke.width)
                else tokenReference(shape, stroke.token, TokenKind.Dp, "strokeWidth")
            }

            /** If the copy of an icon has its drawing, else it is another icon. */
            private fun checkDrawing(copy: PenpotShape): Boolean {
                if (!copy.isRedrawn) return true
                problem(
                    PenpotComponentRule.Icons,
                    "${copy.what()} changes the drawing of the icon `${copy.component}`, as its " +
                        "fill or its stroke: add an icon with that drawing and use it",
                )
                return false
            }

            /** If the composables of the [copies] can leave out the layers that they hide. */
            private fun checkHiddenLayers(copies: List<PenpotShape>): Boolean {
                val required: List<String> =
                    copies
                        .filter { customMark(it) == null }
                        .flatMap { copy ->
                            copy.layers
                                .filter { it.isHidden }
                                .mapNotNull { layer ->
                                    val component: String =
                                        layer.component ?: copy.component.orEmpty()
                                    val optional: OptionalLayer =
                                        optionalLayer(component, layer.name.trim())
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
            private fun hiddenNames(copy: PenpotShape): String =
                copy.layers
                    .filter { it.isHidden }
                    .map { layer ->
                        "`${layer.name}`" + layer.component?.let { " of `$it`" }.orEmpty()
                    }
                    .distinct()
                    .joinToString()

            /** The Boolean of each layer that the [copy] hides and has no parameter, as false. */
            private fun hiddenArguments(copy: PenpotShape): List<SlotArgument> =
                copy.layers
                    .filter { it.isHidden && it.component == null }
                    .map { optionalLayer(copy.component.orEmpty(), it.name.trim()) }
                    .filterIsInstance<OptionalLayer.Flag>()
                    .distinct()
                    .map { SlotArgument(it.parameter, "Boolean", "false") }

            /**
             * The colors of the layers inside its component that the [copy] overrides, which its
             * slot takes, as `contentColor`; the other styles of those layers are a problem.
             */
            private fun layerArguments(copy: PenpotShape, style: RootStyle): List<SlotArgument>? {
                val component: String = copy.component.orEmpty()
                val showsAll: Boolean = checkHiddenLayers(listOf(copy))
                val paddings: MutableList<SlotArgument> = mutableListOf()
                val overrides: List<String> =
                    copy.layers.flatMap { layer ->
                        val what = "`${layer.name}`, a layer of `$component`"
                        val passed: List<String> = buildList {
                            if (followsShape(copy, layer, style)) add("radius-group")
                            val padding: PenpotShape? = layer.overrides
                            val overridesPadding: Boolean =
                                "layout-padding" in layer.touched &&
                                    layer.name in style.paddingLayers
                            if (padding != null && overridesPadding) {
                                add("layout-padding")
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
                        }
                        // A layer with the corners of the root that keeps its own in the copy
                        val keepsCorners: Boolean =
                            layer.name in style.shapeLayers &&
                                "radius-group" !in layer.touched &&
                                layer.overrides?.radius?.isNotEmpty() == true &&
                                !followsShape(copy, layer, style, isTouched = false)
                        listOfNotNull(
                            (layer.touched - passed.toSet())
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString { "`$it`" }
                                ?.let { "overrides $it of $what" },
                            ("keeps the corners of $what, which follows the corners of the " +
                                    "root, while it gives the root others")
                                .takeIf { keepsCorners },
                            layer.size
                                ?.takeUnless {
                                    layer.covers && isCoverPicture(component, layer.name)
                                }
                                ?.let {
                                    "gives the size ${it.format()} to $what, which is " +
                                        layer.mainSize?.format().orEmpty()
                                },
                            layer.stroke?.let {
                                "gives the stroke ${it.width.format()} to $what, which is " +
                                    it.mainWidth.format()
                            },
                        )
                    }
                overrides.forEach {
                    problem(
                        PenpotComponentRule.Overrides,
                        "${copy.what()} $it: reset it, or add a variant to `$component`",
                    )
                }
                if (overrides.isNotEmpty() || !showsAll) return null
                return paddings.sortedBy { it.name } +
                    layerColors(copy, style.contentColor).map { (layer, color) ->
                        val value: String =
                            tokenReference(
                                copy,
                                color.takeUnless { it.startsWith("#") },
                                TokenKind.Color,
                                "fill",
                            ) {
                                "${copy.prefix()}the color $color of " +
                                    (layer?.let { "its layer `$it`" } ?: "its texts and icons") +
                                    " has no token: apply a color token to it"
                            } ?: return null
                        SlotArgument(layer?.let(::layerColorName) ?: ContentColor, "Color", value)
                    }
            }

            /**
             * The [layer] of the [copy] has the corners of the root of its component, which [style]
             * gives to it as `shape`, and the copy gives both the same corners, the ones that it
             * passes as `shape`: its corners are drawn by the parameter. [isTouched] says that it
             * must override them.
             */
            private fun followsShape(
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

            private fun copy(shape: PenpotShape, parent: Parent, parentShape: PenpotShape?): Call? {
                val component: String = shape.component.orEmpty()
                return when (shape.componentKind) {
                    PenpotComponentKind.Icon -> {
                        icon(
                            shape,
                            crop = covers(shape, parent, parentShape),
                            modifiers = coverOrPlacement(shape, parent, parentShape),
                        )
                    }
                    PenpotComponentKind.Image -> photo(shape, parent, parentShape)
                    PenpotComponentKind.Component -> {
                        customMark(shape)?.let { mark ->
                            return customSlot(shape, mark, placement(shape, parent, parentShape))
                        }
                        // The overrides of the root style of its component are its parameters
                        val targetStyle: RootStyle =
                            componentsByName[component]?.let(::rootStyle) ?: RootStyle()
                        val touched: List<String> = touched(shape).filter { it in StyleOverrides }
                        val passed: List<StyleParam> =
                            if (shape.overrides == null) emptyList()
                            else
                                targetStyle.params.filter {
                                    it.group != null && it.group in touched
                                }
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
                        val modifiers: List<Call> = placement(shape, parent, parentShape)
                        val styles: List<SlotArgument> =
                            passed.zip(values) { style, value ->
                                SlotArgument(style.name, style.type, value)
                            } + (layerArguments(shape, targetStyle) ?: return null)
                        val notClicked: SlotArgument? = notClicked(shape)
                        val password: List<SlotArgument> = password(shape)
                        val hidden: List<SlotArgument> = hiddenArguments(shape)
                        val arguments: List<SlotArgument> =
                            styles + listOfNotNull(notClicked) + password + hidden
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
                                    password.names()?.let { "the $it of a password" },
                                    hidden.names()?.let { "a false $it" },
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
                                doc =
                                    "the content of `${shape.name}`, a copy of `$component`" +
                                        "$without$takes.",
                            ) ?: return null
                        slotBox(Call(slot, arguments.map { Arg(null, it.value) }), modifiers)
                    }
                }
            }

            /** The mark of the project that the component of the [copy] has, as `heatmap`. */
            private fun customMark(copy: PenpotShape): String? =
                componentsByName[copy.component]?.marks?.custom

            /**
             * The [copy] of a component that is written by hand: a slot in the place of the copy,
             * which takes nothing, as only the code knows what that component has.
             */
            private fun customSlot(copy: PenpotShape, mark: String, modifiers: List<Call>): Call? {
                val slot: String =
                    param(
                        copy,
                        type = "@Composable () -> Unit",
                        kind = ParamKind.Slot,
                        doc =
                            "the content of `${copy.name}`, a copy of `${copy.component}`, which is " +
                                "written by hand, as `${PenpotMarks.mark(mark)}`.",
                    ) ?: return null
                return slotBox(Call(slot), modifiers)
            }

            /**
             * The null callback that a copy of a clickable component takes, if the annotation says
             * that it isn't clicked, as `@not-clickable: action`.
             */
            private fun notClicked(copy: PenpotShape): SlotArgument? {
                if (copy.name.trim() !in marks.notClickable) return null
                val clickable: PenpotClickable =
                    componentsByName[copy.component]?.marks?.clickable ?: return null
                val (name: String, type: String) = callback(clickable)
                return SlotArgument(name, type, "null")
            }

            /** What hides the text of the copy of a text field that a password has. */
            private fun password(copy: PenpotShape): List<SlotArgument> {
                if (copy !== passwordCopy) return emptyList()
                return listOf(
                    SlotArgument(
                        name = "visualTransformation",
                        type = "VisualTransformation",
                        value = passwordTransformation(),
                    ),
                    SlotArgument("keyboardOptions", "KeyboardOptions", passwordKeyboard()),
                )
            }

            /**
             * The value of the style [param] that the copy [shape] overrides, as `BorderStroke(…)`,
             * for the composable of its component; null with a problem.
             */
            private fun overrideValue(
                shape: PenpotShape,
                param: StyleParam,
                targetStyle: RootStyle,
            ): String? {
                val override: PenpotShape = shape.overrides ?: return null
                val tokens: Map<String, String> = override.tokens
                when (param.name) {
                    "shadows",
                    "innerShadows" -> {
                        val inner: Boolean = param.name == "innerShadows"
                        val layers: List<PenpotShadow> =
                            override.shadows.filter { it.isInner == inner }
                        return shadowList(override, layers, inner, tokens)
                    }
                    "spacing" -> {
                        val gapKey: String = targetStyle.spacing ?: return null
                        val gap: Double = override.gap[gapKey] ?: 0.0
                        if (gap == 0.0 && !canDiffer(tokens[gapKey]))
                            return "0.dp".also { imports += Imports.Dp }
                        return tokenReference(shape, tokens[gapKey], TokenKind.Dp, gapKey) {
                            "${shape.prefix()}the gap ${gap.format()} has no token: apply a " +
                                "spacing token to it"
                        }
                    }
                }
                return when (param.group) {
                    "fill-group" -> {
                        val fill: JsonObject? = override.fills.singleOrNull()
                        val brush: Boolean = targetStyle.container == "Brush"
                        val color: String? =
                            when {
                                override.fills.size > 1 -> {
                                    problem(
                                        PenpotComponentRule.Unsupported,
                                        "${shape.prefix()}it has ${override.fills.size} fills: " +
                                            "use one",
                                    )
                                    return null
                                }
                                fill == null -> "Color.Transparent"
                                fill.containsKey("gradient") ->
                                    if (brush) return gradient(shape, override, fill)
                                    else {
                                        problem(
                                            PenpotComponentRule.Unsupported,
                                            "${shape.prefix()}it overrides the color of its " +
                                                "component with a gradient: use a color token",
                                        )
                                        return null
                                    }
                                else ->
                                    tokenReference(shape, tokens["fill"], TokenKind.Color, "fill") {
                                        "${shape.prefix()}the fill ${fill.text("color")} has no " +
                                            "token: apply a color token to it"
                                    } ?: return null
                            }
                        if (brush) "SolidColor($color)".also { imports += Imports.SolidColor }
                        else color
                    }
                    "stroke-group" -> {
                        if (override.strokes.size > 1) {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}it has ${override.strokes.size} strokes: use one",
                            )
                            return null
                        }
                        val stroke: JsonObject = override.strokes.singleOrNull() ?: return "null"
                        val alignment: String = stroke.text("alignment").ifEmpty { "inner" }
                        val alignments: Set<String> = borderAlignments(shape.component)
                        if (alignments != setOf(alignment)) {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}its stroke is `$alignment`, and the stroke of " +
                                    "`${shape.component}` is " +
                                    alignments.joinToString(" or ") { "`$it`" } +
                                    ": give it the same alignment",
                            )
                            return null
                        }
                        borderStroke(shape, stroke, tokens, override.strokeWidthToken)
                    }
                    "radius-group" ->
                        designShape(override, where = shape)
                            ?: "RectangleShape".also { imports += Imports.RectangleShape }
                    else -> {
                        imports += Imports.PaddingValues
                        paddingValues(shape, override.padding, PaddingKeys, "padding", tokens)
                    }
                }
            }

            /** The alignments of the stroke of the root of [component], `inner` without one. */
            private fun borderAlignments(component: String?): Set<String> =
                componentsByName[component]
                    ?.variants
                    ?.map { variant ->
                        variant.root.strokes.singleOrNull()?.text("alignment")?.ifEmpty { null }
                            ?: "inner"
                    }
                    ?.toSet() ?: setOf("inner")

            // endregion

            // region modifiers

            /**
             * A copy of an icon or an image component with the proportion lock, in a board without
             * flex layout that clips it, which it covers, as the illustration of a cover: its size
             * is only its aspect ratio. It is drawn with `ContentScale.Crop` in the size of the
             * board.
             */
            private fun coversBoard(shape: PenpotShape, board: PenpotShape): Boolean {
                if (board.type != "frame" || board.hasFlow) return false
                val kind: PenpotComponentKind = shape.componentKind
                if (shape.component == null) return false
                if (kind != PenpotComponentKind.Icon && kind != PenpotComponentKind.Image) {
                    return false
                }
                return cropsTo(shape, board)
            }

            private fun covers(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Boolean =
                parent == Parent.Box && parentShape != null && coversBoard(shape, parentShape)

            /** `matchParentSize()` for a copy that covers its board, else its [placement]. */
            private fun coverOrPlacement(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): List<Call> =
                if (covers(shape, parent, parentShape)) listOf(Call("matchParentSize"))
                else placement(shape, parent, parentShape)

            /**
             * Where the shape is in its parent: margin, size and alignment. Of a [slot], whose size
             * is the caller's, only a fill is kept, as the caller can't fill its parent.
             */
            private fun placement(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
                slot: Boolean = false,
            ): List<Call> {
                val modifiers: MutableList<Call> = mutableListOf()
                if (parent == Parent.Row || parent == Parent.Column) {
                    padding(shape, shape.margin, keys = MarginKeys, what = "margin")?.let {
                        modifiers += it
                    }
                }
                val width: Extent = extent(shape, horizontal = true, parent)
                val height: Extent = extent(shape, horizontal = false, parent)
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
                        matchesFlow -> listOf(Call("matchParentSize"))
                        slot ->
                            listOfNotNull(
                                width.takeIf { it is Extent.Fill }?.call(horizontal = true),
                                height.takeIf { it is Extent.Fill }?.call(horizontal = false),
                            )
                        else ->
                            sizes(
                                width = width,
                                height = height,
                                widthLimits = limits(shape, horizontal = true, width),
                                heightLimits = limits(shape, horizontal = false, height),
                            )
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
                    imports += Imports.Alignment
                    modifiers.add(0, Call("align", listOf(Arg(null, alignment))))
                }
                return modifiers
            }

            /**
             * `wrapContentWidth(unbounded = true)` for a board that hugs its layers and is wider
             * than its [board] in the design, as a row of tabs that goes on out of the screen, and
             * the same for the height: Compose squeezes the layers into the board, and Penpot
             * doesn't.
             */
            private fun overflow(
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
                            "space-evenly" ->
                                if (horizontal) "CenterHorizontally" else "CenterVertically"
                            "end" -> if (horizontal) "End" else "Bottom"
                            else -> if (horizontal) "Start" else "Top"
                        }
                    imports += Imports.Alignment
                    imports +=
                        if (horizontal) Imports.WrapContentWidth else Imports.WrapContentHeight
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
             * [shape] is a row of items that scrolls if they don't fit in its width: they have the
             * width of their content, so they and the row are as wide as what the caller gives, as
             * tabs or chips, or they already don't fit in the design. The items that share the
             * width of the row always fit, the ones of a row that wraps go on in another line, and
             * the ones with a size token that fit in the design are a number of it, as the stars of
             * a rating or the days of a week.
             */
            private fun scrolls(shape: PenpotShape): Boolean {
                val isRow: Boolean = shape.layout == "flex" && shape.flexDirection == "row"
                val isList: Boolean = shape.name.trim().endsWith(ListMark)
                val items: List<PenpotShape> = shape.children
                if (!isRow || !isList || shape.wrap == "wrap" || codeCells?.board === shape) {
                    return false
                }
                // The official bar gives an equal part of its width to each item
                if (marks.material == PenpotMaterial3Component.NavigationBar) return false
                if (items.isEmpty() || items.any { it.horizontalSizing == "fill" }) return false
                if (items.all { it.horizontalSizing == "auto" }) return true
                if (shape.horizontalSizing != "auto") {
                    return items.contentWidth(shape) - shape.width > SizeTolerance
                }
                return boardOf(shape)?.let { hugsOutOf(shape, it, horizontal = true) } == true
            }

            /** The width of these items in the [list], with its gaps and its padding. */
            private fun List<PenpotShape>.contentWidth(list: PenpotShape): Double =
                sumOf { it.width } +
                    (size - 1) * (list.gap["columnGap"] ?: 0.0) +
                    (list.padding["p2"] ?: 0.0) +
                    (list.padding["p4"] ?: 0.0)

            /** The board of [shape], null for the root. */
            private fun boardOf(
                shape: PenpotShape,
                board: PenpotShape = variant.root,
            ): PenpotShape? =
                if (board.children.any { it === shape }) board
                else board.children.firstNotNullOfOrNull { boardOf(shape, it) }

            /**
             * The scroll of the items of the [list], with its state as a parameter, and up to the
             * edges of its [board], through its padding, as the design shows the items that don't
             * fit. Null with a problem if the state can't be a parameter.
             */
            private fun listScroll(
                list: PenpotShape,
                parent: Parent,
                board: PenpotShape?,
            ): Call? {
                val name: String = list.name.trim().removeSuffix(ListMark).trim()
                // The design shows the end of a row that it aligns to it
                val isAtEnd: Boolean =
                    board != null &&
                        hugsOutOf(list, board, horizontal = true) &&
                        "end" ==
                            if (parent == Parent.Row) board.justifyContent
                            else list.alignSelf ?: board.alignItems
                val state: String =
                    behavior(
                        shape = list,
                        name = if (list === variant.root) "scroll state" else "$name scroll state",
                        type = "ScrollState",
                        default =
                            if (isAtEnd) "rememberScrollState(initial = Int.MAX_VALUE)"
                            else "rememberScrollState()",
                        doc =
                            "the scroll of the `${list.name}` list, which only scrolls if its " +
                                "items don't fit, as to bring one into view.",
                    ) ?: return null
                imports += Imports.RememberScrollState
                imports += ScrollIfWiderImports
                helpers += ScrollIfWider
                val edges: Arg? =
                    board?.let { scrollEdges(list, it, parent) }?.let { Arg("edges", it) }
                return Call("scrollIfWider", listOfNotNull(Arg(null, state), edges))
            }

            /**
             * The padding of the [board] at the sides where no other layer is next to the [list],
             * as `PaddingValues(…)`; null without one.
             */
            private fun scrollEdges(
                list: PenpotShape,
                board: PenpotShape,
                parent: Parent,
            ): String? {
                if (parent != Parent.Row && parent != Parent.Column) return null
                val flow: List<PenpotShape> = board.children.filterNot { it.isAbsolute }
                val isFirst: Boolean = parent == Parent.Column || flow.firstOrNull() === list
                val isLast: Boolean = parent == Parent.Column || flow.lastOrNull() === list
                if (!isFirst && !isLast) return null
                if (board === variant.root && style.contentPadding) {
                    if (isFirst && isLast) return "contentPadding"
                    imports += Imports.PaddingValues
                    imports += "androidx.compose.ui.platform.LocalLayoutDirection"
                    val (side: String, function: String) =
                        if (isFirst) "start" to "calculateStartPadding"
                        else "end" to "calculateEndPadding"
                    imports += "androidx.compose.foundation.layout.$function"
                    return "PaddingValues($side = contentPadding.$function(LocalLayoutDirection.current))"
                }
                fun side(name: String, key: String, isNext: Boolean): Arg? {
                    val value: Double = board.padding[key] ?: 0.0
                    if (!isNext || value <= 0.0 && !canDiffer(board.tokens[key])) return null
                    // The padding of the board reports a missing token
                    return board.tokens[key]
                        ?.let { token ->
                            tokenReference(board, token, TokenKind.Dp, key) { "" }
                        }
                        ?.let { Arg(name, it) }
                }
                val sides: List<Arg> =
                    listOfNotNull(side("start", "p4", isFirst), side("end", "p2", isLast))
                if (sides.isEmpty()) return null
                imports += Imports.PaddingValues
                return Call("PaddingValues", sides).inline()
            }

            /** The size of [shape] hugs its layers, and is larger than the space in its [board]. */
            private fun hugsOutOf(
                shape: PenpotShape,
                board: PenpotShape,
                horizontal: Boolean,
            ): Boolean {
                val isInFlow: Boolean =
                    board.layout == "flex" && board.wrap != "wrap" && !shape.isAbsolute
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
            private fun hasOverflow(board: PenpotShape): Boolean =
                board.children.any { child ->
                    hugsOutOf(child, board, horizontal = true) ||
                        hugsOutOf(child, board, horizontal = false) ||
                        (!child.clipsContent && hasOverflow(child))
                }

            /**
             * `size(…)` when both axes are size tokens, else the modifiers of each axis, its limits
             * before its size, and the aspect ratio after the axis it follows.
             */
            private fun sizes(
                width: Extent,
                height: Extent,
                widthLimits: Call?,
                heightLimits: Call?,
            ): List<Call> {
                val limited: Boolean = widthLimits != null || heightLimits != null
                if (width is Extent.Token && height is Extent.Token && !limited) {
                    imports += Imports.Size
                    val arguments: List<Arg> =
                        if (width.reference == height.reference) {
                            listOf(Arg(null, width.reference))
                        } else {
                            listOf(Arg("width", width.reference), Arg("height", height.reference))
                        }
                    return listOf(Call("size", arguments))
                }
                val widths: List<Call> = limited(width, widthLimits, horizontal = true)
                val heights: List<Call> = limited(height, heightLimits, horizontal = false)
                return if (width is Extent.Ratio) heights + widths else widths + heights
            }

            /**
             * The [limits] of an axis before its size, as `widthIn(max = …).fillMaxWidth()`. A
             * `weight(1f)` is an exact size, which a limit after it can't change, so a limited one
             * is `weight(1f, fill = false).widthIn(max = …).fillMaxWidth()`.
             */
            private fun limited(extent: Extent, limits: Call?, horizontal: Boolean): List<Call> {
                val size: Call? = extent.call(horizontal)
                if (limits == null || size?.function != "weight") return listOfNotNull(limits, size)
                val fill = Extent.Fill(Call(if (horizontal) "fillMaxWidth" else "fillMaxHeight"))
                return listOfNotNull(
                    size.copy(arguments = size.arguments + Arg("fill", "false")),
                    limits,
                    fill.call(horizontal),
                )
            }

            /** [shape] has a minimum or a maximum size in Penpot along one axis. */
            private fun hasLimits(shape: PenpotShape, horizontal: Boolean): Boolean =
                if (horizontal) {
                    shape.hasMinimum("layoutItemMinW", shape.minWidth) || shape.maxWidth != null
                } else {
                    shape.hasMinimum("layoutItemMinH", shape.minHeight) || shape.maxHeight != null
                }

            private fun PenpotShape.hasMinimum(key: String, value: Double?): Boolean =
                value != null && isSet(key, value)

            /**
             * The minimum and maximum sizes of [shape] along one axis, with their tokens, as
             * `heightIn(min = size.control.md)` for a control that grows with the font scale, or
             * `widthIn(max = …)` for a text that wraps; null without them.
             */
            private fun limits(shape: PenpotShape, horizontal: Boolean, extent: Extent): Call? {
                if (!hasLimits(shape, horizontal)) return null
                val dimension: String = if (horizontal) "width" else "height"
                fun limit(value: Double?, key: String, name: String): Arg? {
                    if (value == null) return null
                    if (name == "min" && !shape.hasMinimum(key, value)) return null
                    val what: String = if (name == "min") "minimum" else "maximum"
                    return tokenReference(shape, shape.tokens[key], TokenKind.Dp, key) {
                            "${shape.prefix()}its $what $dimension ${value.format()} has no token: " +
                                "apply a sizing token to it"
                        }
                        ?.let { Arg(name, it) }
                }
                val min: Arg? =
                    if (horizontal) limit(shape.minWidth, "layoutItemMinW", "min")
                    else limit(shape.minHeight, "layoutItemMinH", "min")
                val max: Arg? =
                    if (horizontal) limit(shape.maxWidth, "layoutItemMaxW", "max")
                    else limit(shape.maxHeight, "layoutItemMaxH", "max")
                val weighted: Boolean = (extent as? Extent.Fill)?.call?.function == "weight"
                if (min != null && weighted) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.what()} fills with a minimum $dimension, and Compose shares the " +
                            "space without it: remove the minimum, or make it hug",
                    )
                    return null
                }
                val limits: List<Arg> = listOfNotNull(min, max)
                if (limits.isEmpty()) return null
                imports += if (horizontal) Imports.WidthIn else Imports.HeightIn
                return Call(if (horizontal) "widthIn" else "heightIn", limits)
            }

            private fun Extent.call(horizontal: Boolean): Call? =
                when (this) {
                    is Extent.Fill ->
                        call.also {
                            when (it.function) {
                                "fillMaxWidth" -> imports += Imports.FillMaxWidth
                                "fillMaxHeight" -> imports += Imports.FillMaxHeight
                            }
                        }
                    is Extent.Token ->
                        if (horizontal) {
                            imports += Imports.Width
                            Call("width", listOf(Arg(null, reference)))
                        } else {
                            imports += Imports.Height
                            Call("height", listOf(Arg(null, reference)))
                        }
                    is Extent.Ratio -> call.also { imports += Imports.AspectRatio }
                    Extent.Content -> null
                }

            /**
             * The size of [shape] along one axis. A fixed size is fine when it is a size token, the
             * root's width (the caller gives it with `modifier`), and its height when it spreads
             * its layers with `space-between` (see [spreadsLayers]) or a layer fills it (see
             * [hasFillingLayer]), the size of the component of a copy, which the called composable
             * owns, the size of a layer marked as a slot, as `value()`, which the caller decides,
             * the size of a layer with a minimum or a maximum one, its limits, the height of a
             * fixed text, its lines, the width of an `fr` column, its weight, the size of the fill
             * of a progress track, its fraction, or the size of a board with the proportion lock
             * whose other axis fills, its aspect ratio; else it is a [PenpotComponentRule.Sizes]
             * problem. The size of its board is never one of them: a layer as large as it is fixed.
             * A copy that covers its board is not placed here: see [coversBoard].
             */
            private fun extent(shape: PenpotShape, horizontal: Boolean, parent: Parent): Extent {
                if (horizontal) {
                    columnWeights[shape]?.let { weight ->
                        return Extent.Fill(Call("weight", listOf(Arg(null, weight))))
                    }
                }
                progressSizes[shape]?.let { progress ->
                    if (progress.horizontal == horizontal) return Extent.Fill(progress.size)
                }
                if (shape in reportedFills) return Extent.Content
                val dimension: String = if (horizontal) "width" else "height"
                val value: Double = if (horizontal) shape.width else shape.height
                val sizing: String =
                    if (horizontal) shape.horizontalSizing else shape.verticalSizing
                val fills: Boolean = fillsAxis(shape, horizontal, parent)
                if (fills) {
                    val weighted: Boolean =
                        (parent == Parent.Row && horizontal) ||
                            (parent == Parent.Column && !horizontal)
                    if (weighted) return Extent.Fill(Call("weight", listOf(Arg(null, "1f"))))
                    val function: String = if (horizontal) "fillMaxWidth" else "fillMaxHeight"
                    return Extent.Fill(Call(function))
                }
                val hugs: Boolean =
                    when {
                        shape.type == "text" ->
                            shape.growType == "auto-width" ||
                                (!horizontal && shape.growType == "auto-height")
                        // Penpot hugs the layers of a layout: a board without one has a fixed size
                        else -> sizing == "auto" && (shape.component != null || shape.hasFlow)
                    }
                if (hugs) return Extent.Content
                aspectRatio(shape, horizontal, parent)?.let {
                    return it
                }
                val token: String? = shape.tokens[dimension]
                if (token != null) {
                    val reference: String =
                        tokenReference(shape, token, TokenKind.Dp, dimension)
                            ?: return Extent.Content
                    return Extent.Token(reference)
                }
                if (hasLimits(shape, horizontal)) return Extent.Content
                // The height of a fixed text is its lines: see [fixedLines]
                if (!horizontal && shape.type == "text" && shape.growType == "fixed") {
                    return Extent.Content
                }
                // The size of a layer marked as a slot is the caller's
                if (shape in slotLayers) return Extent.Content
                if (shape === variant.root) {
                    val callers: Boolean =
                        spreadsLayers(shape, horizontal) || hasFillingLayer(shape, horizontal)
                    if (!horizontal && !callers) {
                        problem(
                            PenpotComponentRule.Sizes,
                            "${shape.prefix()}height ${value.format()} is fixed: " +
                                sizeFix(shape, horizontal = false, parent),
                        )
                    }
                    return Extent.Content
                }
                val component: String? = shape.component
                if (component != null) {
                    val main: Double? = if (horizontal) shape.mainWidth else shape.mainHeight
                    val mark: String? = customMark(shape)
                    when {
                        // No composable has the size that the component has in Penpot
                        mark != null -> {
                            problem(
                                PenpotComponentRule.Sizes,
                                "${shape.what()}: $dimension ${value.format()} is fixed, and " +
                                    "`$component` is written by hand, as " +
                                    "`${PenpotMarks.mark(mark)}`: " +
                                    sizeFix(shape, horizontal, parent),
                            )
                            return Extent.Content
                        }
                        // A component of another Penpot file
                        main == null ->
                            if (shape.componentKind == PenpotComponentKind.Icon) {
                                return Extent.Content
                            }
                        kotlin.math.abs(value - main) <= SizeTolerance -> {
                            if (leavesSize(component, horizontal)) {
                                problem(
                                    PenpotComponentRule.Sizes,
                                    "${shape.what()}: $dimension ${value.format()} is fixed, and " +
                                        "`$component` leaves its $dimension to the layout it is " +
                                        "in: ${sizeFix(shape, horizontal, parent)}",
                                )
                            }
                            return Extent.Content
                        }
                        else -> {
                            problem(
                                PenpotComponentRule.Sizes,
                                "${shape.what()}: $dimension ${value.format()} is fixed, and " +
                                    "`$component` is ${main.format()}: use that size, " +
                                    sizeFix(shape, horizontal, parent) +
                                    if (parent != Parent.Row || !horizontal) ""
                                    else
                                        "; for the columns of a table, use a grid layout with " +
                                            "`fr` columns",
                            )
                            return Extent.Content
                        }
                    }
                }
                problem(
                    PenpotComponentRule.Sizes,
                    "${shape.prefix()}$dimension ${value.format()} is fixed: " +
                        sizeFix(shape, horizontal, parent),
                )
                return Extent.Content
            }

            /**
             * The size of [component] along one axis is fixed without a token, so it is its
             * caller's (see [extent]), and a copy of it with that size has to say it. One that
             * isn't generated, as it is drawn by hand, decides its own.
             */
            private fun leavesSize(component: String, horizontal: Boolean): Boolean =
                componentsByName[component]
                    ?.variants
                    .orEmpty()
                    .filterNot { it.marks.isSkipped }
                    .any { (_, root) ->
                        val sizing: String =
                            if (horizontal) root.horizontalSizing else root.verticalSizing
                        val isFixed: Boolean =
                            sizing == "fix" &&
                                root.tokens[if (horizontal) "width" else "height"] == null &&
                                !hasLimits(root, horizontal)
                        isFixed &&
                            (horizontal ||
                                spreadsLayers(root, horizontal = false) ||
                                hasFillingLayer(root, horizontal = false))
                    }

            /** What a fixed size of [shape] can be in Penpot instead. */
            private fun sizeFix(shape: PenpotShape, horizontal: Boolean, parent: Parent): String {
                val dimension: String = if (horizontal) "width" else "height"
                val fill: String? =
                    when (parent) {
                        Parent.Root,
                        Parent.Slot -> null
                        Parent.Box ->
                            "stretch it with the constraint " +
                                if (horizontal) "Left & Right" else "Top & Bottom"
                        Parent.Row,
                        Parent.Column -> "make it fill"
                    }
                val isPicture: Boolean =
                    shape.component != null && shape.componentKind != PenpotComponentKind.Component
                val hug: String? =
                    when {
                        shape.type == "text" && shape.growType == "auto-height" ->
                            "apply a max width token to it"
                        shape.type != "frame" || isPicture -> null
                        shape.component != null || shape.hasFlow -> "make it hug"
                        shape.children.isNotEmpty() && croppingPhoto(shape) == null ->
                            "give it a flex layout that hugs its layers"
                        else -> null
                    }
                val fixes: List<String> =
                    listOfNotNull(fill, hug, "apply a sizing token to its $dimension")
                return if (fixes.size == 1) fixes.single()
                else fixes.dropLast(1).joinToString() + " or " + fixes.last()
            }

            /**
             * A root with a flex layout that spreads its layers along [horizontal], with
             * `space-between`, as a side panel with its content at the top and its footer at the
             * bottom: Penpot can't make a root fill, so its fixed size there is the caller's, who
             * gives it with `modifier`, as `Modifier.fillMaxHeight()`.
             */
            private fun spreadsLayers(shape: PenpotShape, horizontal: Boolean): Boolean =
                shape.layout == "flex" &&
                    shape.justifyContent == "space-between" &&
                    shape.flexDirection == if (horizontal) "row" else "column"

            /**
             * A root with a flex layout along [horizontal] with a layer that fills it, as a column
             * of a chart whose track fills the height above its label: the root can't hug it, so
             * its fixed size there is the caller's, who gives it with `modifier`, and the layer
             * takes what the others leave with `weight(1f)`.
             */
            private fun hasFillingLayer(shape: PenpotShape, horizontal: Boolean): Boolean =
                shape.layout == "flex" &&
                    shape.wrap != "wrap" &&
                    shape.flexDirection == (if (horizontal) "row" else "column") &&
                    shape.children.any { layer ->
                        !layer.isAbsolute &&
                            (if (horizontal) layer.horizontalSizing else layer.verticalSizing) ==
                                "fill"
                    }

            /**
             * [shape] fills its parent along one axis: its sizing is fill, or in a board without
             * layout, where Penpot ignores the sizing, its constraint is both edges, `leftright` or
             * `topbottom`.
             */
            private fun fillsAxis(
                shape: PenpotShape,
                horizontal: Boolean,
                parent: Parent,
            ): Boolean {
                val sizing: String =
                    if (horizontal) shape.horizontalSizing else shape.verticalSizing
                val constraint: String =
                    if (horizontal) shape.horizontalConstraint else shape.verticalConstraint
                return if (parent == Parent.Box) {
                    constraint == if (horizontal) "leftright" else "topbottom"
                } else {
                    sizing == "fill"
                }
            }

            /**
             * The aspect ratio of a board with Penpot's proportion lock whose other axis fills and
             * this one is fixed without a token, as a cover that fills the width of a column: its
             * size follows the width it gets, as `fillMaxWidth().aspectRatio(472f / 400f)`. Of a
             * board whose height fills, the ratio matches the height first.
             */
            private fun aspectRatio(
                shape: PenpotShape,
                horizontal: Boolean,
                parent: Parent,
            ): Extent.Ratio? {
                if (shape.type != "frame" || !shape.proportionLock || shape === variant.root) {
                    return null
                }
                if (shape.width <= 0.0 || shape.height <= 0.0) return null
                val sizing: String =
                    if (horizontal) shape.horizontalSizing else shape.verticalSizing
                val dimension: String = if (horizontal) "width" else "height"
                if (sizing != "fix" || shape.tokens[dimension] != null) return null
                if (!fillsAxis(shape, !horizontal, parent)) return null
                val ratio = Arg(null, "${shape.width.format()}f / ${shape.height.format()}f")
                val arguments: List<Arg> =
                    if (horizontal) listOf(ratio, Arg("matchHeightConstraintsFirst", "true"))
                    else listOf(ratio)
                return Extent.Ratio(Call("aspectRatio", arguments))
            }

            /**
             * The lines that a fixed text shows before its ellipsis: its height by the height of
             * its lines, its font size by its line height. It is a whole number, as Penpot has no
             * other mark of how many lines a text is cut to; else it is a
             * [PenpotComponentRule.Sizes] problem, and null.
             */
            private fun fixedLines(shape: PenpotShape): Int? {
                val style: Map<String, String> = shape.textStyles.firstOrNull().orEmpty()
                val fontSize: Double? = style["fontSize"]?.toDoubleOrNull()?.takeIf { it > 0.0 }
                if (fontSize == null) {
                    problem(
                        PenpotComponentRule.Sizes,
                        "${shape.what()} is fixed at height ${shape.height.format()}, and has no " +
                            "font size to count its lines: set one, or set it to auto height",
                    )
                    return null
                }
                val line: Double = fontSize * lineHeight(style)
                val lines: Int = kotlin.math.round(shape.height / line).toInt()
                // The components file rounds the height and the line height to two decimals
                val tolerance: Double = RoundingError * (1 + lines * fontSize)
                if (lines > 0 && kotlin.math.abs(shape.height - lines * line) <= tolerance) {
                    return lines
                }
                val fewer: Int = (shape.height / line).toInt().coerceAtLeast(1)
                fun option(count: Int): String =
                    "${(count * line).format()} ($count ${if (count == 1) "line" else "lines"})"
                problem(
                    PenpotComponentRule.Sizes,
                    "${shape.what()} is fixed at height ${shape.height.format()}, which is " +
                        "${(shape.height / line).format()} lines of ${line.format()}: set its " +
                        "height to ${option(fewer)} or ${option(fewer + 1)} to cut it there with " +
                        "an ellipsis, or set it to auto height to wrap it",
                )
                return null
            }

            private fun lineHeight(style: Map<String, String>): Double =
                style["lineHeight"]?.toDoubleOrNull() ?: DefaultLineHeight

            /**
             * The text [shape] is one line in a [board] whose height is a token, without the place
             * for a second one, as the number of a badge.
             */
            private fun hasOnlyOneLine(shape: PenpotShape, board: PenpotShape?): Boolean {
                if (board == null || board.verticalSizing != "fix") return false
                if (board.tokens["height"] == null) return false
                val style: Map<String, String> = shape.textStyles.firstOrNull().orEmpty()
                val fontSize: Double = style["fontSize"]?.toDoubleOrNull() ?: return false
                val line: Double = fontSize * lineHeight(style)
                val padding: Double = listOf("p1", "p3").sumOf { board.padding[it] ?: 0.0 }
                return line > 0.0 &&
                    kotlin.math.round(shape.height / line).toInt() == 1 &&
                    board.height - padding < 2 * line
            }

            /**
             * How a text takes its lines, from how it grows in Penpot: auto width is one line of
             * the width of its content, a maximum width wraps it, auto height wraps it in all the
             * lines it needs, unless its [board] [hasOnlyOneLine], and fixed cuts it with an
             * ellipsis at its [fixedLines].
             */
            private fun lineArguments(
                shape: PenpotShape,
                parent: Parent,
                board: PenpotShape?,
            ): List<Arg> {
                val oneLine: List<Arg> = listOf(Arg("maxLines", "1"), Arg("softWrap", "false"))
                return when (shape.growType) {
                    "auto-width" -> {
                        if (fillsAxis(shape, horizontal = true, parent)) {
                            problem(
                                PenpotComponentRule.Sizes,
                                "${shape.what()} is auto width, as long as its text, and fills " +
                                    "the width: make it hug, or set it to auto height to wrap " +
                                    "it, or to fixed to cut it with an ellipsis",
                            )
                        }
                        if (shape.maxWidth != null) emptyList() else oneLine
                    }
                    "fixed" ->
                        fixedLines(shape)
                            ?.let { lines ->
                                imports += Imports.TextOverflow
                                listOf(
                                    Arg("maxLines", "$lines"),
                                    Arg("overflow", "TextOverflow.Ellipsis"),
                                )
                            }
                            .orEmpty()
                    else -> if (hasOnlyOneLine(shape, board)) oneLine else emptyList()
                }
            }

            /**
             * The alignment of a layer in a board without layout, or with an absolute position in
             * one with it, as `Alignment.TopEnd`, or null at the top start. It comes only from its
             * Penpot constraints, as Penpot resizes it: the edge of each one, where it is at no
             * distance, its center, or both edges, which it fills. Any other place is a
             * [PenpotComponentRule.Layout] problem, as a distance needs a token, which only the
             * padding of a layout has.
             */
            private fun boxAlignment(shape: PenpotShape, parent: PenpotShape): String? {
                val axes: List<AxisPlacement> =
                    listOf(
                        axisPlacement(shape, parent, horizontal = true),
                        axisPlacement(shape, parent, horizontal = false),
                    )
                val distances: List<Distance> =
                    axes.filter { it.constraint == null }.flatMap { it.distances }
                fun List<Distance>.text(): String {
                    val texts: List<String> = map {
                        val side: String =
                            if (it.value < 0) "outside the ${it.from}" else "from the ${it.from}"
                        "${kotlin.math.abs(it.value).format()} $side"
                    }
                    if (texts.size == 1) return texts.single()
                    return texts.dropLast(1).joinToString() + " and " + texts.last()
                }
                axes.forEach { axis ->
                    val constraint: String = axis.constraint ?: return@forEach
                    problem(
                        PenpotComponentRule.Layout,
                        "${shape.what()} is ${axis.distances.text()} of ${parent.what()}: set its " +
                            "constraint to $constraint, which is where it is",
                    )
                }
                if (distances.isNotEmpty()) {
                    val fix: String =
                        if (distances.any { it.value < 0 && it.from != BoardCenter }) {
                            "move it to the edge, or inside the board"
                        } else {
                            "put it in an `overlay` board over ${parent.what()}, with the " +
                                "constraints Left & Right and Top & Bottom at 0 from its edges, a " +
                                "flex layout, and a `space.*` token as its padding"
                        }
                    problem(
                        PenpotComponentRule.Layout,
                        "${shape.what()} is ${distances.text()} of ${parent.what()}: $fix",
                    )
                }
                val (horizontal: String, vertical: String) = axes.map { it.alignment }
                return when {
                    vertical == "Center" && horizontal == "Center" -> "Alignment.Center"
                    vertical == "Top" && horizontal == "Start" -> null
                    else -> "Alignment.$vertical$horizontal"
                }
            }

            /** Where [shape] is in [parent] along one axis, from its constraint. */
            private fun axisPlacement(
                shape: PenpotShape,
                parent: PenpotShape,
                horizontal: Boolean,
            ): AxisPlacement {
                val (start: String, end: String) =
                    if (horizontal) "left" to "right" else "top" to "bottom"
                val near: Double = if (horizontal) shape.x else shape.y
                val far: Double =
                    if (horizontal) parent.width - shape.width - near
                    else parent.height - shape.height - near
                fun atEdge(distance: Double): Boolean = kotlin.math.abs(distance) <= EdgeTolerance
                val offCenter: Double = (near - far) / 2
                val centered: Boolean = kotlin.math.abs(offCenter) <= CenterTolerance
                // The constraint of the place where the layer is, to name it in the problem
                val place: String? =
                    when {
                        atEdge(near) && atEdge(far) ->
                            if (horizontal) "Left & Right" else "Top & Bottom"
                        atEdge(near) -> if (horizontal) "Left" else "Top"
                        atEdge(far) -> if (horizontal) "Right" else "Bottom"
                        centered -> BoardCenter.replaceFirstChar(Char::uppercase)
                        else -> null
                    }
                fun placement(
                    alignment: String,
                    distances: List<Distance>,
                    constraint: String? = place,
                ): AxisPlacement =
                    if (distances.isEmpty()) AxisPlacement(alignment)
                    else AxisPlacement(alignment, distances, constraint)
                val first: String = if (horizontal) "Start" else "Top"
                val last: String = if (horizontal) "End" else "Bottom"
                val constraint: String =
                    if (horizontal) shape.horizontalConstraint else shape.verticalConstraint
                return when (constraint) {
                    start ->
                        placement(first, listOf(Distance(near, start)).filterNot { atEdge(near) })
                    end -> placement(last, listOf(Distance(far, end)).filterNot { atEdge(far) })
                    "center" ->
                        placement(
                            "Center",
                            listOf(Distance(kotlin.math.abs(offCenter), BoardCenter)).filterNot {
                                centered
                            },
                        )
                    "leftright",
                    "topbottom" ->
                        placement(
                            first,
                            listOf(Distance(near, start), Distance(far, end)).filterNot {
                                atEdge(it.value)
                            },
                            constraint = null,
                        )
                    else -> {
                        val options: String =
                            if (horizontal) "Left, Center, Right or Left & Right"
                            else "Top, Center, Bottom or Top & Bottom"
                        problem(
                            PenpotComponentRule.Layout,
                            "${shape.what()} has the constraint `$constraint` in " +
                                "${parent.what()}, which resizes it with the board: set it to " +
                                (place ?: options),
                        )
                        AxisPlacement(first)
                    }
                }
            }

            private fun padding(
                shape: PenpotShape,
                values: Map<String, Double>,
                keys: List<String>,
                what: String,
            ): Call? {
                val arguments: List<Arg> =
                    paddingArguments(shape, values, keys, what) ?: return null
                if (arguments.isEmpty()) return null
                imports += Imports.Padding
                return Call("padding", arguments)
            }

            /**
             * `PaddingValues(…)` of a padding, as the default or the override of `contentPadding`.
             */
            private fun paddingValues(
                shape: PenpotShape,
                values: Map<String, Double>,
                keys: List<String>,
                what: String,
                tokens: Map<String, String> = shape.tokens,
            ): String {
                imports += Imports.PaddingValues
                val arguments: List<Arg> =
                    paddingArguments(shape, values, keys, what, tokens)?.takeIf { it.isNotEmpty() }
                        ?: listOf(Arg(null, "0.dp")).also { imports += Imports.Dp }
                return Call("PaddingValues", arguments).inline()
            }

            /**
             * The arguments of `padding(…)` or `PaddingValues(…)`, none without padding, or null if
             * a side has no token.
             */
            private fun paddingArguments(
                shape: PenpotShape,
                values: Map<String, Double>,
                keys: List<String>,
                what: String,
                tokens: Map<String, String> = shape.tokens,
            ): List<Arg>? {
                // top, end, bottom, start, as Penpot's p1, p2, p3 and p4.
                val sides: List<String?> =
                    keys.zip(listOf("top", "end", "bottom", "start")).map { (key, side) ->
                        val value: Double = values[key] ?: 0.0
                        if (value == 0.0 && !canDiffer(tokens[key])) "0"
                        else if (value < 0.0) {
                            problem(
                                PenpotComponentRule.Layout,
                                "${shape.prefix()}$what $side ${value.format()} is negative, which " +
                                    "Compose doesn't draw: use an absolute position to overlap it",
                            )
                            null
                        } else
                            tokenReference(shape, tokens[key], TokenKind.Dp, key) {
                                "${shape.prefix()}$what $side ${value.format()} has no token: " +
                                    "apply a spacing token to it"
                            }
                    }
                val references: List<String> = sides.filterNotNull()
                if (references.size != sides.size) return null
                val (top, end, bottom, start) = references
                if (listOf(top, end, bottom, start).all { it == "0" }) return emptyList()
                fun dp(value: String): String =
                    if (value == "0") "0.dp".also { imports += Imports.Dp } else value
                return when {
                    top == end && end == bottom && bottom == start -> listOf(Arg(null, top))
                    start == end && top == bottom ->
                        listOfNotNull(
                            Arg("horizontal", start).takeIf { start != "0" },
                            Arg("vertical", top).takeIf { top != "0" },
                        )
                    else ->
                        listOf("start" to start, "top" to top, "end" to end, "bottom" to bottom)
                            .filter { it.second != "0" }
                            .map { Arg(it.first, dp(it.second)) }
                }
            }

            private fun arrangement(shape: PenpotShape, isRow: Boolean): Arg? {
                val gapKey: String = if (isRow) "columnGap" else "rowGap"
                val gapValue: Double = shape.gap[gapKey] ?: 0.0
                val designGap: String? =
                    if (!shape.isSet(gapKey, gapValue)) null
                    else
                        tokenReference(shape, shape.tokens[gapKey], TokenKind.Dp, gapKey) {
                            "${shape.prefix()}the gap ${gapValue.format()} has no token: apply " +
                                "a spacing token to it"
                        } ?: return null
                // The root of a component that takes its spacing spaces its layers by it
                val gap: String? =
                    if (shape === variant.root && style.spacing != null) {
                        styleDefault("spacing") {
                            designGap ?: "0.dp".also { imports += Imports.Dp }
                        }
                        "spacing"
                    } else designGap
                val argument: String = if (isRow) "horizontalArrangement" else "verticalArrangement"
                val value: String? =
                    when (shape.justifyContent) {
                        "start" -> gap?.let { "Arrangement.spacedBy($it)" }
                        "center" ->
                            if (gap == null) "Arrangement.Center"
                            else {
                                val alignment: String =
                                    if (isRow) "Alignment.CenterHorizontally"
                                    else "Alignment.CenterVertically"
                                imports += Imports.Alignment
                                "Arrangement.spacedBy($gap, $alignment)"
                            }
                        "end" ->
                            if (gap == null) if (isRow) "Arrangement.End" else "Arrangement.Bottom"
                            else {
                                imports += Imports.Alignment
                                "Arrangement.spacedBy($gap, ${if (isRow) "Alignment.End" else "Alignment.Bottom"})"
                            }
                        "space-between" -> spread("Arrangement.SpaceBetween", gap)
                        "space-around" -> spread("Arrangement.SpaceAround", gap)
                        "space-evenly" -> spread("Arrangement.SpaceEvenly", gap)
                        else -> {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}justify `${shape.justifyContent}` is not " +
                                    "supported: use start, center, end or a space between, " +
                                    "around or evenly",
                            )
                            null
                        }
                    }
                if (value == null) return null
                imports += Imports.Arrangement
                return Arg(argument, value)
            }

            /**
             * An [arrangement] that spreads the layers, with the [gap] as the minimum space between
             * them, as in Penpot: Compose's ones have none, so a layer that fills the rest, or a
             * long text, would touch the next one.
             */
            private fun spread(arrangement: String, gap: String?): String {
                if (gap == null) return arrangement
                imports += MinimumGapImports
                // A class of each file, as private classes of a package can't share a name
                val gapClass = "$functionName$MinimumGapClass"
                helpers += MinimumGap.replace(MinimumGapClass, gapClass)
                return "$gapClass($arrangement, $gap)"
            }

            /** The gap between the lines of a flex layout that wraps. */
            private fun crossArrangement(shape: PenpotShape, isRow: Boolean): Arg? {
                val gapKey: String = if (isRow) "rowGap" else "columnGap"
                val gapValue: Double = shape.gap[gapKey] ?: 0.0
                if (!shape.isSet(gapKey, gapValue)) return null
                val gap: String =
                    tokenReference(shape, shape.tokens[gapKey], TokenKind.Dp, gapKey) {
                        "${shape.prefix()}the gap ${gapValue.format()} has no token: apply a " +
                            "spacing token to it"
                    } ?: return null
                imports += Imports.Arrangement
                return Arg(
                    if (isRow) "verticalArrangement" else "horizontalArrangement",
                    "Arrangement.spacedBy($gap)",
                )
            }

            private fun alignment(shape: PenpotShape, isRow: Boolean): Arg? {
                val value: String =
                    when (shape.alignItems) {
                        "start" -> return null
                        "center" ->
                            if (isRow) "Alignment.CenterVertically"
                            else "Alignment.CenterHorizontally"
                        "end" -> if (isRow) "Alignment.Bottom" else "Alignment.End"
                        else -> {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}align items `${shape.alignItems}` is not " +
                                    "supported: use fill on the layers instead",
                            )
                            return null
                        }
                    }
                imports += Imports.Alignment
                return Arg(if (isRow) "verticalAlignment" else "horizontalAlignment", value)
            }

            /**
             * The Compose shape of the corners, or null if they are square: `shape` at the root of
             * a component that takes it, with the design's shape as its default, and in the layers
             * that follow its corners.
             */
            private fun shapeOf(shape: PenpotShape): String? {
                val followsRoot: Boolean =
                    shape === variant.root ||
                        (shape.component == null && shape.name in style.shapeLayers)
                if (followsRoot && style.shape) {
                    styleDefault("shape") {
                        designShape(variant.root)
                            ?: "RectangleShape".also { imports += Imports.RectangleShape }
                    }
                    return "shape"
                }
                return designShape(shape)
            }

            /**
             * A layer of [board] that paints reaches one of its rounded corners, where the layer
             * and the fill of the board would be cut on their own.
             */
            private fun reachesCorner(board: PenpotShape): Boolean =
                board.children.any { child -> paints(child) && reachesCorner(board, child) }

            private fun paints(shape: PenpotShape): Boolean =
                isPicture(shape) ||
                    shape.fills.isNotEmpty() ||
                    shape.strokes.isNotEmpty() ||
                    shape.children.any(::paints)

            /**
             * [child] reaches a rounded corner of [board]: placed by its position, it overlaps the
             * square of the corner; in a flex layout, it spans the board across, without padding at
             * the corner, and it is the first or the last layer of the flow, or spans it too.
             */
            private fun reachesCorner(board: PenpotShape, child: PenpotShape): Boolean {
                val (topLeft: Double, topRight: Double, bottomRight: Double, bottomLeft: Double) =
                    RadiusKeys.map { board.radius[it] ?: 0.0 }
                if (!board.hasFlow || child.isAbsolute) {
                    fun overlaps(x: Double, y: Double, radius: Double): Boolean =
                        radius > 0.0 &&
                            child.x < x + radius &&
                            child.x + child.width > x &&
                            child.y < y + radius &&
                            child.y + child.height > y
                    return overlaps(0.0, 0.0, topLeft) ||
                        overlaps(board.width - topRight, 0.0, topRight) ||
                        overlaps(
                            board.width - bottomRight,
                            board.height - bottomRight,
                            bottomRight,
                        ) ||
                        overlaps(0.0, board.height - bottomLeft, bottomLeft)
                }
                if (board.layout != "flex") return false
                val (top: Double, right: Double, bottom: Double, left: Double) =
                    PaddingKeys.map { board.padding[it] ?: 0.0 }
                val isRow: Boolean = board.flexDirection.startsWith("row")
                val isReversed: Boolean = board.flexDirection.endsWith("reverse")
                fun spans(sizing: String, size: Double, available: Double): Boolean =
                    sizing == "fill" || kotlin.math.abs(size - available) <= SizeTolerance
                val spansAcross: Boolean =
                    if (isRow)
                        spans(child.verticalSizing, child.height, board.height - top - bottom)
                    else spans(child.horizontalSizing, child.width, board.width - left - right)
                if (!spansAcross) return false
                val flow: List<PenpotShape> = board.children.filterNot { it.isAbsolute }
                val spansAlong: Boolean =
                    if (isRow)
                        spans(child.horizontalSizing, child.width, board.width - left - right)
                    else spans(child.verticalSizing, child.height, board.height - top - bottom)
                val justify: String = board.justifyContent
                val atStart: Boolean =
                    spansAlong ||
                        (child === flow.first() && justify in setOf("start", "space-between"))
                val atEnd: Boolean =
                    spansAlong ||
                        (child === flow.last() && justify in setOf("end", "space-between"))
                val (flowStart: Boolean, flowEnd: Boolean) =
                    if (isReversed) atEnd to atStart else atStart to atEnd
                val touchesTop: Boolean = top == 0.0 && (isRow || flowStart)
                val touchesBottom: Boolean = bottom == 0.0 && (isRow || flowEnd)
                val touchesLeft: Boolean = left == 0.0 && (!isRow || flowStart)
                val touchesRight: Boolean = right == 0.0 && (!isRow || flowEnd)
                return (touchesTop && touchesLeft && topLeft > 0.0) ||
                    (touchesTop && touchesRight && topRight > 0.0) ||
                    (touchesBottom && touchesRight && bottomRight > 0.0) ||
                    (touchesBottom && touchesLeft && bottomLeft > 0.0)
            }

            /** The design of [shape] isn't a rectangle: it is a circle, or it has a radius. */
            private fun hasCorners(shape: PenpotShape): Boolean =
                shape.type == "circle" || RadiusKeys.any { shape.isSet(it, shape.radius[it]) }

            /** The shape of the corners of [shape], or null if they are square. */
            private fun designShape(shape: PenpotShape, where: PenpotShape = shape): String? {
                if (shape.type == "circle") {
                    imports += Imports.CircleShape
                    return "CircleShape"
                }
                val corners: List<String?> = RadiusKeys.map { key ->
                    val value: Double = shape.radius[key] ?: 0.0
                    if (!shape.isSet(key, value)) "0"
                    else
                        tokenReference(where, shape.tokens[key], TokenKind.Dp, key) {
                            "${where.prefix()}the radius ${value.format()} has no token: apply a " +
                                "radius token to it"
                        }
                }
                val values: List<String> = corners.filterNotNull()
                if (values.size != corners.size) return null
                if (values.all { it == "0" }) return null
                imports += Imports.RoundedCornerShape
                if (values.distinct().size == 1) return "RoundedCornerShape(${values.first()})"
                fun dp(value: String): String =
                    if (value == "0") "0.dp".also { imports += Imports.Dp } else value
                val (topStart, topEnd, bottomEnd, bottomStart) = values.map(::dp)
                return "RoundedCornerShape(topStart = $topStart, topEnd = $topEnd, " +
                    "bottomEnd = $bottomEnd, bottomStart = $bottomStart)"
            }

            /**
             * Layer blur, opacity, drop shadows, fill, inner shadows and stroke, in that order, as
             * Penpot draws them: each modifier draws under the next ones. Compose's `alpha` clips
             * the layer to its bounds, so it goes inside the blur, which spreads out of them: the
             * blur of a translucent layer is the translucent blur of the layer.
             */
            /**
             * The decoration of a layer, its blur, opacity, shadows, fill and border, and [clip],
             * the shape that it cuts its layers to. If a layer reaches a corner, [isCovered], the
             * fill and the layers are cut together, see [clipOnce].
             */
            private fun decoration(
                shape: PenpotShape,
                shapeExpression: String?,
                clip: String? = null,
                isCovered: Boolean = false,
            ): List<Call> {
                val modifiers: MutableList<Call> = mutableListOf()
                shape.blur?.let { blur -> blur(shape, blur)?.let { modifiers += it } }
                if (shape.isSet("opacity", shape.opacity, nothing = 1.0)) {
                    tokenReference(shape, shape.tokens["opacity"], TokenKind.Float, "opacity") {
                            "${shape.prefix()}the opacity ${shape.opacity.format()} has no " +
                                "token: apply an opacity token to it"
                        }
                        ?.let { opacity ->
                            imports += Imports.Alpha
                            modifiers += Call("alpha", listOf(Arg(null, opacity)))
                        }
                }
                fun shapeArgument(): String =
                    shapeExpression ?: "RectangleShape".also { imports += Imports.RectangleShape }
                val shadowToken: String? = shape.tokens["shadow"]
                val innerShadows: MutableList<Call> = mutableListOf()
                // A drop shadow under a translucent fill would show through it
                val outside: Boolean =
                    if (shape === variant.root) hasTranslucentRoot else hasTranslucentFill(shape)
                val hasShadow: Boolean =
                    shape.shadows.isNotEmpty() ||
                        hasTokenShadow(shape, inner = false) ||
                        hasTokenShadow(shape, inner = true)
                val takesShadows: Boolean =
                    shape === variant.root && (style.shadows || style.innerShadows)
                if (takesShadows) {
                    // The root of a component that takes its shadows draws them
                    val (inner: List<PenpotShadow>, drop: List<PenpotShadow>) =
                        shape.shadows.partition { it.isInner }
                    if (style.shadows) {
                        styleDefault("shadows") { shadowList(shape, drop, inner = false) }
                        modifiers += dropShadowsCall(outside, shapeArgument())
                    }
                    if (style.innerShadows) {
                        styleDefault("innerShadows") { shadowList(shape, inner, inner = true) }
                        innerShadows += innerShadowsCall(shapeArgument())
                    }
                } else if (hasShadow && shadowToken != null && isShadowLayers(shadowToken)) {
                    // A shadow token of several layers draws its drop and inner lists
                    tokenReference(shape, shadowToken, TokenKind.Shadow, "shadow")?.let { layers ->
                        modifiers += dropShadowsCall(outside, shapeArgument(), "$layers.drop")
                        innerShadows += innerShadowsCall(shapeArgument(), "$layers.inner")
                    }
                } else if (hasShadow && shadowToken != null) {
                    // A shadow token is one shadow
                    tokenReference(shape, shadowToken, TokenKind.Shadow, "shadow")?.let { shadow ->
                        val inner: Boolean =
                            shape.shadows.all { it.isInner } &&
                                !hasTokenShadow(shape, inner = false)
                        when {
                            inner ->
                                innerShadows += shadowCall(inner = true, shapeArgument(), shadow)
                            outside ->
                                modifiers +=
                                    dropShadowsCall(outside, shapeArgument(), "listOf($shadow)")
                            else -> modifiers += shadowCall(inner = false, shapeArgument(), shadow)
                        }
                    }
                } else {
                    val (inner: List<PenpotShadow>, drop: List<PenpotShadow>) =
                        shape.shadows.partition { it.isInner }
                    if (outside && drop.isNotEmpty()) {
                        val shadows: String = shadowList(shape, drop, inner = false)
                        modifiers += dropShadowsCall(outside, shapeArgument(), shadows)
                    } else {
                        // Penpot's first shadow is on top, so it is drawn last
                        drop.reversed().forEach { layer ->
                            val shadow: String = shadow(shape, layer) ?: return@forEach
                            modifiers += shadowCall(inner = false, shapeArgument(), shadow)
                        }
                    }
                    inner.reversed().forEach { layer ->
                        val shadow: String = shadow(shape, layer) ?: return@forEach
                        innerShadows += shadowCall(inner = true, shapeArgument(), shadow)
                    }
                }
                val together: Boolean = clip != null && isCovered
                val fill: Call? = background(shape, shapeExpression.takeIf { !together })
                if (together && clip != null && fill != null) {
                    // The border is over the fill and the layers, out of the cut
                    modifiers += border(shape, shapeExpression)
                    modifiers += clipOnce(clip)
                    modifiers += fill
                    modifiers += innerShadows
                    return modifiers
                }
                fill?.let { modifiers += it }
                modifiers += innerShadows
                modifiers += border(shape, shapeExpression)
                if (clip != null) {
                    imports += Imports.Clip
                    modifiers += Call("clip", listOf(Arg(null, clip)))
                }
                return modifiers
            }

            /**
             * Cuts the fill of a layer and the layers over it to [clip] once, as Penpot: a fill cut
             * to the same corners as a photo over it would show at their antialiased edge, as a
             * thin ring, as each one is cut on its own. They are drawn in an offscreen layer, which
             * the outline of the shape cuts.
             */
            private fun clipOnce(clip: String): Call {
                imports += ClipOnceImports
                helpers += ClipOnce
                return Call("clipOnce", listOf(Arg(null, clip)))
            }

            /**
             * A layer blur, as Haze's blur of the content of the layer, which spreads out of its
             * bounds as Penpot's does. Penpot blurs with a Gaussian of deviation σ, its value, and
             * Haze, as Compose's `BlurEffect`, with σ = 0.57735 × radius + 0.5, so the radius is (σ
             * − 0.5) / 0.57735.
             */
            private fun blur(shape: PenpotShape, blur: PenpotBlur): Call? {
                if (blur.type != "layer-blur") {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}the blur `${blur.type}` is not supported: use a layer " +
                            "blur, or remove it",
                    )
                    return null
                }
                if (blur.value <= 0.0) return null
                val radius: Double =
                    ((blur.value - BlurSigmaOffset) / BlurSigmaScale).coerceAtLeast(0.0)
                val value: String = blur.value.format()
                val name = "LayerBlur${value.replace(".", "_")}"
                imports += HazeBlurImports
                helpers +=
                    """
                    |/** Penpot's layer blur $value, a Gaussian of σ $value: Haze's radius ${radius.format()}. */
                    |private val $name: HazeBlurStyle = HazeBlurStyle {
                    |    blurRadius(${radius.format()}.dp)
                    |    noiseFactor(0f)
                    |    colorEffects(emptyList())
                    |    blurredEdgeTreatment(BlurredEdgeTreatment.Unbounded)
                    |}
                    |"""
                        .trimMargin()
                return Call(
                    "hazeBlur",
                    listOf(Arg("input", "HazeInput.Content"), Arg("style", name)),
                )
            }

            /**
             * A shadow without a token: `Shadow(…)` with its values. Penpot's blur is the blur
             * radius, as in the shadow tokens.
             */
            private fun shadow(shape: PenpotShape, layer: PenpotShadow): String? {
                // Compose shrinks a rectangle and equal corners by a negative spread, not a path
                val corners: List<Double> = RadiusKeys.map { shape.radius[it] ?: 0.0 }
                if (
                    !layer.isInner &&
                        layer.spread < 0 &&
                        shape.type != "circle" &&
                        corners.distinct().size > 1
                ) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}its drop shadow has the spread ${layer.spread.format()} " +
                            "and corners that aren't equal, which Compose doesn't shrink: give it " +
                            "equal corners, or a spread of 0 or more",
                    )
                    return null
                }
                val color: String =
                    rawColor(layer.color, layer.opacity)
                        ?: run {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}the shadow color `${layer.color}` is not a " +
                                    "color: set one",
                            )
                            return null
                        }
                imports += listOf(Imports.Shadow, Imports.Color, Imports.Dp)
                val arguments: MutableList<String> =
                    mutableListOf("radius = ${dp(layer.blur)}", "color = $color")
                if (layer.spread != 0.0) arguments += "spread = ${dp(layer.spread)}"
                if (layer.offsetX != 0.0 || layer.offsetY != 0.0) {
                    imports += Imports.DpOffset
                    arguments += "offset = DpOffset(${dp(layer.offsetX)}, ${dp(layer.offsetY)})"
                }
                return "Shadow(${arguments.joinToString()})"
            }

            private fun dp(value: Double): String =
                if (value < 0) "(${value.format()}).dp" else "${value.format()}.dp"

            /**
             * `listOf(…)` of the shadow [layers] of [shape], the top one first: its shadow token,
             * which is one shadow, or a `Shadow(…)` for each layer; `emptyList()` without layers.
             */
            private fun shadowList(
                shape: PenpotShape,
                layers: List<PenpotShadow>,
                inner: Boolean,
                tokens: Map<String, String> = shape.tokens,
            ): String {
                val token: String? = tokens["shadow"]
                if (layers.isEmpty() && !hasTokenShadow(shape, inner)) return "emptyList()"
                if (token != null && isShadowLayers(token)) {
                    tokenReference(shape, token, TokenKind.Shadow, "shadow")?.let {
                        return if (inner) "$it.inner" else "$it.drop"
                    }
                }
                if (token != null && shape.shadows.all { it.isInner == inner }) {
                    tokenReference(shape, token, TokenKind.Shadow, "shadow")?.let {
                        return "listOf($it)"
                    }
                }
                imports += Imports.Shadow
                return layers
                    .mapNotNull { shadow(shape, it) }
                    .joinToString(prefix = "listOf(", postfix = ")")
            }

            /** The call that draws one drop or [inner] shadow. */
            private fun shadowCall(inner: Boolean, shapeExpression: String, shadow: String): Call {
                imports += if (inner) Imports.InnerShadow else Imports.DropShadow
                return Call(
                    if (inner) "innerShadow" else "dropShadow",
                    listOf(Arg("shape", shapeExpression), Arg("shadow", shadow)),
                )
            }

            /**
             * The call that draws the drop [shadows], of a component that takes them by default, a
             * private helper that draws a list of shadows, the top one last. With [outside], it
             * draws them only out of the outline, as Compose's `dropShadow` also paints the area
             * under the layer.
             */
            private fun dropShadowsCall(
                outside: Boolean,
                shapeExpression: String,
                shadows: String = "shadows",
            ): Call {
                if (!outside) {
                    imports += listOf(Imports.Modifier, Imports.Shadow, Imports.Shape)
                    imports += Imports.DropShadow
                    helpers += shadowsHelper("drop")
                    return Call(
                        "dropShadows",
                        listOf(Arg(null, shapeExpression), Arg(null, shadows)),
                    )
                }
                imports += OuterDropShadowsImports
                helpers += OuterDropShadows
                return Call(
                    "outerDropShadows",
                    listOf(Arg(null, shapeExpression), Arg(null, shadows)),
                )
            }

            /** The call that draws the inner [shadows], as [dropShadowsCall] the drop ones. */
            private fun innerShadowsCall(
                shapeExpression: String,
                shadows: String = "innerShadows",
            ): Call {
                imports += listOf(Imports.Modifier, Imports.Shadow, Imports.Shape)
                imports += Imports.InnerShadow
                helpers += shadowsHelper("inner")
                return Call("innerShadows", listOf(Arg(null, shapeExpression), Arg(null, shadows)))
            }

            /** The helper that draws a list of shadows of a [kind], `drop` or `inner`. */
            private fun shadowsHelper(kind: String): String =
                """
                |/** Draws the $kind [shadows] of [shape], as Penpot: the first one on top. */
                |private fun Modifier.${kind}Shadows(shape: Shape, shadows: List<Shadow>): Modifier =
                |    shadows.asReversed().fold(this) { modifier, shadow -> modifier.${kind}Shadow(shape, shadow) }
                |"""
                    .trimMargin()

            /**
             * The fill: a color token, or a gradient; at the root of a component that takes it, its
             * container color or brush, with the design's fill as its default.
             */
            private fun background(shape: PenpotShape, shapeExpression: String?): Call? {
                if (shape.fills.size > 1) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}it has ${shape.fills.size} fills: use one",
                    )
                    return null
                }
                val fill: JsonObject? = shape.fills.singleOrNull()
                // The argument, `color` or `brush`, and its value
                val value: Pair<String, String>? =
                    when {
                        fill == null -> null
                        // The glow of a photo is a layer, as a default can't read its color
                        fill.containsKey("gradient") &&
                            marks.shadowFromImage &&
                            shape === variant.root -> {
                            problem(
                                PenpotComponentRule.Annotations,
                                "the root board: the annotation has " +
                                    "`${PenpotMarks.mark(PenpotMarks.ShadowFromImage)}`, and its " +
                                    "fill is a gradient, which the color of the photo can't " +
                                    "change: put the glow in a layer under the photo",
                            )
                            return null
                        }
                        fill.containsKey("gradient") ->
                            gradient(shape, shape, fill, inImageColor = marks.shadowFromImage)
                                ?.let { "brush" to it }
                        else -> {
                            val color: String = fill.text("color")
                            tokenReference(shape, shape.tokens["fill"], TokenKind.Color, "fill") {
                                    "${shape.prefix()}the fill $color has no token: apply a " +
                                        "color token to it"
                                }
                                ?.let { color ->
                                    val isRoot: Boolean = shape === variant.root
                                    "color" to if (isRoot) color else layerColor(shape, color)
                                }
                        }
                    }
                if (shape === variant.root && style.container != null) {
                    imports += Imports.Background
                    val brush: Boolean = style.container == "Brush"
                    styleDefault(style.containerName) {
                        when {
                            value == null && brush ->
                                "SolidColor(Color.Transparent)"
                                    .also {
                                        imports += Imports.SolidColor
                                    }
                            value == null -> "Color.Transparent"
                            brush && value.first == "color" ->
                                "SolidColor(${value.second})".also { imports += Imports.SolidColor }
                            else -> value.second
                        }
                    }
                    val fillShape: String? =
                        if (brush) shapeExpression else fillShape(shape, shapeExpression)
                    return Call(
                        "background",
                        listOfNotNull(
                            Arg(if (brush) "brush" else "color", style.containerName),
                            fillShape?.let { Arg("shape", it) },
                        ),
                    )
                }
                if (value == null) return null
                imports += Imports.Background
                val fillShape: String? =
                    if (value.first == "color") fillShape(shape, shapeExpression)
                    else shapeExpression
                return Call(
                    "background",
                    listOfNotNull(
                        Arg(value.first, value.second),
                        fillShape?.let { Arg("shape", it) },
                    ),
                )
            }

            /**
             * The shape of a fill, and of the content of a board that clips it, which end under the
             * middle of the opaque inner border of the layer, if it has one: with the same edge
             * both are antialiased there, and the fill shows as a line around the border, as a dark
             * corner around a white one.
             */
            private fun fillShape(shape: PenpotShape, shapeExpression: String?): String? {
                if (shapeExpression == null) return null
                val stroke: JsonObject? = shape.strokes.singleOrNull()
                val isInner: Boolean =
                    stroke?.text("alignment").orEmpty().ifEmpty { "inner" } == "inner"
                if (!isInner) return shapeExpression
                fun isOpaque(token: String?): Boolean =
                    token != null && !themes.canBeTranslucent(token)
                val border: String =
                    if (shape === variant.root && style.border) {
                        val colors: List<String?> =
                            component.variants.map { it.root.tokens["strokeColor"] } +
                                copiesByComponent[component.name].orEmpty().map {
                                    it.overrides?.tokens?.get("strokeColor")
                                }
                        if (colors.none(::isOpaque)) return shapeExpression
                        "border"
                    } else {
                        val isSolid: Boolean =
                            stroke?.text("style").orEmpty().ifEmpty { "solid" } == "solid"
                        if (stroke == null || !isSolid || !isOpaque(shape.tokens["strokeColor"])) {
                            return shapeExpression
                        }
                        // `border` reports the tokens that the stroke misses
                        val color: String =
                            tokenReference(
                                shape,
                                shape.tokens["strokeColor"],
                                TokenKind.Color,
                                "strokeColor",
                            ) ?: return shapeExpression
                        val width: String =
                            tokenReference(
                                shape,
                                shape.strokeWidthToken,
                                TokenKind.Dp,
                                "strokeWidth",
                            ) ?: return shapeExpression
                        imports += Imports.BorderStroke
                        "BorderStroke($width, $color)"
                    }
                imports += FillShapeImports
                // A class of each file, as private classes of a package can't share a name
                val shapeClass = "$functionName$FillShapeClass"
                helpers += FillShape.replace(FillShapeClass, shapeClass)
                return "$shapeClass($shapeExpression, $border)"
            }

            /**
             * A gradient fill of [values], as `ChipFractionGradient(…)`: its ends are fractions of
             * the size, as Penpot keeps them, and its colors are raw, as Penpot can't bind tokens
             * to the stops of a gradient.
             */
            private fun gradient(
                shape: PenpotShape,
                values: PenpotShape,
                fill: JsonObject,
                inImageColor: Boolean = false,
            ): String? {
                val gradient: JsonObject = fill["gradient"] as? JsonObject ?: return null
                fun number(key: String, default: Double = 0.0): Double =
                    (gradient[key] as? JsonPrimitive)?.doubleOrNull ?: default
                val type: String = gradient.text("type")
                val radial: Boolean =
                    when (type) {
                        "linear" -> false
                        "radial" -> {
                            val square: Boolean =
                                kotlin.math.abs(values.width - values.height) <= SizeTolerance
                            if (!square || kotlin.math.abs(number("width", 1.0) - 1.0) > 0.01) {
                                problem(
                                    PenpotComponentRule.Unsupported,
                                    "${shape.prefix()}its radial gradient is in a layer of " +
                                        "${values.width.format()} × ${values.height.format()}, " +
                                        "with width ${number("width", 1.0).format()}: use a " +
                                        "square layer and the width 1, or a linear gradient",
                                )
                                return null
                            }
                            true
                        }
                        else -> {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}the gradient `$type` is not supported: use a " +
                                    "linear or a radial one",
                            )
                            return null
                        }
                    }
                val opacity: Double = (fill["opacity"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
                val stops: List<String> =
                    (gradient["stops"] as? JsonArray)
                        .orEmpty()
                        .mapNotNull { it as? JsonObject }
                        .sortedBy { (it["offset"] as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
                        .map { stop ->
                            val offset: Double =
                                (stop["offset"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                            val stopOpacity: Double =
                                (stop["opacity"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
                            val color: String =
                                rawColor(stop.text("color"), stopOpacity * opacity)
                                    ?: run {
                                        problem(
                                            PenpotComponentRule.Unsupported,
                                            "${shape.prefix()}the gradient color " +
                                                "`${stop.text("color")}` is not a color: set one",
                                        )
                                        return null
                                    }
                            "${offset.format()}f to $color"
                        }
                imports += FractionGradientImports
                // A class of each file, as private classes of a package can't share a name
                val gradientClass = "$functionName$FractionGradientClass"
                helpers += FractionGradient.replace(FractionGradientClass, gradientClass)
                fun offset(x: String, y: String): String =
                    "Offset(${number(x).format()}f, ${number(y).format()}f)"
                // The glow of a photo is in its color, with the design's tones as the fallback
                val imageStops: String =
                    if (!inImageColor) ""
                    else {
                        usesImageColor = true
                        imports += StopsInImageColorImports
                        helpers += StopsInImageColor
                        ".inImageColorTones($ImageColor)"
                    }
                return "$gradientClass(start = ${offset("startX", "startY")}, " +
                    "end = ${offset("endX", "endY")}, " +
                    "stops = listOf(${stops.joinToString()})$imageStops" +
                    (if (radial) ", radial = true" else "") +
                    ")"
            }

            /**
             * The stroke: `border` inside, or a helper that draws it outside or centered on the
             * outline; at the root of a component that takes it, its border, with the design's
             * stroke as its default.
             */
            private fun border(shape: PenpotShape, shapeExpression: String?): List<Call> {
                if (shape.strokes.size > 1) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}it has ${shape.strokes.size} strokes: use one",
                    )
                    return emptyList()
                }
                val stroke: JsonObject? = shape.strokes.singleOrNull()
                val alignment: String = stroke?.text("alignment")?.ifEmpty { null } ?: "inner"
                fun shapeArgument(): String =
                    shapeExpression ?: "RectangleShape".also { imports += Imports.RectangleShape }
                if (shape === variant.root && style.border) {
                    styleDefault("border") {
                        stroke?.let {
                            borderStroke(shape, it, shape.tokens, shape.strokeWidthToken)
                        } ?: "null"
                    }
                    return listOf(borderHelper(alignment, "border", shapeArgument()))
                }
                if (stroke == null) return emptyList()
                val strokeStyle: String = stroke.text("style").ifEmpty { "solid" }
                if (strokeStyle == "dashed") {
                    if (alignment != "inner") {
                        problem(
                            PenpotComponentRule.Unsupported,
                            "${shape.prefix()}the dashed stroke is `$alignment`: align it inside",
                        )
                        return emptyList()
                    }
                    val (width: String, color: String) =
                        strokeTokens(shape, stroke, shape.tokens, shape.strokeWidthToken)
                            ?: return emptyList()
                    imports += DashedBorderImports
                    if (canBeHairline(shape.strokeWidthToken)) {
                        helpers -= DashedBorder
                        helpers += DashedBorderOrNone
                    } else if (DashedBorderOrNone !in helpers) {
                        helpers += DashedBorder
                    }
                    return listOf(
                        Call(
                            "dashedBorder",
                            listOf(
                                Arg("width", width),
                                Arg("color", color),
                                Arg("shape", shapeArgument()),
                            ),
                        )
                    )
                }
                if (alignment == "inner" && !canBeHairline(shape.strokeWidthToken)) {
                    val (width: String, color: String) =
                        strokeTokens(shape, stroke, shape.tokens, shape.strokeWidthToken)
                            ?: return emptyList()
                    imports += Imports.Border
                    return listOf(
                        Call(
                            "border",
                            listOfNotNull(
                                Arg("width", width),
                                Arg("color", color),
                                shapeExpression?.let { Arg("shape", it) },
                            ),
                        )
                    )
                }
                val border: String =
                    borderStroke(shape, stroke, shape.tokens, shape.strokeWidthToken)
                        ?: return emptyList()
                return listOf(borderHelper(alignment, border, shapeArgument()))
            }

            /** `innerBorder`, `outerBorder` or `centerBorder`, which draw a `BorderStroke?`. */
            private fun borderHelper(alignment: String, border: String, shape: String): Call {
                imports += Imports.BorderStroke
                val function: String =
                    when (alignment) {
                        "outer" ->
                            "outerBorder"
                                .also {
                                    imports += OuterBorderImports
                                    helpers += OuterBorder
                                }
                        "center" ->
                            "centerBorder"
                                .also {
                                    imports += CenterBorderImports
                                    helpers += CenterBorder
                                }
                        else ->
                            "innerBorder"
                                .also {
                                    imports += InnerBorderImports
                                    helpers += InnerBorder
                                }
                    }
                return Call(function, listOf(Arg(null, border), Arg(null, shape)))
            }

            /** `BorderStroke(width, color)` of a solid stroke, with its tokens. */
            private fun borderStroke(
                shape: PenpotShape,
                stroke: JsonObject,
                tokens: Map<String, String>,
                widthToken: String?,
            ): String? {
                val strokeStyle: String = stroke.text("style").ifEmpty { "solid" }
                if (strokeStyle != "solid") {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}the stroke is `$strokeStyle`, and only a solid one is " +
                            "supported here: make it solid",
                    )
                    return null
                }
                val (width: String, color: String) =
                    strokeTokens(shape, stroke, tokens, widthToken) ?: return null
                imports += Imports.BorderStroke
                val border = "BorderStroke($width, $color)"
                if (!canBeHairline(widthToken)) return border
                imports += Imports.Dp
                return "$border.takeIf { it.width > 0.dp }"
            }

            /** The width of a stroke is 0 in some theme, which Compose draws as a hairline. */
            private fun canBeHairline(widthToken: String?): Boolean =
                widthToken != null && themes.canBe(widthToken, 0.0)

            /** The width and color tokens of a stroke, or null with a problem. */
            private fun strokeTokens(
                shape: PenpotShape,
                stroke: JsonObject,
                tokens: Map<String, String>,
                widthToken: String?,
            ): Pair<String, String>? {
                val strokeStyle: String = stroke.text("style").ifEmpty { "solid" }
                if (stroke.containsKey("gradient")) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}its stroke is a gradient, which is not supported: apply a " +
                            "color token to it",
                    )
                    return null
                }
                if (strokeStyle != "solid" && strokeStyle != "dashed") {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}the stroke is `$strokeStyle`, and only solid and dashed " +
                            "ones are supported: use one of them",
                    )
                }
                val width: Double = (stroke["width"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
                val color: String? =
                    tokenReference(shape, tokens["strokeColor"], TokenKind.Color, "strokeColor") {
                        "${shape.prefix()}the stroke ${stroke.text("color")} has no token: apply a " +
                            "color token to it"
                    }
                val widthReference: String? =
                    tokenReference(shape, widthToken, TokenKind.Dp, "strokeWidth") {
                        "${shape.prefix()}the stroke width ${width.format()} has no token: apply a " +
                            "border width token to it"
                    }
                if (color == null || widthReference == null) return null
                return widthReference to color
            }

            /**
             * A click. A component marked as `@clickable` calls a nullable lambda, and it isn't
             * clickable without it: `combinedClickable`, `selectable` for one of several, as a tab,
             * or `toggleable` for one that is on or off, with the role of the mark for
             * accessibility, the parameters of Compose and the indication of the theme,
             * `LocalIndication`. A layer inside with a click interaction in Penpot is `clickable`.
             * [clipShape] is the shape that the press is drawn in, if the layer isn't clipped yet.
             * With a [source], another layer draws it: see [press].
             */
            private fun click(
                shape: PenpotShape,
                clipShape: String?,
                source: String? = null,
            ): List<Call> {
                if (shape !== variant.root) return layerClick(shape, clipShape, source)
                val clickable: PenpotClickable = marks.clickable ?: return emptyList()
                val (name: String, type: String) = callback(clickable)
                val lambda: String =
                    param(
                        shape,
                        type = type,
                        kind = ParamKind.Click,
                        doc =
                            if (clickable.isToggleable) {
                                "called with the new state on a click, or null if it isn't clickable."
                            } else {
                                "called on a click, or null if it isn't clickable."
                            },
                        name = name,
                        checkLayerName = false,
                    ) ?: return emptyList()
                val role: Arg? =
                    clickable.role?.let {
                        imports += Imports.Role
                        Arg("role", "Role.$it")
                    }
                val enabled: String =
                    behavior(shape, "enabled", "Boolean", "true", "if a click does something.")
                        ?: return emptyList()
                val hasOptions: Boolean = !clickable.isSelectable && !clickable.isToggleable
                val options: List<Arg> =
                    ClickOptions.filter { hasOptions }
                        .map { option ->
                            val parameter: String =
                                behavior(
                                    shape,
                                    option.name,
                                    option.type,
                                    option.default,
                                    option.doc,
                                ) ?: return emptyList()
                            Arg(option.name, parameter)
                        }
                val interactionSource: String = interactionSource(shape) ?: return emptyList()
                val function: String =
                    when {
                        clickable.isToggleable ->
                            "toggleable".also { imports += Imports.Toggleable }
                        clickable.isSelectable ->
                            "selectable".also { imports += Imports.Selectable }
                        else -> "combinedClickable".also { imports += Imports.CombinedClickable }
                    }
                val state: Arg? =
                    when {
                        clickable.isToggleable -> Arg("value", selected.orEmpty())
                        clickable.isSelectable -> Arg("selected", selected.orEmpty())
                        else -> null
                    }
                val arguments: List<Arg> =
                    listOfNotNull(state, Arg("enabled", enabled), role) +
                        options +
                        Arg("interactionSource", source ?: interactionSource) +
                        listOfNotNull(source?.let { Arg("indication", "null") }) +
                        Arg(if (clickable.isToggleable) "onValueChange" else "onClick", lambda)
                if (clipShape != null) imports += Imports.Clip
                val clip: String = clipShape?.let { ".clip($it)" }.orEmpty()
                val click: String = buildString {
                    appendLine()
                    appendLine("    if ($lambda == null) Modifier")
                    appendLine("    else")
                    appendLine("        Modifier$clip.$function(")
                    arguments.forEach { appendLine("            ${it.inline()},") }
                    appendLine("        )")
                }
                return listOf(Call("then", listOf(Arg(null, click))))
            }

            /**
             * The layer that draws the press of a click on [shape], over its content and in its
             * corners, [shapeExpression], for a board that doesn't clip its content: Compose draws
             * the indication of a click over the content with one clip for both. Null if it isn't
             * clickable.
             */
            private fun press(shape: PenpotShape, shapeExpression: String): Call? {
                val isRoot: Boolean = shape === variant.root
                val isClickable: Boolean =
                    if (isRoot) marks.clickable != null else "click" in shape.interactions
                if (!isClickable) return null
                val source: String = clickSource(shape)
                clickSources[source] = if (isRoot) "interactionSource ?: " else ""
                imports +=
                    listOf(
                        Imports.Box,
                        Imports.Clip,
                        Imports.Indication,
                        Imports.LocalIndication,
                    )
                return Call(
                    function = "Box",
                    modifiers =
                        listOf(
                            Call("matchParentSize"),
                            Call("clip", listOf(Arg(null, shapeExpression))),
                            Call(
                                "indication",
                                listOf(Arg(null, source), Arg(null, "LocalIndication.current")),
                            ),
                        ),
                )
            }

            /** The name of the interaction source of the click on [shape]. */
            private fun clickSource(shape: PenpotShape): String =
                if (shape === variant.root) "clickSource"
                else "${shape.name} click source".toCamelName()

            /** A layer of a component with a click interaction in Penpot. */
            private fun layerClick(
                shape: PenpotShape,
                clipShape: String?,
                source: String?,
            ): List<Call> {
                if ("click" !in shape.interactions) return emptyList()
                val lambda: String =
                    param(
                        shape,
                        type = "() -> Unit",
                        kind = ParamKind.Click,
                        doc = "called on a click on `${shape.name}`.",
                        name = "on ${shape.name} click",
                    ) ?: return emptyList()
                imports += listOf(Imports.Clickable, Imports.Role)
                if (clipShape != null) imports += Imports.Clip
                return listOfNotNull(
                    clipShape?.let { Call("clip", listOf(Arg(null, it))) },
                    Call(
                        "clickable",
                        listOfNotNull(
                            source?.let { Arg("interactionSource", it) },
                            source?.let { Arg("indication", "null") },
                            Arg("role", "Role.Button"),
                            Arg("onClick", lambda),
                        ),
                    ),
                )
            }

            /**
             * The name and the type of the lambda of a [clickable], which is null without a click.
             */
            private fun callback(clickable: PenpotClickable): Pair<String, String> =
                if (clickable.isToggleable) "onCheckedChange" to "((Boolean) -> Unit)?"
                else "onClick" to "(() -> Unit)?"

            private fun interactionSource(shape: PenpotShape): String? =
                behavior(
                    shape,
                    name = "interactionSource",
                    type = "MutableInteractionSource?",
                    default = "null",
                    doc = "the presses, the focus and the other interactions, to react to them.",
                )

            // endregion

            // region tokens

            private fun token(
                shape: PenpotShape,
                key: String,
                kind: TokenKind,
                missing: () -> String,
            ): String? = tokenReference(shape, shape.tokens[key], kind, key, missing)

            /** How the generated code reads [tokenName] from the theme, or null with a problem. */
            private fun tokenReference(
                shape: PenpotShape,
                tokenName: String?,
                kind: TokenKind,
                key: String,
                missing: () -> String = { "${shape.prefix()}`$key` has no token: apply one" },
            ): String? {
                if (tokenName == null) {
                    problem(PenpotComponentRule.Tokens, missing())
                    return null
                }
                val token: PenpotToken? = tokensByName[tokenName]
                if (token == null) {
                    problem(
                        PenpotComponentRule.Tokens,
                        "${shape.prefix()}the token `$tokenName` of `$key` is not in the tokens " +
                            "file: update the file, or apply another token",
                    )
                    return null
                }
                if (token.type !in kind.types) {
                    problem(
                        PenpotComponentRule.Tokens,
                        "${shape.prefix()}the token `$tokenName` of `$key` is a `${token.type}` " +
                            "token: apply a ${kind.description} token",
                    )
                    return null
                }
                val path: List<String> = tokenName.split(".")
                val group: String = path.first().toCamelName()
                val property: String = path.drop(1).joinToString(".").toCamelName()
                return "$theme.$group.$property"
            }

            // endregion
        }
    }

    private fun JsonObject.text(key: String): String =
        (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    /** `Color(0x99C8323C)` of a Penpot hex color and its opacity, or null if it isn't one. */
    private fun rawColor(hex: String, opacity: Double): String? {
        val rgb: String = hex.trim().removePrefix("#")
        if (rgb.length != 6 || rgb.toLongOrNull(16) == null) return null
        val alpha: Int = kotlin.math.round(opacity.coerceIn(0.0, 1.0) * 255).toInt()
        return "Color(0x%02X%s)".format(alpha, rgb.uppercase())
    }

    /** The imports of the types in [type], as `BorderStroke` in `BorderStroke?`. */
    private fun typeImports(type: String): List<String> =
        TypeImports.filterKeys { name -> Regex("\\b$name\\b").containsMatchIn(type) }
            .values
            .toList()

    private fun PenpotSize.format(): String = "${width.format()} × ${height.format()}"

    private fun Double.format(): String =
        if (this % 1.0 == 0.0) toLong().toString()
        else
            toBigDecimal()
                .setScale(2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()

    /**
     * `trips` → `trip`, `categories` → `category`, `addresses` → `address`, `data` → `dataItem`.
     */
    private fun singular(name: String): String {
        val camel: String = name.toCamelName().removeSurrounding("`")
        return when {
            camel.endsWith("ies") -> camel.removeSuffix("ies") + "y"
            camel.endsWith("sses") ||
                camel.endsWith("xes") ||
                camel.endsWith("ches") ||
                camel.endsWith("shes") -> camel.removeSuffix("es")
            camel.endsWith("s") && !camel.endsWith("ss") -> camel.removeSuffix("s")
            else -> "${camel}Item"
        }
    }

    private enum class TokenKind(val description: String, val types: Set<String>) {
        Color("color", setOf("color")),
        Dp(
            "dimension (spacing, sizing, radius or border width)",
            setOf("spacing", "sizing", "dimension", "borderRadius", "borderWidth"),
        ),
        Typography("typography", setOf("typography")),
        Shadow("shadow", setOf("shadow")),
        Float("number", setOf("opacity", "number")),
    }

    /** The name in [IconComposable] of the composable that each theme names. */
    private val IconFunction: String = "DesignIcon"

    /**
     * The icons as Penpot draws them, for every component of the package and their callers, in the
     * composable [IconFunction]. `Image` can't: it clips to its bounds and scales the strokes.
     */
    private val IconComposable: String =
        """
        |/**
        | * The icon [imageVector] with the color [tint], as Penpot draws it: the tips of a stroke that go
        | * out of its bounds are drawn, which `Image` cuts.
        | *
        | * An `ImageVector` scales its strokes with its size, so an icon of 24 with a stroke of 2 has one
        | * of 1.33 at 16. With a [stroke], the thickest one has that width at any size, and the others
        | * keep their proportion to it. The fills don't change.
        | */
        |@Composable
        |public fun $IconFunction(
        |    imageVector: ImageVector,
        |    tint: Color,
        |    modifier: Modifier = Modifier,
        |    stroke: Dp = Dp.Unspecified,
        |) {
        |    val density = LocalDensity.current
        |    val painter =
        |        remember(imageVector, stroke, density) {
        |            ${IconFunction}Painter(imageVector, stroke, density)
        |        }
        |    Box(
        |        modifier =
        |            modifier.paint(
        |                painter = painter,
        |                contentScale = ContentScale.Fit,
        |                alpha = tint.alpha,
        |                colorFilter = ColorFilter.tint(tint.copy(alpha = 1f)),
        |            ),
        |    )
        |}
        |
        |/** Draws the paths of [icon], without a bitmap of its size as Compose's `VectorPainter`. */
        |private class ${IconFunction}Painter(
        |    private val icon: ImageVector,
        |    private val stroke: Dp,
        |    density: Density,
        |) : Painter() {
        |    private val root = Group(icon.root)
        |    private val thickestStroke: Float = icon.root.thickestStroke()
        |    private var layerAlpha: Float = 1f
        |    private var tint: ColorFilter? = null
        |
        |    override val intrinsicSize: Size =
        |        with(density) { Size(icon.defaultWidth.toPx(), icon.defaultHeight.toPx()) }
        |
        |    override fun applyAlpha(alpha: Float): Boolean {
        |        layerAlpha = alpha
        |        return true
        |    }
        |
        |    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        |        tint = colorFilter
        |        return true
        |    }
        |
        |    override fun DrawScope.onDraw() {
        |        val scaleX = size.width / icon.viewportWidth
        |        val scaleY = size.height / icon.viewportHeight
        |        val ownStroke = thickestStroke * minOf(scaleX, scaleY)
        |        val strokeScale =
        |            if (stroke.isSpecified && ownStroke > 0f) stroke.toPx() / ownStroke else 1f
        |        val isMirrored = icon.autoMirror && layoutDirection == LayoutDirection.Rtl
        |        // The paths that overlap have the alpha once
        |        val isLayer = layerAlpha < 1f
        |        if (isLayer) {
        |            val bounds = Rect(-size.width, -size.height, size.width * 2, size.height * 2)
        |            drawContext.canvas.saveLayer(bounds, Paint().apply { alpha = layerAlpha })
        |        }
        |        withTransform({
        |            if (isMirrored) scale(-1f, 1f)
        |            scale(scaleX, scaleY, Offset.Zero)
        |        }) {
        |            draw(root, strokeScale)
        |        }
        |        if (isLayer) drawContext.canvas.restore()
        |    }
        |
        |    private fun DrawScope.draw(group: Group, strokeScale: Float) {
        |        val node = group.node
        |        withTransform({
        |            translate(node.translationX + node.pivotX, node.translationY + node.pivotY)
        |            rotate(node.rotation, Offset.Zero)
        |            scale(node.scaleX, node.scaleY, Offset.Zero)
        |            translate(-node.pivotX, -node.pivotY)
        |            group.clip?.let { clipPath(it) }
        |        }) {
        |            group.children.forEach { child ->
        |                when (child) {
        |                    is Group -> draw(child, strokeScale)
        |                    is Outline -> draw(child, strokeScale)
        |                }
        |            }
        |        }
        |    }
        |
        |    private fun DrawScope.draw(outline: Outline, strokeScale: Float) {
        |        val node = outline.node
        |        node.fill?.let {
        |            drawPath(outline.path, brush = it, alpha = node.fillAlpha, colorFilter = tint)
        |        }
        |        node.stroke?.let {
        |            drawPath(
        |                path = outline.path,
        |                brush = it,
        |                alpha = node.strokeAlpha,
        |                style =
        |                    Stroke(
        |                        width = node.strokeLineWidth * strokeScale,
        |                        miter = node.strokeLineMiter,
        |                        cap = node.strokeLineCap,
        |                        join = node.strokeLineJoin,
        |                    ),
        |                colorFilter = tint,
        |            )
        |        }
        |    }
        |
        |    private fun VectorGroup.thickestStroke(): Float =
        |        maxOf(abs(scaleX), abs(scaleY)) *
        |            (maxOfOrNull { node ->
        |                when (node) {
        |                    is VectorGroup -> node.thickestStroke()
        |                    is VectorPath -> if (node.stroke == null) 0f else node.strokeLineWidth
        |                }
        |            } ?: 0f)
        |
        |    private sealed interface Node
        |
        |    private class Group(val node: VectorGroup) : Node {
        |        val clip: Path? = node.clipPathData.takeIf { it.isNotEmpty() }?.toPath()
        |        val children: List<Node> =
        |            node.map { child ->
        |                when (child) {
        |                    is VectorGroup -> Group(child)
        |                    is VectorPath -> Outline(child)
        |                }
        |            }
        |    }
        |
        |    private class Outline(val node: VectorPath) : Node {
        |        val path: Path = trimmed().apply { fillType = node.pathFillType }
        |
        |        private fun trimmed(): Path {
        |            val whole = node.pathData.toPath()
        |            if (node.trimPathStart == 0f && node.trimPathEnd == 1f) return whole
        |            val measure = PathMeasure().apply { setPath(whole, forceClosed = false) }
        |            val start = (node.trimPathStart + node.trimPathOffset) % 1f * measure.length
        |            val end = (node.trimPathEnd + node.trimPathOffset) % 1f * measure.length
        |            return Path().also { path ->
        |                if (start > end) {
        |                    measure.getSegment(start, measure.length, path, true)
        |                    measure.getSegment(0f, end, path, true)
        |                } else {
        |                    measure.getSegment(start, end, path, true)
        |                }
        |            }
        |        }
        |    }
        |}
        |"""
            .trimMargin()

    private val IconImports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.remember",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.paint",
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Rect",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.ColorFilter",
            "androidx.compose.ui.graphics.Paint",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.PathMeasure",
            "androidx.compose.ui.graphics.drawscope.DrawScope",
            "androidx.compose.ui.graphics.drawscope.Stroke",
            "androidx.compose.ui.graphics.drawscope.withTransform",
            "androidx.compose.ui.graphics.painter.Painter",
            "androidx.compose.ui.graphics.vector.ImageVector",
            "androidx.compose.ui.graphics.vector.VectorGroup",
            "androidx.compose.ui.graphics.vector.VectorPath",
            "androidx.compose.ui.graphics.vector.toPath",
            "androidx.compose.ui.layout.ContentScale",
            "androidx.compose.ui.platform.LocalDensity",
            "androidx.compose.ui.unit.Density",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.isSpecified",
            "kotlin.math.abs",
        )

    /** An arrangement that spreads the layers with a minimum gap between them. */
    private val MinimumGap: String =
        """
        |/** Spreads the layers as [arrangement], with [spacing] as the minimum gap, as Penpot. */
        |private data class MinimumGap(
        |    val arrangement: Arrangement.HorizontalOrVertical,
        |    override val spacing: Dp,
        |) : Arrangement.HorizontalOrVertical by arrangement
        |"""
            .trimMargin()

    private val MinimumGapClass: String = "MinimumGap"

    private val MinimumGapImports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Arrangement",
            "androidx.compose.ui.unit.Dp",
        )

    /** The shape of a fill under an inner border. */
    private val FillShape: String =
        """
        |/** [shape] up to the middle of an opaque [border], so the fill doesn't show around it. */
        |private data class FillShape(val shape: Shape, val border: BorderStroke?) : Shape {
        |
        |    override fun createOutline(
        |        size: Size,
        |        layoutDirection: LayoutDirection,
        |        density: Density,
        |    ): Outline {
        |        val outline = shape.createOutline(size, layoutDirection, density)
        |        val isOpaque = (border?.brush as? SolidColor)?.value?.alpha == 1f
        |        if (border == null || !isOpaque) return outline
        |        val inset = with(density) { border.width.toPx() } / 2f
        |        fun CornerRadius.inside() =
        |            CornerRadius((x - inset).coerceAtLeast(0f), (y - inset).coerceAtLeast(0f))
        |        return when (outline) {
        |            is Outline.Rectangle -> Outline.Rectangle(outline.rect.deflate(inset))
        |            is Outline.Rounded ->
        |                with(outline.roundRect) {
        |                    Outline.Rounded(
        |                        RoundRect(
        |                            rect = boundingRect.deflate(inset),
        |                            topLeft = topLeftCornerRadius.inside(),
        |                            topRight = topRightCornerRadius.inside(),
        |                            bottomRight = bottomRightCornerRadius.inside(),
        |                            bottomLeft = bottomLeftCornerRadius.inside(),
        |                        )
        |                    )
        |                }
        |            is Outline.Generic -> outline
        |        }
        |    }
        |}
        |"""
            .trimMargin()

    private val FillShapeClass: String = "FillShape"

    /** Cuts a fill and the layers over it to a shape once: see `clipOnce` of the generator. */
    private val ClipOnce: String =
        """
        |/**
        | * Cuts the content to [shape] once, as Penpot: the fill and the layers over it are drawn together, and
        | * what is out of the outline is cleared, so the fill doesn't show at the edge of a photo that covers it.
        | * Skia blends a shape only where it draws, so the cut draws the area out of the outline.
        | */
        |private fun Modifier.clipOnce(shape: Shape): Modifier =
        |    graphicsLayer {
        |        compositingStrategy = CompositingStrategy.Offscreen
        |        clip = true
        |    }
        |        .drawWithCache {
        |            val outside: Path = Path().apply {
        |                fillType = PathFillType.EvenOdd
        |                addRect(Rect(Offset.Zero, size))
        |                addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache))
        |            }
        |            onDrawWithContent {
        |                drawContent()
        |                drawPath(path = outside, color = Color.Black, blendMode = BlendMode.DstOut)
        |            }
        |        }
        |"""
            .trimMargin()

    private val ClipOnceImports: List<String> =
        listOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.drawWithCache",
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Rect",
            "androidx.compose.ui.graphics.BlendMode",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.CompositingStrategy",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.PathFillType",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.addOutline",
            "androidx.compose.ui.graphics.graphicsLayer",
        )

    private val FillShapeImports: List<String> =
        listOf(
            "androidx.compose.foundation.BorderStroke",
            "androidx.compose.ui.geometry.CornerRadius",
            "androidx.compose.ui.geometry.RoundRect",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.geometry.boundingRect",
            "androidx.compose.ui.graphics.Outline",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.SolidColor",
            "androidx.compose.ui.unit.Density",
            "androidx.compose.ui.unit.LayoutDirection",
        )

    /**
     * A dashed inner stroke, which `border` can't draw, inside the outline of the shape, with
     * dashes and gaps of 10, as Penpot draws them.
     */
    private val DashedBorder: String =
        """
        |/** Draws a dashed inner stroke, which `border` can't. */
        |private fun Modifier.dashedBorder(width: Dp, color: Color, shape: Shape): Modifier =
        |    drawWithContent {
        |        drawContent()
        |        val stroke: Float = width.toPx()
        |        val dash: Float = 10.dp.toPx()
        |        inset(stroke / 2) {
        |            drawOutline(
        |                outline = shape.createOutline(size, layoutDirection, this),
        |                color = color,
        |                style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
        |            )
        |        }
        |    }
        |"""
            .trimMargin()

    /** [DashedBorder] for a width that is 0 in some theme, which would be a hairline. */
    private val DashedBorderOrNone: String =
        DashedBorder.replace(
            "    drawWithContent {",
            "    if (width == 0.dp) this else drawWithContent {",
        )

    private val DashedBorderImports: List<String> =
        listOf(
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.PathEffect",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.drawOutline",
            "androidx.compose.ui.graphics.drawscope.Stroke",
            "androidx.compose.ui.graphics.drawscope.inset",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.dp",
        )

    /** Draws a `BorderStroke?` inside the outline, as Penpot's inner stroke. */
    private val InnerBorder: String =
        """
        |/** Draws [border] inside the outline of [shape], as Penpot's inner stroke. */
        |private fun Modifier.innerBorder(border: BorderStroke?, shape: Shape): Modifier =
        |    if (border == null) this else this.border(border = border, shape = shape)
        |"""
            .trimMargin()

    private val InnerBorderImports: List<String> =
        listOf(
            "androidx.compose.foundation.BorderStroke",
            "androidx.compose.foundation.border",
            "androidx.compose.ui.graphics.Shape",
        )

    /**
     * Draws the drop shadows of a layer with a translucent fill, which would show through it:
     * Compose's `dropShadow` paints the whole shape of the shadow, also under the layer.
     */
    private val OuterDropShadows: String =
        """
        |/**
        | * Draws the drop [shadows] of [shape], the first one on top, only out of its outline: the fill can be
        | * translucent, and they would show through it.
        | */
        |private fun Modifier.outerDropShadows(shape: Shape, shadows: List<Shadow>): Modifier =
        |    drawWithCache {
        |        val outline: Outline = shape.createOutline(size, layoutDirection, this)
        |        val path: Path = Path().apply { addOutline(outline) }
        |        val painters: List<DropShadowPainter> =
        |            shadows.asReversed().map { obtainShadowContext().createDropShadowPainter(shape, it) }
        |        onDrawBehind {
        |            clipPath(path, clipOp = ClipOp.Difference) {
        |                painters.forEach { painter -> with(painter) { draw(size) } }
        |            }
        |        }
        |    }
        |"""
            .trimMargin()

    private val OuterDropShadowsImports: List<String> =
        listOf(
            Imports.Modifier,
            Imports.Shadow,
            Imports.Shape,
            "androidx.compose.ui.draw.drawWithCache",
            "androidx.compose.ui.graphics.ClipOp",
            "androidx.compose.ui.graphics.Outline",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.addOutline",
            "androidx.compose.ui.graphics.drawscope.clipPath",
            "androidx.compose.ui.graphics.shadow.DropShadowPainter",
        )

    /** Draws a `BorderStroke?` outside the outline without changing the size, as Penpot does. */
    private val OuterBorder: String =
        """
        |/** Draws [border] outside the outline of [shape], as Penpot's outer stroke, without changing the size. */
        |private fun Modifier.outerBorder(border: BorderStroke?, shape: Shape): Modifier =
        |    if (border == null) this
        |    else
        |        drawWithContent {
        |            drawContent()
        |            val outline: Outline = shape.createOutline(size, layoutDirection, this)
        |            clipPath(Path().apply { addOutline(outline) }, clipOp = ClipOp.Difference) {
        |                drawOutline(outline = outline, brush = border.brush, style = Stroke(width = border.width.toPx() * 2))
        |            }
        |        }
        |"""
            .trimMargin()

    private val OuterBorderImports: List<String> =
        listOf(
            "androidx.compose.foundation.BorderStroke",
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.graphics.ClipOp",
            "androidx.compose.ui.graphics.Outline",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.addOutline",
            "androidx.compose.ui.graphics.drawOutline",
            "androidx.compose.ui.graphics.drawscope.Stroke",
            "androidx.compose.ui.graphics.drawscope.clipPath",
        )

    /** Draws a `BorderStroke?` centered on the outline, half inside and half outside. */
    private val CenterBorder: String =
        """
        |/** Draws [border] centered on the outline of [shape], as Penpot's center stroke. */
        |private fun Modifier.centerBorder(border: BorderStroke?, shape: Shape): Modifier =
        |    if (border == null) this
        |    else
        |        drawWithContent {
        |            drawContent()
        |            drawOutline(
        |                outline = shape.createOutline(size, layoutDirection, this),
        |                brush = border.brush,
        |                style = Stroke(width = border.width.toPx()),
        |            )
        |        }
        |"""
            .trimMargin()

    private val CenterBorderImports: List<String> =
        listOf(
            "androidx.compose.foundation.BorderStroke",
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.drawOutline",
            "androidx.compose.ui.graphics.drawscope.Stroke",
        )

    /**
     * A Penpot gradient, whose ends are fractions of the size of the layer. SVG draws a linear one
     * in those fractions, so its lines are perpendicular to it there, not in pixels: the shader
     * goes to the point whose projection in pixels is the projection in fractions.
     */
    private val FractionGradient: String =
        """
        |/** A Penpot gradient: [start] and [end] are fractions of the size, as SVG draws it in the bounds of a layer. */
        |private data class FractionGradient(
        |    val start: Offset,
        |    val end: Offset,
        |    val stops: List<Pair<Float, Color>>,
        |    val radial: Boolean = false,
        |) : ShaderBrush() {
        |    override fun createShader(size: Size): Shader {
        |        val colors: List<Color> = stops.map { it.second }
        |        val colorStops: List<Float> = stops.map { it.first }
        |        val from = Offset(start.x * size.width, start.y * size.height)
        |        val direction: Offset = end - start
        |        if (radial) {
        |            val radius: Float = Offset(direction.x * size.width, direction.y * size.height).getDistance()
        |            return RadialGradientShader(center = from, radius = radius, colors = colors, colorStops = colorStops)
        |        }
        |        val length: Float = direction.x * direction.x + direction.y * direction.y
        |        if (length == 0f || size.minDimension == 0f) {
        |            return LinearGradientShader(from = from, to = from + Offset(1f, 0f), colors = colors, colorStops = colorStops)
        |        }
        |        val normal = Offset(direction.x / size.width, direction.y / size.height) / length
        |        val to: Offset = from + normal / (normal.x * normal.x + normal.y * normal.y)
        |        return LinearGradientShader(from = from, to = to, colors = colors, colorStops = colorStops)
        |    }
        |}
        |"""
            .trimMargin()

    private val FractionGradientImports: List<String> =
        listOf(
            "androidx.compose.ui.geometry.Offset",
            "androidx.compose.ui.geometry.Size",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.LinearGradientShader",
            "androidx.compose.ui.graphics.RadialGradientShader",
            "androidx.compose.ui.graphics.Shader",
            "androidx.compose.ui.graphics.ShaderBrush",
        )

    /** The placeholder of a text field, shown while its value is empty. */
    private val PlaceholderDecoration: String =
        """
        |/** Shows [placeholder] in [style] while [value] is empty, as the empty field of the design. */
        |private fun placeholderDecoration(
        |    value: String,
        |    placeholder: String,
        |    style: TextStyle,
        |): @Composable (innerTextField: @Composable () -> Unit) -> Unit = { innerTextField ->
        |    Box {
        |        if (value.isEmpty()) BasicText(text = placeholder, style = style)
        |        innerTextField()
        |    }
        |}
        |"""
            .trimMargin()

    /** A parameter of a Compose modifier or composable that the generated one also takes. */
    private class ComposeOption(
        val name: String,
        val type: String,
        val default: String,
        val doc: String,
    )

    /** The parameters of `combinedClickable`, but its role and its indication. */
    private val ClickOptions: List<ComposeOption> =
        listOf(
            ComposeOption(
                name = "onClickLabel",
                type = "String?",
                default = "null",
                doc = "what a click does, for accessibility.",
            ),
            ComposeOption(
                name = "onLongClickLabel",
                type = "String?",
                default = "null",
                doc = "what a long click does, for accessibility.",
            ),
            ComposeOption(
                name = "onLongClick",
                type = "(() -> Unit)?",
                default = "null",
                doc = "called on a long click.",
            ),
            ComposeOption(
                name = "onDoubleClick",
                type = "(() -> Unit)?",
                default = "null",
                doc = "called on a double click.",
            ),
            ComposeOption(
                name = "hapticFeedbackEnabled",
                type = "Boolean",
                default = "true",
                doc = "if a long click vibrates.",
            ),
        )

    /** The text field of a code, which its cells draw. */
    private val CodeField: String =
        """
        |/**
        | * A text field of up to [length] characters that [cells] draws, with whether it is focused. Its own
        | * text is there for the keyboard and the accessibility, but it isn't seen, and its cursor is always
        | * at the end.
        | */
        |@Composable
        |private fun CodeField(
        |    value: String,
        |    onValueChange: (String) -> Unit,
        |    length: Int,
        |    enabled: Boolean,
        |    readOnly: Boolean,
        |    keyboardOptions: KeyboardOptions,
        |    keyboardActions: KeyboardActions,
        |    interactionSource: MutableInteractionSource?,
        |    modifier: Modifier = Modifier,
        |    cells: @Composable (isFocused: Boolean) -> Unit,
        |) {
        |    val source: MutableInteractionSource =
        |        interactionSource ?: remember { MutableInteractionSource() }
        |    val isFocused: Boolean by source.collectIsFocusedAsState()
        |    BasicTextField(
        |        value = TextFieldValue(text = value, selection = TextRange(value.length)),
        |        onValueChange = { field ->
        |            val text: String = field.text.take(length)
        |            if (text != value) onValueChange(text)
        |        },
        |        modifier = modifier,
        |        enabled = enabled,
        |        readOnly = readOnly,
        |        keyboardOptions = keyboardOptions,
        |        keyboardActions = keyboardActions,
        |        singleLine = true,
        |        interactionSource = source,
        |    ) { innerTextField ->
        |        Box(propagateMinConstraints = true) {
        |            cells(isFocused)
        |            Box(modifier = Modifier.matchParentSize().alpha(0f)) { innerTextField() }
        |        }
        |    }
        |}
        |"""
            .trimMargin()

    /** The [CodeField] of a design with a cursor in its active cell. */
    private val CodeFieldWithCursor: String =
        CodeField.replace(
                "with whether it is focused. Its own\n",
                "with whether it is focused and its cursor is shown. Its own\n",
            )
            .replace(
                "cells: @Composable (isFocused: Boolean) -> Unit",
                "cells: @Composable (isFocused: Boolean, isCursorShown: Boolean) -> Unit",
            )
            .replace(
                "    BasicTextField(\n",
                """
                |    val isCursorShown: Boolean =
                |        isCursorShown(value, isFocused && !readOnly && value.length < length)
                |    BasicTextField(
                |"""
                    .trimMargin(),
            )
            .replace("cells(isFocused)", "cells(isFocused, isCursorShown)") +
            """
            |
            |/**
            | * If the cursor after [value] is shown when [isActive]: as the one of Compose, it is for 500 ms
            | * and it isn't for another 500, from the start each time that [value] changes. It doesn't blink
            | * in a window without the focus, nor without [LocalCursorBlinkEnabled], as in a screenshot.
            | */
            |@Composable
            |private fun isCursorShown(value: String, isActive: Boolean): Boolean {
            |    val blinks: Boolean =
            |        isActive && LocalCursorBlinkEnabled.current && LocalWindowInfo.current.isWindowFocused
            |    var isShown: Boolean by remember(value, blinks) { mutableStateOf(true) }
            |    LaunchedEffect(value, blinks) {
            |        // A delay and not an animation, which would ask for every frame
            |        while (blinks) {
            |            delay(500)
            |            isShown = !isShown
            |        }
            |    }
            |    return isActive && isShown
            |}
            |"""
                .trimMargin()

    private val CodeCursorImports: List<String> =
        listOf(
            "androidx.compose.runtime.LaunchedEffect",
            "androidx.compose.runtime.mutableStateOf",
            "androidx.compose.runtime.setValue",
            "androidx.compose.ui.platform.LocalCursorBlinkEnabled",
            "androidx.compose.ui.platform.LocalWindowInfo",
            "kotlinx.coroutines.delay",
        )

    /** The cells that hug their text have the same size while the cursor is hidden. */
    private val KeepSize: String =
        """
        |/** Has the size that it had before while [isKept], as a cell whose cursor is hidden. */
        |@Composable
        |private fun Modifier.keepSize(isKept: Boolean): Modifier {
        |    val last: Array<IntSize> = remember { arrayOf(IntSize.Zero) }
        |    return layout { measurable, constraints ->
        |        val size: IntSize = last[0]
        |        val placeable: Placeable =
        |            measurable.measure(
        |                if (!isKept) constraints
        |                else constraints.constrain(Constraints.fixed(size.width, size.height))
        |            )
        |        if (!isKept) last[0] = IntSize(placeable.width, placeable.height)
        |        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        |    }
        |}
        |"""
            .trimMargin()

    private val KeepSizeImports: List<String> =
        listOf(
            "androidx.compose.ui.layout.Placeable",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.IntSize",
            "androidx.compose.ui.unit.constrain",
        )

    /** The scroll of a row of items that don't fit: the one of Compose, only when it is needed. */
    private val ScrollIfWider: String =
        """
        |/**
        | * Scrolls the items of a row that don't fit in its width, up to the [edges] of its board. If they
        | * fit it is as without it: it doesn't take the drags, nor cuts what an item shows out of the row,
        | * as a shadow or a badge. In a parent that scrolls too, which has no width, they always fit.
        | */
        |@Composable
        |private fun Modifier.scrollIfWider(
        |    state: ScrollState,
        |    edges: PaddingValues = PaddingValues(0.dp),
        |): Modifier {
        |    val isWider: Boolean by
        |        remember(state) { derivedStateOf { state.maxValue in 1 until Int.MAX_VALUE } }
        |    val direction: LayoutDirection = LocalLayoutDirection.current
        |    // The scroll cuts at its sides, so they are out of the row, and its padding makes up for it
        |    val start: Dp = if (isWider) edges.calculateStartPadding(direction) else 30.dp
        |    val end: Dp = if (isWider) edges.calculateEndPadding(direction) else 30.dp
        |    return layout { measurable, constraints ->
        |            val sides: Int = start.roundToPx() + end.roundToPx()
        |            val placeable: Placeable =
        |                measurable.measure(
        |                    Constraints.fitPrioritizingHeight(
        |                        minWidth = constraints.minWidth + sides,
        |                        maxWidth =
        |                            if (constraints.hasBoundedWidth) constraints.maxWidth + sides
        |                            else Constraints.Infinity - 1,
        |                        minHeight = constraints.minHeight,
        |                        maxHeight = constraints.maxHeight,
        |                    )
        |                )
        |            layout(placeable.width - sides, placeable.height) {
        |                placeable.placeRelative(-start.roundToPx(), 0)
        |            }
        |        }
        |        .horizontalScroll(state = state, enabled = isWider)
        |        .padding(start = start, end = end)
        |}
        |"""
            .trimMargin()

    private val ScrollIfWiderImports: List<String> =
        listOf(
            "androidx.compose.foundation.horizontalScroll",
            "androidx.compose.foundation.layout.PaddingValues",
            "androidx.compose.foundation.layout.calculateEndPadding",
            "androidx.compose.foundation.layout.calculateStartPadding",
            "androidx.compose.foundation.layout.padding",
            "androidx.compose.runtime.derivedStateOf",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.remember",
            "androidx.compose.ui.layout.Placeable",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.platform.LocalLayoutDirection",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.LayoutDirection",
            "androidx.compose.ui.unit.dp",
        )

    private val CodeFieldImports: List<String> =
        listOf(
            "androidx.compose.foundation.interaction.MutableInteractionSource",
            "androidx.compose.foundation.interaction.collectIsFocusedAsState",
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.text.BasicTextField",
            "androidx.compose.foundation.text.KeyboardActions",
            "androidx.compose.foundation.text.KeyboardOptions",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.remember",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.draw.alpha",
            "androidx.compose.ui.text.TextRange",
            "androidx.compose.ui.text.input.TextFieldValue",
        )

    private val PlaceholderDecorationImports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.text.BasicText",
            "androidx.compose.runtime.Composable",
            "androidx.compose.ui.text.TextStyle",
        )

    private val HazeBlurImports: List<String> =
        listOf(
            "androidx.compose.ui.draw.BlurredEdgeTreatment",
            "androidx.compose.ui.unit.dp",
            "dev.chrisbanes.haze.HazeInput",
            "dev.chrisbanes.haze.blur.HazeBlurStyle",
            "dev.chrisbanes.haze.blur.hazeBlur",
        )

    /** The imports of the types of the parameters, by type name. */
    private val TypeImports: Map<String, String> =
        mapOf(
            "BorderStroke" to "androidx.compose.foundation.BorderStroke",
            "Brush" to "androidx.compose.ui.graphics.Brush",
            "Color" to "androidx.compose.ui.graphics.Color",
            "Dp" to "androidx.compose.ui.unit.Dp",
            "PaddingValues" to "androidx.compose.foundation.layout.PaddingValues",
            "ScrollState" to "androidx.compose.foundation.ScrollState",
            "Shape" to "androidx.compose.ui.graphics.Shape",
            "KeyboardActions" to "androidx.compose.foundation.text.KeyboardActions",
            "KeyboardOptions" to "androidx.compose.foundation.text.KeyboardOptions",
            "MutableInteractionSource" to
                "androidx.compose.foundation.interaction.MutableInteractionSource",
            "VisualTransformation" to "androidx.compose.ui.text.input.VisualTransformation",
        )

    /** The functions that draw the drop shadows of a component that takes them, by default. */
    private val DropShadowsFunctions: Set<String> = setOf("dropShadows", "outerDropShadows")

    /** The most vivid color of the photo of a component marked with `@shadow-from-image`. */
    private val ImageColor: String = "imageColor"

    /**
     * The helper that reads the most vivid color of a photo. MaterialKolor's
     * `rememberPainterThemeColor` reads it off the main thread and returns its fallback until then;
     * a color that it reads is opaque, so the transparent fallback says that there is none yet.
     */
    private val RememberImageColor: String =
        """
        |/**
        | * The most vivid color of [image]: the one that Material Color Utilities' Score picks from
        | * it, as Android picks the one of a wallpaper, read off the main thread. It is
        | * [Color.Transparent] until it is read, without an image, or if the image has no vivid color.
        | */
        |@Composable
        |private fun rememberImageColor(image: Painter?): Color =
        |    if (image == null) Color.Transparent
        |    else rememberPainterThemeColor(painter = image, fallback = Color.Transparent)
        |"""
            .trimMargin()

    /** The helper that draws the drop shadows of a photo in its color, with their opacity. */
    private val ShadowsInImageColor: String =
        """
        |/**
        | * The shadows in [color], the one of a photo, each one with its own opacity; as they are while
        | * [color] is transparent, as the photo's isn't read.
        | */
        |private fun List<Shadow>.inImageColor(color: Color): List<Shadow> =
        |    if (color == Color.Transparent) this
        |    else
        |        map { shadow ->
        |            if (shadow.brush != null) shadow
        |            else
        |                Shadow(
        |                    radius = shadow.radius,
        |                    color = color.copy(alpha = shadow.color.alpha),
        |                    spread = shadow.spread,
        |                    offset = shadow.offset,
        |                    alpha = shadow.alpha,
        |                    blendMode = shadow.blendMode,
        |                )
        |        }
        |"""
            .trimMargin()

    /**
     * The helper that draws the gradient of a photo's glow in its color: each stop keeps its
     * position, its opacity and its tone, so the light and the dark ones stay light and dark.
     */
    private val StopsInImageColor: String =
        """
        |/**
        | * The stops of a gradient in the hue and the chroma of [color], the one of a photo, each one
        | * with its own position, opacity and tone; as they are while [color] is transparent, as the
        | * photo's isn't read.
        | */
        |private fun List<Pair<Float, Color>>.inImageColorTones(color: Color): List<Pair<Float, Color>> {
        |    if (color == Color.Transparent) return this
        |    val image: Hct = Hct.fromInt(color.toArgb())
        |    return map { (offset, stop) ->
        |        val tone: Double = Hct.fromInt(stop.toArgb()).tone
        |        offset to Color(image.withTone(tone).toInt()).copy(alpha = stop.alpha)
        |    }
        |}
        |"""
            .trimMargin()

    private val StopsInImageColorImports: List<String> =
        listOf(
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.toArgb",
            "com.materialkolor.hct.Hct",
        )

    private object Imports {
        const val Alignment = "androidx.compose.ui.Alignment"
        const val Alpha = "androidx.compose.ui.draw.alpha"
        const val Arrangement = "androidx.compose.foundation.layout.Arrangement"
        const val AspectRatio = "androidx.compose.foundation.layout.aspectRatio"
        const val Background = "androidx.compose.foundation.background"
        const val BasicText = "androidx.compose.foundation.text.BasicText"
        const val Border = "androidx.compose.foundation.border"
        const val BorderStroke = "androidx.compose.foundation.BorderStroke"
        const val BasicTextField = "androidx.compose.foundation.text.BasicTextField"
        const val Color = "androidx.compose.ui.graphics.Color"
        const val DpOffset = "androidx.compose.ui.unit.DpOffset"
        const val InnerShadow = "androidx.compose.ui.draw.innerShadow"
        const val PaddingValues = "androidx.compose.foundation.layout.PaddingValues"
        const val Role = "androidx.compose.ui.semantics.Role"
        const val Selectable = "androidx.compose.foundation.selection.selectable"
        const val Shadow = "androidx.compose.ui.graphics.shadow.Shadow"
        const val SolidColor = "androidx.compose.ui.graphics.SolidColor"
        const val Toggleable = "androidx.compose.foundation.selection.toggleable"
        const val Box = "androidx.compose.foundation.layout.Box"
        const val BoxWithConstraints = "androidx.compose.foundation.layout.BoxWithConstraints"
        const val CircleShape = "androidx.compose.foundation.shape.CircleShape"
        const val Clickable = "androidx.compose.foundation.clickable"
        const val CombinedClickable = "androidx.compose.foundation.combinedClickable"
        const val ImeAction = "androidx.compose.ui.text.input.ImeAction"
        const val KeyboardType = "androidx.compose.ui.text.input.KeyboardType"
        const val PasswordVisualTransformation =
            "androidx.compose.ui.text.input.PasswordVisualTransformation"
        const val VisualTransformation = "androidx.compose.ui.text.input.VisualTransformation"
        const val ClipToBounds = "androidx.compose.ui.draw.clipToBounds"
        const val Clip = "androidx.compose.ui.draw.clip"
        const val ColorFilter = "androidx.compose.ui.graphics.ColorFilter"
        const val Column = "androidx.compose.foundation.layout.Column"
        const val Composable = "androidx.compose.runtime.Composable"
        const val ContentScale = "androidx.compose.ui.layout.ContentScale"
        const val Dp = "androidx.compose.ui.unit.dp"
        const val DpType = "androidx.compose.ui.unit.Dp"
        const val DropShadow = "androidx.compose.ui.draw.dropShadow"
        const val FillMaxHeight = "androidx.compose.foundation.layout.fillMaxHeight"
        const val FillMaxWidth = "androidx.compose.foundation.layout.fillMaxWidth"
        const val FlowColumn = "androidx.compose.foundation.layout.FlowColumn"
        const val FlowRow = "androidx.compose.foundation.layout.FlowRow"
        const val Height = "androidx.compose.foundation.layout.height"
        const val HeightIn = "androidx.compose.foundation.layout.heightIn"
        const val Image = "androidx.compose.foundation.Image"
        const val ImageVector = "androidx.compose.ui.graphics.vector.ImageVector"
        const val Indication = "androidx.compose.foundation.indication"
        const val InteractionSource =
            "androidx.compose.foundation.interaction.MutableInteractionSource"
        const val LocalIndication = "androidx.compose.foundation.LocalIndication"
        const val Remember = "androidx.compose.runtime.remember"
        const val IntrinsicSize = "androidx.compose.foundation.layout.IntrinsicSize"
        const val Modifier = "androidx.compose.ui.Modifier"
        const val Padding = "androidx.compose.foundation.layout.padding"
        const val Painter = "androidx.compose.ui.graphics.painter.Painter"
        const val RectangleShape = "androidx.compose.ui.graphics.RectangleShape"
        const val RoundedCornerShape = "androidx.compose.foundation.shape.RoundedCornerShape"
        const val Shape = "androidx.compose.ui.graphics.Shape"
        const val Row = "androidx.compose.foundation.layout.Row"
        const val Size = "androidx.compose.foundation.layout.size"
        const val TextAlign = "androidx.compose.ui.text.style.TextAlign"
        const val TextOverflow = "androidx.compose.ui.text.style.TextOverflow"
        const val Width = "androidx.compose.foundation.layout.width"
        const val WidthIn = "androidx.compose.foundation.layout.widthIn"
        const val WrapContentHeight = "androidx.compose.foundation.layout.wrapContentHeight"
        const val RememberScrollState = "androidx.compose.foundation.rememberScrollState"
        const val WrapContentWidth = "androidx.compose.foundation.layout.wrapContentWidth"
    }

    private companion object {
        const val TypeParameter: String = "%T"

        /** The style parameter of the color of the texts and the icons. */
        const val ContentColor: String = "contentColor"

        /** How many values of a parameter the documentation of an item says, and how long. */
        const val MaxItemValues: Int = 2
        const val MaxItemValueLength: Int = 100

        /** The style parameter of the color of a layer, as `iconColor` for `icon`. */
        fun layerColorName(layer: String): String = "$layer color".toCamelName()

        /** The style parameter of the padding of a layer, as `glowOverlayPadding`. */
        fun layerPaddingName(layer: String): String = "$layer padding".toCamelName()

        /** The modifiers that give a layer its size. */
        val SizeFunctions: Set<String> = setOf("size", "width", "height")

        /** The modifiers that give its width to a layer, besides a weight in a row. */
        val WidthFunctions: Set<String> = setOf("size", "width", "fillMaxWidth")

        /** The modifiers of a layer in its parent that don't give it a size. */
        val PositionFunctions: Set<String> =
            setOf("align", "padding", "wrapContentWidth", "wrapContentHeight")

        /** The end of the name of a board that is a list, as `trips[]`. */
        const val ListMark: String = "[]"

        /** The end of the name of a layer that is a slot, as `value()`. */
        const val SlotMark: String = "()"

        /** The name of the fill of a progress track, and of the fraction of its width. */
        const val ProgressFillName: String = "fill"
        const val ProgressName: String = "progress"

        /** The name of the fraction of the height of a track that its fill fills. */
        const val FractionName: String = "fraction"

        /** The name of the gradient brush, after the name of the composable of its file. */
        const val FractionGradientClass: String = "FractionGradient"

        /** The vector layers, which are icons when they are a component. */
        val Vectors: Set<String> = setOf("path", "svg-raw", "bool")

        /** The layers that can hold the vectors of an icon drawn in place. */
        val DrawingContainers: Set<String> = setOf("group", "frame", "rect", "circle")

        /** The words that name an icon drawn in place, as `google mark`. */
        val IconNames: Set<String> = setOf("icon", "logo", "mark")

        val NonLetters: Regex = Regex("[^a-z]+")

        /** The number at the end of a layer name, as in `cell 2`. */
        val TrailingNumber: Regex = Regex("[\\s_-]*\\d+$")

        /** Penpot's line height of a text without one, as a multiple of its font size. */
        const val DefaultLineHeight: Double = 1.2

        /** The error of a number of the components file, which has two decimals. */
        const val RoundingError: Double = 0.005

        /** The center of a board, in the text of a problem. */
        const val BoardCenter: String = "center"

        /** The error of a position, a difference of two rounded numbers: no distance. */
        const val EdgeTolerance: Double = 0.02

        /** How far from the center Penpot leaves a centered layer, as it snaps it to the pixel. */
        const val CenterTolerance: Double = 0.5

        /** How much a copy can differ from the size of its component, as Penpot rounds sizes. */
        const val SizeTolerance: Double = 0.5

        /** The longest arguments that a call without modifier keeps in one line. */
        const val InlineLength: Int = 60

        /** The arguments before `modifier`: what the call shows, as a text or an image. */
        val LeadingArguments: Set<String> =
            setOf("text", "painter", "imageVector", "contentDescription", "value", "onValueChange")

        /** The layers that are boards, which have a fill, strokes and corners. */
        val BoardTypes: Set<String> = setOf("frame", "rect", "circle")

        /** The style groups of a root that a copy can override, as they are its parameters. */
        val RootStyleGroups: Set<String> =
            setOf(
                "fill-group",
                "stroke-group",
                "radius-group",
                "shadow-group",
                "layout-gap",
                "layout-padding",
            )

        /** The justifications of a flex layout that space its layers by its gap. */
        val SpacedJustifications: Set<String> = setOf("start", "center", "end")

        const val FieldValue: String = "value"
        const val FieldPlaceholder: String = "placeholder"

        /** The layer of a password that shows its text, and the parameter that says if it does. */
        const val VisibilityLayer: String = "toggle visibility"
        const val IsTextVisible: String = "isTextVisible"

        /** The variant values of a selected, checked or active component. */
        val SelectedValues: Set<String> =
            setOf("selected", "active", "checked", "on", "true", "yes")

        /** Compose's blur: σ = [BlurSigmaScale] × radius + [BlurSigmaOffset]. */
        const val BlurSigmaScale: Double = 0.57735
        const val BlurSigmaOffset: Double = 0.5

        val PaddingKeys: List<String> = listOf("p1", "p2", "p3", "p4")
        val MarginKeys: List<String> = listOf("m1", "m2", "m3", "m4")
        val RadiusKeys: List<String> = listOf("r1", "r2", "r3", "r4")

        /** Variant values that are interaction states, which Compose handles. */
        val InteractionStates: Set<String> =
            setOf("hover", "hovered", "pressed", "focus", "focused")

        /** The style overrides a copy can't have, as its component is a slot. */
        val StyleOverrides: Set<String> =
            setOf(
                "fill-group",
                "layout-gap",
                "layout-padding",
                "radius-group",
                "shadow-group",
                "stroke-group",
                "text-content-attribute",
                "text-font-group",
                "visibility-group",
            )

        /** The names Penpot gives new layers, as `Text`, `Rectangle 2` or `Board`. */
        val GenericName: Regex =
            Regex(
                "^(text|rectangle|ellipse|board|frame|group|path|image|vector|line|curve|bool|" +
                    "component|layer|copy of .*|.* copy)( \\d+)?$|^\\d*$",
                RegexOption.IGNORE_CASE,
            )
    }
}
