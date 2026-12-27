package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentsConfig.Companion.isIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
    /** The class of the resources of Compose with the images, null if they are in the code. */
    val resources: PenpotResources? = null,
    /** The fonts of the project, which say where the letters rest. */
    val fonts: PenpotFonts = PenpotFonts(),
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

/** A problem of a variant of a component, in its layer by the names of the ones around it. */
private data class Problem(
    val rule: PenpotComponentRule,
    val message: String,
    val layer: List<String>,
)

/** Why a component is not generated: [message] says where and how to fix it. */
internal data class PenpotComponentViolation(
    val component: String,
    val rule: PenpotComponentRule,
    val message: String,
    /** The names of the layers down to the one that breaks the rule, empty for the root board. */
    val layer: List<String> = emptyList(),
    /** The component whose own violations are the cause of this one, null for a real one. */
    val cause: String? = null,
) {
    override fun toString(): String = "$component: $message"
}

internal data class PenpotGeneratedComponents(
    val files: List<PenpotGeneratedFile>,
    /** The files of the images for the directory `drawable` of the resources of Compose. */
    val drawables: List<PenpotGeneratedFile> = emptyList(),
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
    /** How to call the composable of each generated component, by Penpot name. */
    val apis: Map<String, PenpotComponentApi> = emptyMap(),
    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    val notes: Map<String, List<String>> = emptyMap(),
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
    sources: List<PenpotComponent>,
    private val tokens: PenpotTokens,
    private val config: PenpotComponentsConfig,
    private val drawings: PenpotDrawings = PenpotDrawings(),
    /** The layers that the copies of the screens hide: they are optional in their components. */
    screenHiddenLayers: List<PenpotHiddenLayer> = emptyList(),
    /** The texts of several lines of the copies of the screens: their components wrap them. */
    screenWrappedTexts: List<PenpotWrappedText> = emptyList(),
    /** The texts whose most lines the copies of the screens say, with `@lines`. */
    private val screenLimitedTexts: List<PenpotLimitedText> = emptyList(),
    /** The texts that the copies of the screens hide in a narrow row, with `@collapse`. */
    private val screenCollapsedTexts: List<PenpotCollapsedText> = emptyList(),
    /** The lists whose items have other widths in the copies of the screens. */
    private val screenSizedLists: Set<PenpotSizedList> = emptySet(),
    /** The boards whose copies in the screens have another sizing token. */
    private val screenStyledLayers: Set<PenpotStyledLayer> = emptySet(),
    /** A screen has a board that is clicked, so it needs the effects of the clicks. */
    private val screensHaveClicks: Boolean = false,
    /** The screens draw icons out of the components, with their same function. */
    private val screensHaveIcons: Boolean = false,
) {

    /** The variants that no caller chooses, as the ones of a field with the focus, by component. */
    private val states: Map<String, PenpotDrawnStates> = sources.associate {
        it.name to PenpotDrawnStates.of(it)
    }

    /** The components as they are in Penpot, with those variants. */
    private val sourcesByName: Map<String, PenpotComponent> = sources.associateBy { it.name }

    private val components: List<PenpotComponent> = sources.map { source ->
        // Two components with one name, which is a violation, are the last one there
        if (sourcesByName[source.name] === source) states.getValue(source.name).component
        else source
    }

    private val screenHiddenLayers: List<PenpotHiddenLayer> = screenHiddenLayers.map { hidden ->
        states[hidden.component]?.let {
            hidden.copy(properties = it.properties(hidden.properties))
        } ?: hidden
    }

    private val screenWrappedTexts: List<PenpotWrappedText> = screenWrappedTexts.map { wrapped ->
        states[wrapped.component]?.let {
            wrapped.copy(properties = it.properties(wrapped.properties))
        } ?: wrapped
    }

    /**
     * The fields that another one has a copy of, as the one of a password, and whose message is
     * only under their box with an error: see [PenpotFieldMessage].
     */
    private val overlaidFields: Set<String> by lazy {
        fun copies(shape: PenpotShape): List<String> =
            listOfNotNull(shape.component) + shape.children.flatMap(::copies)
        components
            .filter { it.marks.textField == PenpotTextField.Password }
            .flatMap { component -> component.variants.flatMap { copies(it.root) } }
            .filter { name ->
                val field: PenpotComponent? = componentsByName[name]
                val message: String? = field?.marks?.error
                message != null &&
                    field.variants.all { variant ->
                        val last: PenpotShape? = variant.root.children.lastOrNull()
                        last != null && last.isHidden && last.name.trim() == message
                    }
            }
            .toSet()
    }

    private val theme: String = "${config.themeName.toPascalName()}Theme"

    private val tokensByName: Map<String, PenpotToken> =
        tokens.sets.values.flatten().associateBy { it.name }

    private val themes: PenpotThemes = PenpotThemes(tokens)

    private val hints = PenpotTokenHints(tokens)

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
     * The components whose copies are inside a code, as its cells: the code draws each cell with
     * the enum of its state, so their variants stay enums.
     */
    private val codeCellComponents: Set<String> by lazy {
        fun copies(shape: PenpotShape): List<String> =
            shape.children.flatMap { child -> listOfNotNull(child.component) + copies(child) }
        components
            .filter { it.marks.textField == PenpotTextField.Code }
            .flatMap { component -> component.variants.flatMap { copies(it.root) } }
            .toSet()
    }

    /**
     * The root style groups that copies override, by the name of their component, as `stroke-group`
     * for a copy with another border: the component takes them as parameters.
     */
    private val overriddenGroups: Map<String, Set<String>> by lazy {
        val screens: Map<String, List<PenpotStyledLayer>> =
            screenStyledLayers.filter { it.layer.isEmpty() }.groupBy { it.component }
        (copiesByComponent.keys + screens.keys).associateWith { component ->
            copiesByComponent[component]
                .orEmpty()
                .flatMap { copy -> touched(copy).filter { it in RootStyleGroups } }
                .toSet() + screens[component].orEmpty().map { it.style.group }
        }
    }

    /**
     * The [layer] of the [copy] has the corners of the root of its component, which [style] gives
     * to it as `shape`, and the copy gives both the same corners, the ones that it passes as
     * `shape`: its corners are drawn by the parameter. [isTouched] says that it must override them.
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

    /**
     * The styles of the layers of the components that a copy changes: they are parameters. The
     * official component of Material takes no more styles than its own, so there the others aren't
     * used.
     */
    private val styledLayers: Set<PenpotStyledLayer> by lazy {
        val changed: List<PenpotStyledLayer> = copiesByComponent.flatMap { (component, copies) ->
            copies
                .flatMap(::layerChanges)
                .filter { it.hasToken }
                .map {
                    PenpotStyledLayer(component, it.name, it.style)
                }
        }
        screenStyledLayers + changed
    }

    /**
     * A [style] that a copy changes in a [layer] of its component, with a token for its value or
     * without one, which the code can't pass.
     */
    private class LayerChange(
        val layer: PenpotLayerOverride,
        val style: PenpotLayerStyle,
        val hasToken: Boolean,
    ) {
        val name: String = layer.name.trim()
    }

    /**
     * The styles that a [copy] changes in the layers of its component, besides the ones that the
     * component takes for all of its copies: see [RootStyle].
     */
    private fun layerChanges(copy: PenpotShape): List<LayerChange> {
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
    private fun variantOf(component: PenpotComponent, copy: PenpotShape): PenpotVariant? =
        component.variants.firstOrNull { it.properties == copy.copiedVariant }
            ?: component.variants.firstOrNull()

    /** The alignment of a [text], as `TextAlign.End`, null for the one of the start. */
    private fun alignment(text: PenpotShape): String? =
        when (text.textStyles.firstOrNull()?.get("textAlign")) {
            "center" -> "TextAlign.Center"
            "right" -> "TextAlign.End"
            "justify" -> "TextAlign.Justify"
            else -> null
        }

    /** The [layer] of a [copy] as its [component] has it. */
    private fun mainLayer(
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
    private fun gapKey(
        component: PenpotComponent,
        copy: PenpotShape,
        layer: PenpotLayerOverride,
    ): String =
        if (mainLayer(component, copy, layer)?.flexDirection == "column") "rowGap" else "columnGap"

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
    private fun maskOf(shape: PenpotShape): PenpotMask? {
        if (shape.component == null || shape.componentKind != PenpotComponentKind.Image) return null
        return drawings.images.firstOrNull { it.name == shape.component }?.mask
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
        shape in coverPictures ||
            (shape.proportionLock && board.clipsContent && isAsLargeAs(shape, board))

    private fun isAsLargeAs(shape: PenpotShape, board: PenpotShape): Boolean =
        shape.width >= board.width - SizeTolerance && shape.height >= board.height - SizeTolerance

    /**
     * The copies of images that cover the board that clips them in a component, whose copies resize
     * them to cover their board when they resize it, as the photo of a thumbnail in a cover, and
     * never to another size: Penpot keeps a centered layer at its size, so each copy stretches it,
     * and the code crops it to the board, as with the proportion lock. In a board that doesn't clip
     * its layers, as the one of a shadow, they have its size.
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
                                    isAsLargeAs(child, board) &&
                                    (board.clipsContent || isAsLargeAs(board, child))
                            ) {
                                add(child)
                            }
                        }
                    }
                    component.variants.forEach { collect(it.root) }
                }
        }
    }

    /** The icon next to the text [layer] of a [row], the one before it first, or null. */
    private fun collapsedNeighbor(row: PenpotShape, layer: String): PenpotShape? {
        val flow: List<PenpotShape> = row.children.filterNot { it.isAbsolute }
        val index: Int = flow.indexOfFirst { it.type == "text" && it.name.trim() == layer }
        if (index < 0 || row.wrap == "wrap") return null
        return listOfNotNull(flow.getOrNull(index - 1), flow.getOrNull(index + 1))
            .firstOrNull(::isPicture)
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
        // A copy of a screen hides a layer that its variant draws, as the trailing text of a row
        screenHiddenLayers.filter(::drawnByVariant).forEach {
            hidden.getOrPut(it.component, ::mutableSetOf) += it.layer
        }
        hidden
    }

    /**
     * The texts that a copy draws on several lines, in the screens or inside another component, by
     * the name of their component.
     */
    private val wrappedTexts: Map<String, List<PenpotWrappedText>> by lazy {
        fun inCopies(shape: PenpotShape, place: String): List<PenpotWrappedText> =
            PenpotTextLines.ofCopy(shape.wrappedTexts, place) +
                shape.children.flatMap { inCopies(it, place) }
        val inComponents: List<PenpotWrappedText> = components.flatMap { component ->
            component.variants.flatMap { inCopies(it.root, component.name) }
        }
        (inComponents + screenWrappedTexts).groupBy { it.component }
    }

    /**
     * The texts whose most lines a copy says with `@lines` in its name, in the screens or inside
     * another component, by the name of their component: they are parameters of it.
     */
    private val limitedTexts: Map<String, Set<String?>> by lazy {
        fun inCopies(shape: PenpotShape): List<PenpotLimitedText> =
            PenpotTextLines.limited(shape.component, shape.copyMarks) +
                shape.children.flatMap(::inCopies)
        (components.flatMap { it.variants }.flatMap { inCopies(it.root) } + screenLimitedTexts)
            .groupBy({ it.component }, { it.layer })
            .mapValues { (_, layers) -> layers.toSet() }
    }

    /**
     * The texts that the copies of a component hide in a narrow row, by its name: the ones of its
     * own mark, `@collapse: label`, and the ones of the marks of its copies.
     */
    private val collapsedTexts: Map<String, Set<String>> by lazy {
        fun inCopies(shape: PenpotShape): List<PenpotCollapsedText> =
            listOfNotNull(PenpotCollapse.of(shape.component, shape.copyMarks)) +
                shape.children.flatMap(::inCopies)
        val inComponents: List<PenpotCollapsedText> = components.flatMap { component ->
            listOfNotNull(
                component.marks.collapse?.let { PenpotCollapsedText(component.name, it) }
            ) + component.variants.flatMap { inCopies(it.root) }
        }
        (inComponents + screenCollapsedTexts).groupBy({ it.component }, { it.layer }).mapValues {
            (_, layers) ->
            layers.toSet()
        }
    }

    /** The copy [shape] hides its text in a narrow row. */
    private fun isCollapsed(shape: PenpotShape): Boolean {
        val main: PenpotMarks = componentsByName[shape.component]?.marks ?: return false
        return main.collapse != null || PenpotCollapse.of(shape.component, shape.copyMarks) != null
    }

    /** What the texts of each component are, by its name: see [drawsText]. */
    private val textsByComponent: MutableMap<String, Boolean> = mutableMapOf()
    private val valuesByComponent: MutableMap<String, Boolean> = mutableMapOf()
    private val wordsByComponent: MutableMap<String, Boolean> = mutableMapOf()

    /** [shape] is a text or has one inside, also in its copies of components. */
    private fun drawsText(shape: PenpotShape): Boolean = anyText(shape, textsByComponent) { true }

    /** [shape] is a value, as an amount, or has one inside: see [PenpotTextLines.isValue]. */
    private fun drawsValue(shape: PenpotShape): Boolean =
        anyText(shape, valuesByComponent) { it.isValue }

    /** [shape] has words that say what it is, which a value, as the count of a bell, doesn't. */
    private fun drawsWords(shape: PenpotShape): Boolean =
        anyText(shape, wordsByComponent) { !it.isValue && !it.isHidden }

    private fun anyText(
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
    private fun drawnByVariant(hidden: PenpotHiddenLayer): Boolean {
        val component: PenpotComponent = componentsByName[hidden.component] ?: return false
        val variant: PenpotVariant =
            component.variants.firstOrNull { it.properties == hidden.properties }
                ?: component.variants.singleOrNull()
                ?: return false
        fun drawn(shape: PenpotShape): Boolean =
            // The main keeps only the layers that it draws
            shape.children.any { child ->
                child.name.trim() == hidden.layer ||
                    (!child.name.trim().endsWith(ListMark) &&
                        child.component == null &&
                        drawn(child))
            }
        return drawn(variant.root)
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
        val parent: String? =
            layer.substringBeforeLast(PathSeparator).takeIf { PathSeparator in layer }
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

    private fun isImage(shape: PenpotShape): Boolean =
        shape.component != null && shape.componentKind == PenpotComponentKind.Image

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
        // A calendar takes what its days take, so they are generated before it
        val (calendars: List<PenpotComponent>, others: List<PenpotComponent>) =
            generating.partition { it.marks.calendar != null }
        val generatedByName: MutableMap<String, Generated> = mutableMapOf()
        (others + calendars).forEach { component ->
            val items: Map<String, PenpotComponentApi> =
                if (component.marks.calendar == null) emptyMap()
                else generatedByName.mapValues { it.value.api }
            val generation = ComponentGeneration(component, functionNames, items)
            generation.generate()?.let {
                generatedByName[component.name] = it
                generation.missingWarning?.let { warning -> warnings += warning }
            }
            violations += generation.violations
        }
        val results: List<Pair<PenpotComponent, Generated>> = generating.mapNotNull { component ->
            generatedByName[component.name]?.let { component to it }
        }

        val clashes: Set<String> =
            results.groupBy { it.second.functionName }.filterValues { it.size > 1 }.keys
        val files: MutableList<PenpotGeneratedFile> = mutableListOf()
        val generated: MutableList<String> = mutableListOf()
        val valid: Set<String> =
            results.filterNot { it.second.functionName in clashes }.map { it.first.name }.toSet()
        val failed: Set<String> = violations.map { it.component }.toSet()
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
                        cause = missing.first().takeIf { missing.all(failed::contains) },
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
        val hasIcon: Boolean =
            screensHaveIcons ||
                results.any { (component, it) -> component.name in generated && it.hasIcon }
        if (hasIcon) {
            files += iconFile()
        }
        if (calendars.any { it.name in generated }) {
            files +=
                PenpotGeneratedFile(
                    fileName = "${calendarPrefix}Calendar.kt",
                    content =
                        PenpotCalendarCode.shared(
                            prefix = calendarPrefix,
                            packageName = config.packageName,
                            isScaled =
                                results.any { (_, it) -> it.api.calendar?.scaledWidth != null },
                        ),
                )
        }
        if (
            screensHaveClicks ||
                results.any { (component, it) -> component.name in generated && it.hasClick }
        ) {
            files += PenpotClickEffects.file(themePrefix, config.packageName, ::clickToken)
        }
        if (files.any { ".${PenpotPictureGlow.Function}(" in it.content }) {
            files += PenpotPictureGlow.designFile(themePrefix, config.packageName)
        }
        if (overlaidFields.isNotEmpty()) {
            files += PenpotFieldMessage.file(themePrefix, config.packageName)
        }
        if (collapsedTexts.isNotEmpty()) {
            files += PenpotCollapse.file(themePrefix, config.packageName)
        }
        val drawn: PenpotGeneratedDrawings =
            PenpotDrawingGenerator(drawings, config, themes).generate()
        return PenpotGeneratedComponents(
            files = (files + drawn.files).sortedBy { it.fileName },
            drawables = drawn.drawables,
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
            apis =
                results
                    .filter { it.first.name in generated }
                    .associate { (component, result) -> component.name to result.api },
            notes = mapOf(PenpotScreenNotes.WeekendStrokes to weekendStrokes.sorted()),
        )
    }

    /** The components with a stroke in the days of the weekend, which isn't drawn. */
    private val weekendStrokes: MutableSet<String> = mutableSetOf()

    /** The composable that draws the icons, as `SampleIcon`. */
    private val iconFunction: String = "${config.themeName.toPascalName()}Icon"

    /** What the names of the functions of the calendars start with, as `Sample`. */
    private val calendarPrefix: String = config.themeName.toPascalName()

    /** What the names of the functions of the clicks start with, as `Sample`. */
    private val themePrefix: String = config.themeName.toPascalName()

    /** [shape] shows a background or a border, not only the corners of one. */
    private fun isSeen(shape: PenpotShape): Boolean =
        shape.fills.isNotEmpty() || shape.strokes.isNotEmpty() || shape.type == "circle"

    private fun isPainted(shape: PenpotShape): Boolean =
        shape.fills.isNotEmpty() ||
            shape.strokes.isNotEmpty() ||
            shape.type == "circle" ||
            RadiusKeys.any { shape.isSet(it, shape.radius[it]) }

    /**
     * What the effects of a click on a layer cover, the same in its [layers], the ones of the
     * variants that only differ in their state: an option has the shape of the selected one.
     */
    private fun clickLook(layers: List<PenpotShape>): PenpotClickEffects.Look {
        fun hasTexts(shape: PenpotShape): Boolean =
            shape.type == "text" || shape.children.any(::hasTexts)
        val isIcon: Boolean = layers.all { layer ->
            val (short: Double, long: Double) = listOf(layer.width, layer.height).sorted()
            !hasTexts(layer) && long <= short * IconRatio && long <= IconSize
        }
        if (layers.any(::isSeen)) return PenpotClickEffects.Look(PenpotClickEffects.Kind.Layer)
        if (isIcon) return PenpotClickEffects.Look(PenpotClickEffects.Kind.Circle)
        val sides: Double = layers.minOf { ownSpace(it, isVertical = false) }
        val tops: Double = layers.minOf { ownSpace(it, isVertical = true) }
        val isRow: Boolean = layers.none { it.horizontalSizing == "auto" }
        val hasLine: Boolean = layers.any { layer -> layer.children.any(::isLine) }
        return PenpotClickEffects.Look(
            kind = PenpotClickEffects.Kind.Around,
            hasSides = sides >= ClickPadding,
            hasTops = tops >= ClickPadding,
            isListed =
                isRow &&
                    if (hasLine) tops >= ClickPadding
                    else sides < ClickPadding && tops >= ListedPadding,
        )
    }

    /** [shape] is a line between the rows of a list, or a copy of one. */
    private fun isLine(shape: PenpotShape): Boolean =
        shape.height in 0.0..LineSize && shape.horizontalSizing == "fill"

    /**
     * The least space that [shape] has around its content above and below it, if [isVertical], or
     * at its sides: its padding, and the ones of the boards without a background that are its
     * edges.
     */
    private fun ownSpace(shape: PenpotShape, isVertical: Boolean): Double {
        val (before: String, after: String) = if (isVertical) "p1" to "p3" else "p4" to "p2"
        val isAlong: Boolean = shape.flexDirection.startsWith("column") == isVertical
        val layers: List<PenpotShape> =
            shape.children.filterNot { it.isHidden || it.isAbsolute || isLine(it) }
        if (shape.component != null || !shape.hasFlow || layers.isEmpty()) return 0.0
        fun size(layer: PenpotShape): Double = if (isVertical) layer.height else layer.width
        fun inside(layer: PenpotShape): Double =
            if (isSeen(layer)) 0.0 else ownSpace(layer, isVertical)
        val padding: Double = minOf(shape.padding[before] ?: 0.0, shape.padding[after] ?: 0.0)
        if (isAlong) return padding + minOf(inside(layers.first()), inside(layers.last()))
        val inner: Double =
            size(shape) - (shape.padding[before] ?: 0.0) - (shape.padding[after] ?: 0.0)
        return padding +
            layers.minOf { layer ->
                val isCentered: Boolean = shape.alignItems == "center"
                val rest: Double = if (isCentered) maxOf(0.0, inner - size(layer)) / 2 else 0.0
                rest + inside(layer)
            }
    }

    /** The variants of [component] that only differ from [variant] in their state, and itself. */
    private fun stateVariants(
        component: PenpotComponent,
        variant: PenpotVariant,
    ): List<PenpotVariant> {
        // Once, and not for each variant: a row may have hundreds of them
        val stateful: Set<String> =
            component.variants
                .flatMap { it.properties.entries }
                .filter { it.value.trim().lowercase() in StateValues }
                .map { it.key }
                .toSet()
        fun others(properties: Map<String, String>): Map<String, String> =
            properties.filterNot { (name, _) ->
                name.trim().lowercase() in StateProperties || name in stateful
            }
        val own: Map<String, String> = others(variant.properties)
        return component.variants.filter { others(it.properties) == own }
    }

    private fun clickLook(
        component: PenpotComponent,
        variant: PenpotVariant,
    ): PenpotClickEffects.Look = clickLook(stateVariants(component, variant).map { it.root })

    /** The variant of its [main] that the copy [shape] is, or the first one. */
    private fun variantOf(shape: PenpotShape, main: PenpotComponent): PenpotVariant =
        main.variants.firstOrNull { it.properties == shape.copiedVariant } ?: main.variants.first()

    /** [component] is clicked whole, and not by its days. */
    private fun isClicked(component: PenpotComponent): Boolean =
        component.marks.clickable != null && component.marks.calendar == null

    /** [shape], or a layer inside it, may be clicked, as what a slot or a list has. */
    private fun mayHaveClicks(shape: PenpotShape): Boolean =
        hasClicks(shape) ||
            shape.name.trim().let { it.endsWith(SlotMark) || it.endsWith(ListMark) } ||
            shape.children.any(::mayHaveClicks)

    /** Something in the design is clicked, so the file of the effects exists. */
    private val isAnythingClicked: Boolean by lazy {
        screensHaveClicks || components.any(::hasClicks)
    }

    /** [shape] is clicked, or a layer inside it, in its copies too. */
    private fun hasClicks(shape: PenpotShape): Boolean =
        shape.clicked != null ||
            shape.children.any(::hasClicks) ||
            componentsByName[shape.component]?.let(::hasClicks) == true

    private fun hasClicks(component: PenpotComponent): Boolean =
        component.marks.clickable != null ||
            component.marks.calendar != null ||
            component.variants.any { variant -> hasClicks(variant.root) }

    /**
     * A layer of [component] fills its width, which is its caller's. Not one that hugs its layers
     * or has a sizing token, whose own code has its width, nor one without a width before it is
     * drawn: see [isMeasuredLate].
     */
    private fun fillsWidth(component: PenpotComponent): Boolean =
        !isMeasuredLate(component) &&
            component.variants.any { variant ->
                val root: PenpotShape = variant.root
                root.hasFlow &&
                    root.horizontalSizing != "auto" &&
                    root.tokens["width"] == null &&
                    root.children.any { !it.isAbsolute && it.horizontalSizing == "fill" }
            }

    /**
     * [component] has something that Compose only measures when it draws it, without intrinsic
     * sizes, in its copies too: the pages of a calendar or a progress track.
     */
    private fun isMeasuredLate(component: PenpotComponent): Boolean {
        fun isLate(shape: PenpotShape): Boolean =
            shape.name.trim().equals(ProgressFillName, ignoreCase = true) ||
                shape.children.any(::isLate) ||
                componentsByName[shape.component]?.let(::isMeasuredLate) == true
        return component.marks.calendar != null || component.variants.any { isLate(it.root) }
    }

    /** The folders of the color tokens, with the types of their tokens. */
    private val colorFolders: List<PenpotTokenFolder<String>> by lazy {
        val colors: Map<String, String> =
            tokensByName.values
                .filter { it.name.startsWith("color.") }
                .associate { PenpotTokenFolder.path(it.name.substringAfter(".")) to it.type }
        PenpotTokenFolder.of(themePrefix, "color", colors).all()
    }

    /** The class of the colors of a month of [folder], as `color.month`, or null if it has none. */
    private fun monthColorsType(folder: String): String? {
        val months: PenpotTokenFolder<String> =
            colorFolders.firstOrNull { it.name == PenpotTokenFolder.path(folder) } ?: return null
        val month: PenpotTokenFolder<String> =
            months.folders.values.firstOrNull { it.isShared } ?: return null
        val areColors: Boolean = month.tokens.values.all { it == "color" }
        return month.className.takeIf { areColors && month.folders.isEmpty() }
    }

    /** The value of the optional [token] of the effects of the clicks, or null without it. */
    private fun clickToken(token: PenpotClickEffects.Token): String? {
        val design: PenpotToken = tokensByName[token.token] ?: return null
        val value = "$theme.${PenpotTokenFolder.path(token.token)}"
        return when {
            design.type != "shadow" -> value
            isShadowLayers(token.token) -> "$value.drop"
            else -> "listOf($value)"
        }
    }

    /** The days in the board of the names of the days of the week of a calendar. */
    private val Weekend: List<String> = listOf("DayOfWeek.SATURDAY", "DayOfWeek.SUNDAY")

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
        // A variant without `@clickable` isn't clicked, but the ones that have it agree on how
        val clicks: Map<PenpotClickable, List<PenpotVariant>> =
            variants.filter { it.marks.clickable != null }.groupBy { it.marks.clickable!! }
        if (clicks.size > 1) {
            return listOf(
                "its variants are clicked in different ways: " +
                    clicks.entries.joinToString("; ") { (clickable, having) ->
                        "${having.joinToString { it.label() }} " +
                            "${if (having.size == 1) "has" else "have"} " +
                            "`${PenpotMarks.mark(PenpotMarks.Clickable, clickable.value)}`"
                    } +
                    ": write the same in every variant that is clicked"
            )
        }
        val all: List<String> =
            variants
                .flatMap { it.marks.marks }
                .filter { !it.startsWith(PenpotMarks.mark(PenpotMarks.Clickable)) }
                .distinct()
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
        val api: PenpotComponentApi,
        val uses: Set<String>,
        val hasIcon: Boolean,
        /** It uses the effects of [PenpotClickEffects]. */
        val hasClick: Boolean,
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
        /** Each argument is in its own line, for a call inside another one. */
        val isBlock: Boolean = false,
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
     * A variant property whose values have different parameters, as `purpose=events|status`: a
     * sealed interface, with a class for each value that holds what only its variants have.
     */
    private class SealedProperty(
        val property: String,
        /** The sealed interface, as `CalendarDayPurpose`. */
        val type: String,
        val values: List<SealedValue>,
    ) {
        /** The value of the variant at [index] of the component. */
        fun valueAt(index: Int): SealedValue = values.first { index in it.indices }
    }

    /** A value of a [SealedProperty], as `status`, and the variants that have it. */
    private class SealedValue(
        val value: String,
        /** Its class, as `CalendarDayPurpose.Status`. */
        val type: String,
        /** The indexes of its variants among the ones of the component. */
        val indices: List<Int>,
        val variants: List<PenpotVariant>,
        /** The other variant properties that change among its variants, the ones of the `when`. */
        val properties: List<String>,
        /** The ones of [properties] that only change in some values: fields of its class. */
        val nested: List<String>,
        /** The enum of each one of [properties], as `CalendarDayState`. */
        val enums: Map<String, String>,
        /** The parameters of the layers that only some values have, which its class holds. */
        val params: Set<String>,
    ) {
        /** It holds nothing, so it is a `data object`. */
        val isObject: Boolean
            get() = nested.isEmpty() && params.isEmpty()
    }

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

    /** The values that all of [copies] have, the same in each one, with their imports. */
    private fun sameItemValues(copies: List<ItemCopy>): Map<String, PenpotItemArgument> =
        copies
            .flatMap { it.values.keys }
            .distinct()
            .mapNotNull { name ->
                val value: String = copies.first().values[name] ?: return@mapNotNull null
                if (copies.all { it.values[name] == value }) {
                    val imports: Set<String> = copies.first().imports[name].orEmpty()
                    name to PenpotItemArgument(value, imports)
                } else null
            }
            .toMap()

    /**
     * A copy of [component] that an item of a list draws, in its [layer], or the item itself if it
     * is null: the [values] that it gives to the parameters of its composable, null for one that
     * the code can't say, with the [imports] of each one, and the layers that it hides, as
     * [hidden].
     */
    private class ItemCopy(
        val layer: String?,
        val component: String,
        val isIcon: Boolean,
        val values: Map<String, String?>,
        val hidden: String,
        val imports: Map<String, Set<String>> = emptyMap(),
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

    /** How a text field takes the whole box that it is alone in: see `fieldBox`. */
    private class FieldBox(val size: List<Call>, val alignment: String, val textAlign: String?)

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

    /** The [side] that a layer goes out of its board by, as `bottom`, as its [padding] `p1`. */
    private class Outset(val side: String, val padding: String)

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
         * A size token that the texts inside can pass, as `heightIn(min = …)`: the design has room
         * for them, and with a larger font, or on more lines, they need more.
         */
        data class Minimum(val reference: String) : Extent

        /**
         * The width of its content, up to the one that the other layers of its row leave, as
         * `weight(1f, fill = false)`.
         */
        data object Shrink : Extent

        /**
         * The aspect ratio of a board with the proportion lock whose other axis fills, as
         * `aspectRatio(472f / 400f)`.
         */
        data class Ratio(val call: Call) : Extent

        /** The size that a copy gives to the layer, or the one of the design without it. */
        data class Copied(val call: Call) : Extent

        /** Hug, the size of the component of a copy, or the size the caller gives the root. */
        data object Content : Extent
    }

    // endregion

    /**
     * A color or a border of a layer of a field: its [base] value, and the ones that it has with
     * the [focused] and the [error] drawings, null if they are the same.
     */
    private class StateValue(
        val kind: Kind,
        val base: String,
        val focused: String?,
        val error: String?,
    ) {
        enum class Kind {
            Color,
            Border,
        }
    }

    private inner class ComponentGeneration(
        private val component: PenpotComponent,
        private val functionNames: Map<String, String>,
        /** How the generated components are called, by name, only for a calendar. */
        private val calendarItems: Map<String, PenpotComponentApi>,
    ) {

        /** It takes combinations of its variants that the design doesn't draw. */
        var missingWarning: String? = null
            private set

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

        /** It has a click, whose effects are in the file of [PenpotClickEffects]. */
        private var hasClick: Boolean = component.marks.calendar != null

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

        /**
         * What the layers with each name are in the variants, as `text` and `icon`: a name with
         * several ones needs a parameter for each.
         */
        private val layerKinds: Map<String, Set<String>> by lazy {
            val kinds: MutableMap<String, MutableSet<String>> = mutableMapOf()
            fun collect(shape: PenpotShape) {
                val kind: String? =
                    when {
                        shape.component == null -> "text".takeIf { shape.type == "text" }
                        shape.componentKind == PenpotComponentKind.Icon -> "icon"
                        shape.componentKind == PenpotComponentKind.Image -> "image"
                        else -> ContentKind
                    }
                if (kind != null) kinds.getOrPut(shape.name.trim(), ::mutableSetOf) += kind
                if (shape.component == null && !shape.name.trim().endsWith(ListMark)) {
                    shape.children.forEach(::collect)
                }
            }
            component.variants.forEach { variant -> variant.root.children.forEach(::collect) }
            kinds
        }

        /**
         * The names of several layers of a variant that are in different boards, as the `title` of
         * a header and the one of a footer: their parameters have the name of their board too, as
         * `headerTitle`.
         */
        private val repeatedNames: Set<String> by lazy {
            component.variants
                .flatMap { variant ->
                    val boards: MutableMap<String, MutableList<String>> = mutableMapOf()
                    fun collect(board: PenpotShape) {
                        if (board.name.trim().endsWith(ListMark)) return
                        board.children.forEach { child ->
                            if (child.component != null || child.type == "text") {
                                boards.getOrPut(child.name.trim(), ::mutableListOf) +=
                                    if (board === variant.root) "" else board.name.trim()
                            }
                            if (child.component == null) collect(child)
                        }
                    }
                    collect(variant.root)
                    boards.filterValues { it.size > 1 && it.distinct().size == it.size }.keys
                }
                .toSet()
        }

        /** What the annotation of the component says, as `@clickable: button`. */
        private val marks: PenpotMarks = component.marks

        /** Its variants that no caller chooses. */
        private val drawnStates: PenpotDrawnStates = states.getValue(component.name)

        /**
         * The field is a copy of another one, as the one of a password, which its caller draws with
         * its states.
         */
        private val hasFieldCopy: Boolean =
            component.marks.textField == PenpotTextField.Password &&
                component.variants.none { variant ->
                    fun has(shape: PenpotShape): Boolean =
                        (shape.type == "text" &&
                            shape.name.trim().lowercase() in setOf(FieldValue, FieldPlaceholder)) ||
                            shape.children.any(::has)
                    has(variant.root)
                }

        /** The milliseconds of a change of the state of a field. */
        private val stateDuration: String by lazy {
            marks.focusedDuration?.let { "$theme.${PenpotTokenFolder.path(it)}.toInt()" }
                ?: "${themePrefix}ClickMotion.In".also { hasClick = true }
        }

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

        /** The values of [selectedValues] of a checkbox or a switch, if there is one of each. */
        private fun toggle(): PenpotComponentToggle? {
            if (component.variants.none { it.marks.clickable?.isToggleable == true }) return null
            val (property: String, on: List<String>) = selectedValues ?: return null
            val off: List<String> =
                component.variants.mapNotNull { it.properties[property] }.distinct() - on.toSet()
            return PenpotComponentToggle(
                property = property,
                on = on.singleOrNull() ?: return null,
                off = off.singleOrNull() ?: return null,
            )
        }

        private fun isSelected(variant: PenpotVariant): Boolean =
            selectedValues?.let { (property, values) -> variant.properties[property] in values }
                ?: false

        /** The variant property generated as a sealed interface, once the variants are built. */
        private var sealed: SealedProperty? = null

        /**
         * The value of [sealed] whose code is being written, inside `with(purpose)`, where the
         * `when` only tells its variants apart; null for the code of every variant.
         */
        private var scope: SealedValue? = null

        /** A `when` of the variants was written inside [scope]. */
        private var scopeVaries: Boolean = false

        /**
         * The variants of [scope] whose one call is being written, as they share it and the others
         * don't; null for the code of all of them.
         */
        private var group: List<PenpotVariant>? = null

        /** The variants whose code is being written, in the order of their values. */
        private val scopeVariants: List<PenpotVariant>
            get() = group ?: scope?.variants ?: component.variants

        /** The variant properties that tell [scopeVariants] apart. */
        private val scopeProperties: List<String>
            get() {
                val properties: List<String> = scope?.properties ?: propertyNames
                val variants: List<PenpotVariant> = group ?: return properties
                return properties.filter { property ->
                    variants.map { it.properties[property] }.distinct().size > 1
                }
            }

        /** The enum of [property] where the code is being written. */
        private fun enumOf(property: String): String =
            scope?.enums?.get(property) ?: enumName(property)

        /** Writes the code of the variants of [value] with [write]. */
        private fun <T> inScope(value: SealedValue, write: () -> T): T {
            val previous: SealedValue? = scope
            scope = value
            try {
                return write()
            } finally {
                scope = previous
            }
        }

        /** Writes the only call of [variants] with [write]. */
        private fun <T> inGroup(variants: List<PenpotVariant>, write: () -> T): T {
            group = variants
            try {
                return write()
            } finally {
                group = null
            }
        }

        /**
         * The selection of [variant], as `selected == CalendarDaySelected.Yes`, where its code is
         * written: inside the value of [sealed] that it has, if there is one.
         */
        private fun selectedOf(variant: PenpotVariant): String? {
            val plan: SealedProperty = sealed ?: return selected
            val (property: String, on: List<String>) = selectedValues ?: return null
            val value: SealedValue = plan.valueAt(component.variants.indexOf(variant))
            if (property !in value.properties)
                return (variant.properties[property] in on).toString()
            val inside: List<String> =
                value.variants.mapNotNull { it.properties[property] }.distinct().filter { it in on }
            return inside
                .joinToString(" || ") {
                    "${parameterName(property)} == ${value.enums.getValue(property)}.${entryName(it)}"
                }
                .ifEmpty { "false" }
        }

        private fun enumName(property: String): String = "$functionName${property.toPascalName()}"

        private fun parameterName(property: String): String = property.toCamelName()

        private fun entryName(value: String): String = value.toPascalName()

        private fun violation(
            rule: PenpotComponentRule,
            message: String,
            layer: List<String> = emptyList(),
        ) {
            violations += PenpotComponentViolation(component.name, rule, message, layer)
        }

        fun generate(): Generated? {
            checkName()
            checkVariants()
            checkMarks()
            // The layers of a component with another violation are checked too, unless its variants
            // can't be told apart
            val isReadable: Boolean =
                component.variants.map { it.properties }.distinct().size ==
                    component.variants.size &&
                    component.variants.all { it.properties.keys == propertyNames.toSet() }
            if (!isReadable) return null

            var builds: List<VariantBuild> =
                component.variants.map { variant ->
                    VariantBuild(variant).apply { build() }
                }
            val problems: Map<Problem, List<VariantBuild>> =
                builds
                    .flatMap { build -> build.problems.map { it to build } }
                    .groupBy({ it.first }, { it.second })
                    .mapValues { (_, inVariants) -> inVariants.distinct() }
            problems.forEach { (problem, inVariants) ->
                val where: String =
                    if (inVariants.size == builds.size || builds.size == 1) ""
                    else inVariants.joinToString(prefix = " (", postfix = ")") { it.label }
                violation(problem.rule, "${problem.message}$where", problem.layer)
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
            sealed = sealedProperty(builds, photo)
            if (marks.material == null && marks.calendar == null) {
                val groups: List<List<PenpotVariant>> =
                    sealed?.values?.map { it.variants } ?: listOf(component.variants)
                PenpotMissingVariants.warning(component, groups)?.let { missingWarning = it }
            }
            // The selection of a variant is written inside the value of the sealed property
            if (sealed != null && selectedValues != null) {
                builds =
                    component.variants.map { variant ->
                        VariantBuild(variant).apply { build() }
                    }
            }
            val merged: List<Param> =
                mergeParams(builds)?.map { param ->
                    if (param.name != photo) param
                    else
                        param.copy(
                            doc =
                                "${param.doc.removeSuffix(".")}; its most vivid color is the color " +
                                    "of the shadows and glows of the component."
                        )
                } ?: return null
            val members: Map<SealedValue, List<Param>> = members(merged, builds)
            val params: List<Param> = topLevel(merged)
            val body: String =
                renderClickSources(builds) +
                    renderFieldFocus(builds) +
                    renderImageColor(builds) +
                    renderFocusManager(builds) +
                    renderStates(builds) +
                    body(builds)
            val calendar: PenpotCalendarView? = marks.calendar
            if (calendar != null) return calendar(calendar, params, builds, body)
            val component: PenpotMaterial3Component? = marks.material
            val official: PenpotMaterial3Call? =
                if (component == null) null else official(component, builds, params) ?: return null
            return Generated(
                functionName = functionName,
                content = file(params, members, body, official),
                api = api(params, members, builds),
                uses = uses,
                hasIcon = hasIcon,
                hasClick = hasClick,
                official = component?.let { officialComponent(it, builds) },
            )
        }

        /**
         * A component marked with `@calendar`: the card of its design, with the days, or the
         * months, that its dates give, and the composables that take them.
         */
        private fun calendar(
            view: PenpotCalendarView,
            params: List<Param>,
            builds: List<VariantBuild>,
            body: String,
        ): Generated? {
            val build: VariantBuild = builds.single()
            val layers: PenpotCalendarLayers = requireNotNull(build.calendarLayers)
            val style: PenpotCalendarStyle = requireNotNull(build.calendarStyle)
            val mark: String = PenpotMarks.mark(PenpotMarks.Calendar, view.value)
            val item: PenpotComponentApi =
                calendarItems[layers.component]
                    ?: run {
                        violation(
                            PenpotComponentRule.Layers,
                            "it draws `${layers.component}`, which is not generated: fix its " +
                                "violations, or include it",
                        )
                        return null
                    }
            if (item.typeParameters.isNotEmpty()) {
                violation(
                    PenpotComponentRule.Lists,
                    "it is `$mark`, but `${layers.component}` has a list, which a date can't " +
                        "give: draw its layers without `[]`",
                )
                return null
            }
            // The number of a day is the text of its copies that is a number
            val texts: List<PenpotShape> =
                componentsByName[layers.component]?.variants.orEmpty().flatMap { texts(it.root) }
            val number: String? =
                texts
                    .groupBy { it.name }
                    .entries
                    .firstOrNull { (_, same) -> same.any { it.isValue } }
                    ?.key
            if (number == null && view != PenpotCalendarView.Months) {
                violation(
                    PenpotComponentRule.Annotations,
                    "it is `$mark`, but `${layers.component}` has no text with the number of " +
                        "the day, as `24`: write one in its main",
                )
                return null
            }
            params
                .filter { it.name in PenpotCalendarCode.Reserved || it.list != null }
                .forEach { param ->
                    violation(
                        PenpotComponentRule.Names,
                        if (param.list != null)
                            "it is `$mark`, and it has the list `${param.list}` out of its days: " +
                                "move it to another component"
                        else
                            "a layer is named `${param.name}`, as a parameter of a calendar: " +
                                "rename it",
                    )
                }
            if (violations.isNotEmpty()) return null
            val itemParameters: List<PenpotCalendarParameter> =
                PenpotCalendarParameter.of(view, item, number)
            fun parameter(param: Param): PenpotCalendarCode.Parameter =
                PenpotCalendarCode.Parameter(
                    name = param.name,
                    type = param.type,
                    doc = param.doc,
                    default = param.default,
                    isText = param.type.removeSuffix("?") == "String",
                )
            val (required: List<Param>, optional: List<Param>) =
                params.partition { it.default == null }
            val code =
                PenpotCalendarCode(
                    name = functionName,
                    penpotName = component.name,
                    view = view,
                    item = item,
                    itemParameters = itemParameters,
                    style = style,
                    prefix = calendarPrefix,
                    required = required.map(::parameter),
                    optional = optional.map(::parameter),
                    monthColorsType = build.monthColors?.let(::monthColorsType),
                )
            imports += code.imports
            build.monthColors?.let { helpers += monthColors(it) }
            imports += itemParameters.flatMap { it.parameter.imports }
            params.forEach { imports += typeImports(it.type) }
            uses += layers.component
            val content: String = buildString {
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
                append(code.render(body))
                helpers.forEach { helper ->
                    appendLine()
                    append(helper)
                }
            }
            return Generated(
                functionName = functionName,
                content = content,
                api =
                    api(params, emptyMap(), builds)
                        .copy(
                            calendar =
                                PenpotCalendarApi(
                                    view = view,
                                    years = code.years,
                                    scaledWidth = code.scaledWidth,
                                    item = item,
                                    itemParameters = itemParameters,
                                    texts =
                                        params
                                            .filter { it.type.removeSuffix("?") == "String" }
                                            .map { it.name.removeSurrounding("`") }
                                            .toSet(),
                                )
                        ),
                uses = uses,
                hasIcon = hasIcon,
                hasClick = hasClick,
                official = null,
            )
        }

        /** The [function] of the color of a month, whose [colors] are in the order of the year. */
        private fun monthColors(folder: String): String = buildString {
            val tokens: List<String> =
                tokensByName.keys
                    .filter { it.startsWith("$folder.${PenpotMonthTokens.Names.first()}.") }
                    .map { it.substringAfterLast(".") }
                    .sorted()
            fun name(token: String): String = token.toCamelName()
            appendLine(
                "/** The design's colors for [month], which fade to the ones of another month. */"
            )
            appendLine("@Composable")
            appendLine(
                "private fun ${PenpotCalendarCode.MonthColorsFunction}(month: Month): " +
                    "${monthColorsType(folder)} {"
            )
            appendLine("    val colors: ${monthColorsType(folder)} =")
            appendLine("        when (month) {")
            PenpotMonthTokens.Names.forEach { month ->
                val path: String = PenpotTokenFolder.path("$folder.$month")
                appendLine("            Month.${month.uppercase()} -> $theme.$path")
            }
            appendLine("        }")
            tokens.forEach {
                appendLine("    val ${name(it)}: Color by animateColorAsState(colors.${name(it)})")
            }
            appendLine("    return remember(${tokens.joinToString { name(it) }}) {")
            appendLine("        ${monthColorsType(folder)}(")
            tokens.forEach { appendLine("            ${name(it)} = ${name(it)},") }
            appendLine("        )")
            appendLine("    }")
            appendLine("}")
        }

        private fun texts(shape: PenpotShape): List<PenpotShape> =
            shape.children
                .filter { it.component == null }
                .flatMap { if (it.type == "text") listOf(it) else texts(it) }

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
                    val isFocused: Boolean =
                        value.trim().equals(PenpotDrawnStates.Focused, ignoreCase = true)
                    // With the mark, what is wrong is what [PenpotDrawnStates.problems] says
                    val isMarked: Boolean =
                        isFocused && marks.focused && drawnStates.problems.isNotEmpty()
                    if (value.trim().lowercase() in InteractionStates && !isMarked) {
                        val isField: Boolean = marks.textField != null && isFocused
                        val fix: String =
                            if (isField) {
                                "add `${PenpotMarks.mark(PenpotMarks.Focused)}` to its " +
                                    "annotation, so the field draws it, or remove it"
                            } else {
                                "remove it"
                            }
                        violation(
                            PenpotComponentRule.Variants,
                            "the variant `$property=$value` is an interaction state: Compose " +
                                "handles pressed, hover and focus, $fix",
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
            val errors: List<String> = annotationErrors(sourcesByName.getValue(component.name))
            errors.forEach { violation(PenpotComponentRule.Annotations, it) }
            if (errors.isNotEmpty()) return
            checkStates()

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
            marks.calendar?.let { view ->
                val mark: String = PenpotMarks.mark(PenpotMarks.Calendar, view.value)
                if (variants.size > 1) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "it is `$mark`, and it has ${variants.size} variants: draw one, as its " +
                            "days have the variants",
                    )
                    return
                }
                listOf(
                        PenpotMarks.Clickable to marks.clickable,
                        PenpotMarks.Material to marks.material,
                    )
                    .filter { (_, value) -> value != null }
                    .forEach { (other, _) ->
                        violation(
                            PenpotComponentRule.Annotations,
                            "it is `$mark` and `${PenpotMarks.mark(other)}`: keep `$mark`, as its " +
                                "days are clicked, not it",
                        )
                    }
                val layers: PenpotCalendarLayers.Result =
                    PenpotCalendarLayers.of(view, variants.single().root)
                if (layers is PenpotCalendarLayers.Result.Wrong) {
                    violation(PenpotComponentRule.Annotations, layers.message)
                }
            }
            checkLayerMarks()
            checkLines()
            checkShrinks()
            checkCollapses()
            checkSpins()
            marks.notClickable.forEach(::checkNotClickable)
            marks.notFocusable.forEach(::checkNotFocusable)
            val clickable: PenpotClickable? = marks.clickable
            if (variants.any { "click" in it.root.interactions && it.marks.clickable == null }) {
                violation(
                    PenpotComponentRule.Annotations,
                    "the root board has a click interaction, and the component isn't clickable: add " +
                        "the line `@clickable`, or `@clickable: button`, to its annotation, or " +
                        "remove the interaction",
                )
            }
            marks.navigate
                ?.takeIf { clickable == null }
                ?.let { screen ->
                    violation(
                        PenpotComponentRule.Annotations,
                        "it is `${PenpotMarks.mark(PenpotMarks.Navigate, screen)}`, and the " +
                            "component isn't clickable: add the line `@clickable`, or " +
                            "`@clickable: button`, to its annotation, or write the link in the " +
                            "name of the layer that is clicked",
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

        /**
         * The variants of `@focused`, `@error` and `@scaled` are there, and the ones of a field
         * only change what doesn't move its text.
         */
        private fun checkStates() {
            drawnStates.problems.forEach { violation(PenpotComponentRule.Annotations, it) }
            marks.focusedDuration?.let { token ->
                if (tokensByName[token]?.type !in TokenKind.Float.types) {
                    violation(
                        PenpotComponentRule.Tokens,
                        "the annotation has `${PenpotMarks.mark(PenpotMarks.Focused, token)}`, " +
                            "which isn't a number token: write one with its milliseconds, or " +
                            "only `${PenpotMarks.mark(PenpotMarks.Focused)}`",
                    )
                }
            }
            if (marks.textField == PenpotTextField.Code && drawnStates.api() != null) {
                violation(
                    PenpotComponentRule.Annotations,
                    "it is a `${PenpotMarks.mark(PenpotMarks.TextField, marks.textField.value)}`, " +
                        "whose cells have its states: remove " +
                        "`${PenpotMarks.mark(PenpotMarks.Focused)}` and " +
                        "`${PenpotMarks.mark(PenpotMarks.Error)}`",
                )
            }
            marks.error
                ?.takeIf { drawnStates.error.isNotEmpty() && !hasFieldCopy }
                ?.let { text ->
                    fun texts(shape: PenpotShape): List<PenpotShape> =
                        if (shape.type == "text") listOf(shape) else shape.children.flatMap(::texts)
                    val lacks: Boolean =
                        drawnStates.error.any { state ->
                            texts(state.drawn).none { it.name.trim() == text && !it.isHidden }
                        }
                    if (lacks) {
                        violation(
                            PenpotComponentRule.Annotations,
                            "the annotation has `${PenpotMarks.mark(PenpotMarks.Error, text)}`, and " +
                                "the variant with the error doesn't show a text `$text`: name it so",
                        )
                    }
                }
            (drawnStates.focused.map { it to null } + drawnStates.error.map { it to marks.error })
                .forEach { (state, message) ->
                    val changes: List<String> =
                        state.changes(message, isOverCopy = hasFieldCopy) { default, drawn ->
                            val states: PenpotDrawnStates? = states[drawn.component]
                            states != null &&
                                default.component == drawn.component &&
                                states.properties(default.copyProperties) ==
                                    states.properties(drawn.copyProperties)
                        }
                    if (changes.isEmpty()) return@forEach
                    violation(
                        PenpotComponentRule.Variants,
                        "the variant ${state.label} changes ${changes.joinToString()}: the " +
                            "states of a field only change its colors, its borders and " +
                            "its message, so nothing moves while it is edited",
                    )
                }
        }

        /**
         * A [board] marked with `@scroll: horizontal`, as [what] says, is a row of one line with a
         * flex layout, whose layers hug their content or have a fixed width: one that fills it
         * would take all the width that it scrolls.
         */
        private fun checkScrollingRow(board: PenpotShape, what: String) {
            val mark: String = PenpotMarks.mark(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)
            val isRow: Boolean = board.layout == "flex" && board.flexDirection == "row"
            when {
                !isRow ->
                    violation(
                        PenpotComponentRule.Annotations,
                        "$what is `$mark`, but it isn't a row with a flex layout: make it one, " +
                            "or remove the mark",
                    )
                board.wrap == "wrap" ->
                    violation(
                        PenpotComponentRule.Annotations,
                        "$what is `$mark`, but it wraps its layers, which never go out of it: " +
                            "make it a row of one line, or remove the mark",
                    )
                else ->
                    board.children
                        .filter { it.horizontalSizing == "fill" }
                        .forEach { layer ->
                            violation(
                                PenpotComponentRule.Annotations,
                                "`${layer.name}` fills the width of $what, which is `$mark`: " +
                                    "make it hug its content or give it a sizing token",
                            )
                        }
            }
        }

        /**
         * The marks in the names of the layers inside the main that aren't copies, as `@clickable`
         * in `minus @clickable`, are valid: only `@clickable`, `@clickable: button` and `@scroll:
         * horizontal`, on a board. A board that scrolls, the root with the mark in the annotation
         * or a layer with the mark in its name, is a row of one line whose layers don't fill it.
         */
        private fun checkLayerMarks() {
            fun layers(shape: PenpotShape): List<PenpotShape> =
                shape.children.flatMap { listOf(it) + layers(it) }
            component.variants.forEach { variant ->
                if (marks.scroll != null) checkScrollingRow(variant.root, "the root board")
                val ofRoot: List<String> = variant.root.layerMarks + variant.root.linkMarks
                if (ofRoot.isNotEmpty()) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the root board has ${ofRoot.joinToString(" and ") { "`$it`" }} " +
                            "in its name: write the marks of a component in the annotation of its " +
                            "main",
                    )
                }
                layers(variant.root)
                    .filter { it.layerMarks.isNotEmpty() }
                    .distinctBy { it.name to it.layerMarks }
                    .forEach { layer ->
                        val errors: List<String> = PenpotMarks.ofLayer(layer.layerMarks).errors
                        errors.forEach {
                            violation(
                                PenpotComponentRule.Annotations,
                                "the layer `${layer.name}`: $it",
                            )
                        }
                        val layerMarks: PenpotMarks = PenpotMarks.ofLayer(layer.layerMarks)
                        val scrolls: Boolean = layerMarks.scroll != null
                        val isBoard: Boolean = scrolls || layerMarks.clickable != null
                        if (errors.isEmpty() && isBoard && layer.type != "frame") {
                            val does: String = if (scrolls) "scrolls" else "is clicked"
                            violation(
                                PenpotComponentRule.Annotations,
                                "the ${layer.type} `${layer.name}` is `${layer.layerMarks.first()}`, " +
                                    "and only a board $does: put it in a board with the mark, or " +
                                    "remove it",
                            )
                        }
                        if (errors.isEmpty() && layer.type == "frame" && scrolls) {
                            checkScrollingRow(layer, "the layer `${layer.name}`")
                        }
                    }
                layers(variant.root)
                    .distinctBy { it.name to it.linkMarks }
                    .flatMap { layer ->
                        PenpotMarks.ofLayer(layer.linkMarks).errors.map {
                            "the layer `${layer.name}`: $it"
                        }
                    }
                    .forEach { violation(PenpotComponentRule.Annotations, it) }
                layers(variant.root)
                    .filter { it.textMarks.isNotEmpty() }
                    .distinctBy { it.name to it.textMarks }
                    .flatMap { text ->
                        PenpotMarks.ofText(text.textMarks).errors.map {
                            "the text `${text.name}`: $it"
                        }
                    }
                    .forEach { violation(PenpotComponentRule.Annotations, it) }
            }
        }

        /**
         * The text of each `@lines` of the annotation, or of the copies, is one of the component.
         */
        private fun checkLines() {
            fun texts(shape: PenpotShape): List<PenpotShape> =
                if (shape.type == "text") listOf(shape) else shape.children.flatMap(::texts)
            // The lines of the texts of a field are what its user writes
            val edited: Set<String> =
                if (marks.textField == null) emptySet() else setOf(FieldValue, FieldPlaceholder)
            val names: List<String> =
                component.variants
                    .flatMap { texts(it.root) }
                    .map { it.name.trim() }
                    .distinct()
                    .filterNot { it.lowercase() in edited }
            fun error(layer: String?): String? {
                val written: String = names.joinToString(" or ") { "`$it`" }
                return when {
                    names.isEmpty() -> "it has no texts: remove the mark"
                    layer == null && names.size > 1 ->
                        "it has several texts: say which one, as " +
                            "`${PenpotMarks.linesMark(count = 2, names.first())}`, with $written"
                    layer != null && layer !in names -> "there is no text `$layer`: write $written"
                    else -> null
                }
            }
            marks.maxLines.forEach { lines ->
                error(lines.layer)?.let {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the annotation has `${PenpotMarks.linesMark(lines.count, lines.layer)}`, " +
                            "and $it",
                    )
                }
            }
            limitedTexts[component.name].orEmpty().forEach { layer ->
                error(layer)?.let {
                    violation(
                        PenpotComponentRule.Annotations,
                        "a copy has `${PenpotMarks.linesMark(count = 2, layer)}` in its name, or " +
                            "another number of lines, and $it",
                    )
                }
            }
        }

        /**
         * The text of each `@shrink` is one of the component, and its smallest size, of a
         * typography token, is smaller than its own one.
         */
        private fun checkShrinks() {
            fun texts(shape: PenpotShape): List<PenpotShape> =
                if (shape.type == "text") listOf(shape) else shape.children.flatMap(::texts)
            val texts: List<PenpotShape> = component.variants.flatMap { texts(it.root) }
            val edited: Set<String> =
                if (marks.textField == null) emptySet() else setOf(FieldValue, FieldPlaceholder)
            marks.shrinks.forEach { shrink ->
                val found: List<PenpotShape> = texts.filter { it.name.trim() == shrink.layer }
                val size: Double? = themes.fontSize(shrink.token)
                val sizes: List<Double> = found.mapNotNull { text ->
                    text.tokens["typography"]?.let(themes::fontSize)
                }
                val error: String? =
                    when {
                        found.isEmpty() ->
                            "there is no text `${shrink.layer}`: write " +
                                texts
                                    .map { it.name.trim() }
                                    .distinct()
                                    .joinToString(" or ") {
                                        "`$it`"
                                    }
                        shrink.layer.lowercase() in edited ->
                            "`${shrink.layer}` is the text of a field, which keeps its size: " +
                                "remove the mark"
                        size == null ->
                            "`${shrink.token}` isn't a typography token of the file: write one " +
                                "whose size is the smallest one of the text"
                        sizes.all { it <= size } ->
                            "`${shrink.token}` has a size of ${size.format()}, and the text one of " +
                                "${sizes.max().format()}: write a token with a smaller one"
                        else -> null
                    }
                if (error != null) {
                    violation(
                        PenpotComponentRule.Annotations,
                        "the annotation has " +
                            "`${PenpotMarks.mark(PenpotMarks.Shrink, shrink.value)}`, and $error",
                    )
                }
            }
        }

        /**
         * The text of each `@collapse`, of the annotation or of the copies, is one of the
         * component, next to an icon in a row, which is what the button is without the text.
         */
        private fun checkCollapses() {
            fun rows(shape: PenpotShape): List<PenpotShape> =
                (if (shape.hasFlow && shape.flexDirection == "row") listOf(shape)
                else emptyList()) + shape.children.flatMap(::rows)
            collapsedTexts[component.name].orEmpty().forEach { layer ->
                val isNextToIcon: Boolean =
                    component.variants.any { variant ->
                        rows(variant.root).any { row -> collapsedNeighbor(row, layer) != null }
                    }
                if (!isNextToIcon) {
                    val mark: String = PenpotMarks.mark(PenpotMarks.Collapse, layer)
                    val place: String =
                        if (marks.collapse == layer) "the annotation has `$mark`"
                        else "a copy has `$mark` in its name"
                    violation(
                        PenpotComponentRule.Annotations,
                        "$place, and there is no text `$layer` next to an icon in a row, which is " +
                            "what is left without it: draw the icon, or remove the mark",
                    )
                }
            }
        }

        /** What turns is seen turning: a ring or a circle of one color looks the same. */
        private fun checkSpins() {
            fun layers(shape: PenpotShape): List<PenpotShape> =
                shape.children.flatMap { listOf(it) + layers(it) }
            val mark: String = PenpotMarks.mark(PenpotMarks.Spin)
            component.variants
                .flatMap { variant ->
                    listOfNotNull(variant.root.takeIf { marks.spins }) +
                        layers(variant.root).filter {
                            it.component == null && PenpotMarks.ofLayer(it.layerMarks).spins
                        }
                }
                .filter { layer ->
                    val radius: Double = minOf(layer.width, layer.height) / 2
                    val isRound: Boolean =
                        layer.width == layer.height &&
                            (layer.type == "circle" ||
                                RadiusKeys.all { (layer.radius[it] ?: 0.0) >= radius })
                    isRound &&
                        layer.children.isEmpty() &&
                        layer.fills.none { "gradient" in it || "image" in it }
                }
                .map { it.name.trim() }
                .distinct()
                .forEach { layer ->
                    violation(
                        PenpotComponentRule.Annotations,
                        "`$layer` is `$mark`, and it is a circle of one color, which looks the " +
                            "same while it turns: draw an arc, as an icon, and mark it",
                    )
                }
        }

        /**
         * The layer of `@not-focusable: <layer>` is a clicked board, the layers whose click is
         * generated, or a copy of a component.
         */
        private fun checkNotFocusable(name: String) {
            fun layers(shape: PenpotShape): List<PenpotShape> =
                shape.children.flatMap { listOf(it) + layers(it) }
            val found: List<PenpotShape> =
                component.variants.flatMap { layers(it.root) }.filter { it.name.trim() == name }
            val focusable: Boolean = found.any {
                (it.clicked != null && it.type == "frame") ||
                    (it.component != null && it.componentKind == PenpotComponentKind.Component)
            }
            val error: String? =
                when {
                    found.isEmpty() ->
                        "there is no layer `$name`: write the name of the layer that the focus " +
                            "skips, or remove the line"
                    !focusable ->
                        "the layer `$name` isn't a clicked board nor a copy of a component, so the focus " +
                            "doesn't stop in it: remove the line"
                    else -> null
                }
            if (error != null) {
                violation(
                    PenpotComponentRule.Annotations,
                    "${PenpotMarks.mark(PenpotMarks.NotFocusable, name)}: $error",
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
                    ParamKind.Style -> !isLayerStyle && style.params.none { it.name == name }
                    ParamKind.Variant,
                    ParamKind.Behavior -> false
                }

        /** The official component takes the style of a text, and not the corners of its layers. */
        private fun PenpotMaterial3Call.uses(param: Param): Boolean =
            Regex("\\b${Regex.escape(param.name)}\\b").containsMatchIn(body)

        /** The style of a layer that a copy changes: see [styledLayers]. */
        private val Param.isLayerStyle: Boolean
            get() = kind == ParamKind.Style && PenpotLayerStyle.ofDoc(doc) != null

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

        /**
         * The variant property whose values have different parameters, generated as a sealed
         * interface: the layers that only some of its values have, or another property that only
         * changes in some of them, as `state` only in `purpose=status`. The one with fewer values
         * goes first, and one whose values have every combination of what changes in them before
         * the others; null if every property has the same parameters in all its values.
         */
        private fun sealedProperty(builds: List<VariantBuild>, photo: String?): SealedProperty? {
            // An official component takes the enums, and a code draws its cells with them
            if (marks.material != null || component.name in codeCellComponents) return null
            val variants: List<PenpotVariant> = component.variants
            fun valuesOf(property: String, indices: Iterable<Int>): List<String> =
                indices.mapNotNull { variants[it].properties[property] }.distinct()
            // The lists, how it behaves, the photo of the shadows and the slots whose default is
            // the design's content, which reads the parameters of the composable, stay in it
            val slots: Set<String> = builds.flatMap { it.slotDefaults.keys }.toSet()
            fun movable(param: Param): Boolean =
                param.kind != ParamKind.Variant &&
                    param.kind != ParamKind.Behavior &&
                    param.kind != ParamKind.Style &&
                    param.list == null &&
                    param.name != photo &&
                    param.name !in slots
            fun candidate(property: String): Pair<SealedProperty, Boolean>? {
                val values: List<String> = valuesOf(property, variants.indices)
                if (values.size < 2) return null
                val groups: Map<String, List<Int>> = values.associateWith { value ->
                    variants.indices.filter { variants[it].properties[property] == value }
                }
                val others: List<String> = propertyNames - property
                val inside: Map<String, Map<String, List<String>>> =
                    groups.mapValues { (_, indices) ->
                        others.associateWith { valuesOf(it, indices) }
                    }
                fun inside(value: String, other: String): List<String> =
                    inside.getValue(value).getValue(other)
                val nested: Set<String> =
                    others
                        .filter { other ->
                            values.map { inside(it, other).toSet() }.distinct().size > 1
                        }
                        .toSet()
                val params: Map<String, Set<String>> = groups.mapValues { (_, indices) ->
                    indices.flatMap { builds[it].params }.filter(::movable).map { it.name }.toSet()
                }
                val common: Set<String> = params.values.reduce(Set<String>::intersect)
                if (nested.isEmpty() && params.values.all { it == common }) return null
                val type: String = enumName(property)
                // One enum for the values where a nested property changes the same way
                val enums: Map<Pair<String, String>, String> =
                    nested
                        .flatMap { other ->
                            val holders: List<String> = values.filter { inside(it, other).size > 1 }
                            val shared: Boolean =
                                holders.map { inside(it, other).toSet() }.distinct().size == 1
                            holders.map { value ->
                                val name: String =
                                    if (shared) enumName(other)
                                    else
                                        "$functionName${value.toPascalName()}${other.toPascalName()}"
                                (value to other) to name
                            }
                        }
                        .toMap()
                val sealedValues: List<SealedValue> = values.map { value ->
                    val indices: List<Int> = groups.getValue(value)
                    val changing: List<String> = others.filter { inside(value, it).size > 1 }
                    SealedValue(
                        value = value,
                        type = "$type.${entryName(value)}",
                        indices = indices,
                        variants = indices.map(variants::get),
                        properties = changing,
                        nested = changing.filter { it in nested },
                        enums = changing.associateWith { enums[value to it] ?: enumName(it) },
                        params = params.getValue(value) - common,
                    )
                }
                val isComplete: Boolean = sealedValues.all { sealedValue ->
                    sealedValue.indices.size ==
                        sealedValue.properties.fold(1) { product, other ->
                            product * inside(sealedValue.value, other).size
                        }
                }
                return SealedProperty(property, type, sealedValues) to isComplete
            }
            val candidates: List<Pair<SealedProperty, Boolean>> =
                propertyNames
                    .sortedBy { valuesOf(it, variants.indices).size }
                    .mapNotNull(::candidate)
            return (candidates.firstOrNull { it.second } ?: candidates.firstOrNull())?.first
        }

        /** The names of the parameters that the classes of the [sealed] property hold. */
        private val sealedMembers: Set<String>
            get() =
                sealed
                    ?.values
                    ?.flatMap { value -> value.params + value.nested.map(::parameterName) }
                    ?.toSet()
                    .orEmpty()

        /** The parameters of the composable: the [merged] ones that no class of [sealed] holds. */
        private fun topLevel(merged: List<Param>): List<Param> {
            val plan: SealedProperty = sealed ?: return merged
            val property: String = parameterName(plan.property)
            val members: Set<String> = sealedMembers
            return merged.mapNotNull { param ->
                when {
                    param.kind == ParamKind.Variant && param.name == property ->
                        param.copy(
                            type = plan.type,
                            doc =
                                "the `${plan.property}` variant, with what only its variants have.",
                        )
                    param.name in members -> null
                    else -> param
                }
            }
        }

        /** The fields of the class of each value of [sealed]: its nested properties and layers. */
        private fun members(
            merged: List<Param>,
            builds: List<VariantBuild>,
        ): Map<SealedValue, List<Param>> {
            val plan: SealedProperty = sealed ?: return emptyMap()
            return plan.values.associateWith { sealedValue ->
                val scoped: List<VariantBuild> = sealedValue.indices.map(builds::get)
                sealedValue.nested.map { property ->
                    Param(
                        name = parameterName(property),
                        type = sealedValue.enums.getValue(property),
                        kind = ParamKind.Variant,
                        doc = "the `$property` variant.",
                    )
                } +
                    merged
                        .filter { it.name in sealedValue.params }
                        .map { it.copy(default = memberDefault(sealedValue, it, scoped)) }
            }
        }

        /**
         * The design's value of a field of the class of [sealedValue], as the default of its
         * parameter has it; none if it changes among the variants of the value, which its class
         * can't tell apart.
         */
        private fun memberDefault(
            sealedValue: SealedValue,
            param: Param,
            scoped: List<VariantBuild>,
        ): String? {
            val design: String =
                scoped.firstNotNullOfOrNull { it.paramDefaults[param.name] } ?: return param.default
            scopeVaries = false
            val default: String =
                inScope(sealedValue) {
                    value(scoped.map { it.paramDefaults[param.name] ?: design })
                }
            return default.takeUnless { scopeVaries }
        }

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
            // The design's value of a parameter that has one, as the weights of the columns; the
            // fields of a sealed class have the one of their variants
            builds
                .flatMap { it.paramDefaults.keys }
                .distinct()
                .filterNot { it in sealedMembers }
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
            helpers += PenpotPictureGlow.RememberImageColor
            val read = "rememberImageColor($photo)"
            if (using.size == builds.size) return "    val $ImageColor: Color = $read\n"
            val condition: String =
                if (sealed != null) value(builds.map { it.usesImageColor.toString() })
                else
                    using.joinToString(" || ") { build ->
                        val test: String =
                            build.variant.properties.entries.joinToString(" && ") {
                                (property, value) ->
                                "${parameterName(property)} == ${enumName(property)}.${entryName(value)}"
                            }
                        if (using.size > 1 && build.variant.properties.size > 1) "($test)" else test
                    }
            return "    val $ImageColor: Color = if ($condition) $read else Color.Transparent\n"
        }

        /** The `FocusManager` that the keys of its fields move the focus with. */
        private fun renderFocusManager(builds: List<VariantBuild>): String {
            if (builds.none { it.usesFocusManager }) return ""
            imports += PenpotKeyboard.FocusManagerImports
            return PenpotKeyboard.FocusManagerLine
        }

        /** What gives the focus to a field from the click on its box: see [isFieldArea]. */
        private fun renderFieldFocus(builds: List<VariantBuild>): String {
            if (builds.none { it.usesFieldFocus }) return ""
            imports += listOf(Imports.Remember, "androidx.compose.ui.focus.FocusRequester")
            return "    val $FieldFocus: FocusRequester = remember { FocusRequester() }\n"
        }

        /**
         * What a field changes with its focus and its error, as `labelStateColor`, over the value
         * of its variant.
         */
        private fun renderStates(builds: List<VariantBuild>): String = buildString {
            if (builds.any { it.usesFieldMessage }) {
                imports += PenpotFieldMessage.HeightImports
                appendLine(
                    "    val ${PenpotFieldMessage.Height}: MutableIntState = " +
                        "remember { mutableIntStateOf(0) }"
                )
            }
            if (builds.any { it.usesFocus }) {
                imports += PenpotFieldStates.FocusImports
                appendLine(
                    "    val ${PenpotFieldStates.IsFocused}: Boolean by " +
                        "${PenpotFieldStates.Source}.collectIsFocusedAsState()"
                )
            }
            builds
                .flatMap { it.stateValues.keys }
                .distinct()
                .forEach { name ->
                    val any: StateValue = builds.firstNotNullOf { it.stateValues[name] }
                    val values: List<StateValue> = builds.map { it.stateValues[name] ?: any }
                    fun of(read: (StateValue) -> String): String = value(values.map(read))
                    val branches: List<String> =
                        listOfNotNull(
                            any.error?.let {
                                "${PenpotFieldStates.Error} != null -> " +
                                    of { it.error ?: it.base }
                            },
                            any.focused?.let {
                                "${PenpotFieldStates.IsFocused} -> ${of { it.focused ?: it.base }}"
                            },
                            "else -> ${of { it.base }}",
                        )
                    val (type: String, function: String) =
                        when (any.kind) {
                            StateValue.Kind.Color -> "Color" to PenpotFieldStates.AnimatedColor
                            StateValue.Kind.Border ->
                                "BorderStroke?" to PenpotFieldStates.AnimatedBorder
                        }
                    appendLine("    val $name: $type =")
                    appendLine("        $function(")
                    appendLine("            when {")
                    branches.forEach { appendLine("                $it") }
                    appendLine("            }")
                    appendLine("        )")
                }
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

        /**
         * Each call of the body is in a function of its own, as the body is so long that the JVM
         * can't have it in one method: 64 KB.
         */
        private var splits: Boolean = false

        /** The body of the composable of [builds]: see [renderBody] and [splits]. */
        private fun body(builds: List<VariantBuild>): String {
            val body: String = renderBody(builds)
            if (body.lines().size <= MaxBodyLines) return body
            splits = true
            return renderBody(builds)
        }

        /** The [call] of a branch at [indent], or in a function of its own: see [splits]. */
        private fun StringBuilder.renderBranch(call: Call, indent: String) {
            if (!splits) {
                renderCall(call, indent = indent, isRoot = true, inline = true)
                return
            }
            appendLine("{")
            renderSplit(call, "$indent    ")
            appendLine("$indent}")
        }

        private fun StringBuilder.renderSplit(call: Call, indent: String) {
            appendLine("$indent@Composable")
            appendLine("${indent}fun $SplitFunction() {")
            renderCall(call, indent = "$indent    ", isRoot = true)
            appendLine("$indent}")
            appendLine("$indent$SplitFunction()")
        }

        /**
         * The code of the [builds] of the variants whose code is written, at [indent]: one call if
         * they can share it, else a `when` of the variant, with one call for the ones that share
         * it; with a [sealed] property, a `when` of its value first, as `is
         * CalendarDayPurpose.Status -> with(purpose) { … }`.
         */
        private fun renderBody(builds: List<VariantBuild>, indent: String = "    "): String {
            val plan: SealedProperty? = sealed
            if (plan != null && scope == null) {
                return sealedWhen(plan, indent) { sealedValue, inner ->
                    renderBody(sealedValue.indices.map(builds::get), inner)
                }
            }
            val groups: MutableList<MutableList<Pair<PenpotVariant, Call>>> = mutableListOf()
            builds.forEach { build ->
                val root: Call = requireNotNull(build.root)
                val group: MutableList<Pair<PenpotVariant, Call>> =
                    groups.firstOrNull { (first) -> first.second.sameShape(root) }
                        ?: mutableListOf<Pair<PenpotVariant, Call>>().also(groups::add)
                group += build.variant to root
            }
            return buildString {
                val shared: List<Call>? = groups.singleOrNull()?.map { it.second }
                if (shared != null) {
                    if (splits) renderSplit(merge(shared), indent)
                    else renderCall(merge(shared), indent = indent, isRoot = true)
                } else {
                    appendLine("$indent${whenHeader()} {")
                    groups.forEachIndexed { index, group ->
                        val variants: List<PenpotVariant> = group.map { it.first }
                        val calls: List<Call> = group.map { it.second }
                        append("$indent    ${branch(variants, index == groups.lastIndex)} -> ")
                        renderBranch(
                            calls.singleOrNull() ?: inGroup(variants) { merge(calls) },
                            indent = "$indent    ",
                        )
                    }
                    appendLine("$indent}")
                }
            }
        }

        /**
         * A `when` of the value of the sealed property [plan], at [indent], with the code that
         * [write] writes for the variants of each value inside it, where its class is the receiver
         * and the code only tells its variants apart.
         */
        private fun sealedWhen(
            plan: SealedProperty,
            indent: String,
            write: (SealedValue, String) -> String,
        ): String = buildString {
            val property: String = parameterName(plan.property)
            appendLine("${indent}when ($property) {")
            plan.values.forEach { sealedValue ->
                val head: String =
                    if (sealedValue.isObject) "${sealedValue.type} -> {"
                    else "is ${sealedValue.type} -> with($property) {"
                appendLine("$indent    $head")
                append(inScope(sealedValue) { write(sealedValue, "$indent        ") })
                appendLine("$indent    }")
            }
            appendLine("$indent}")
        }

        private fun whenHeader(): String =
            if (scopeProperties.size == 1) "when (${parameterName(scopeProperties.single())})"
            else "when"

        /** The branch of the [variants] that share a call. */
        private fun branch(variants: List<PenpotVariant>, isLast: Boolean): String {
            val branches: List<String> = variants.map { branch(it, isLast = false) }
            return when {
                variants.size == 1 -> branch(variants.single(), isLast)
                scopeProperties.size == 1 -> branches.joinToString()
                isLast -> "else"
                else -> branches.joinToString(" || ") { "($it)" }
            }
        }

        private fun branch(variant: PenpotVariant, isLast: Boolean): String {
            val properties: List<String> = scopeProperties
            return if (properties.size == 1) {
                val property: String = properties.single()
                "${enumOf(property)}.${entryName(variant.properties.getValue(property))}"
            } else if (isLast) {
                "else"
            } else if (scope == null && group == null) {
                variant.properties.entries.joinToString(" && ") { (property, value) ->
                    "${parameterName(property)} == ${enumName(property)}.${entryName(value)}"
                }
            } else {
                properties.joinToString(" && ") { property ->
                    val value: String = variant.properties.getValue(property)
                    "${parameterName(property)} == ${enumOf(property)}.${entryName(value)}"
                }
            }
        }

        /**
         * One value per variant whose code is written, as a `when` if they differ; with a [sealed]
         * property, a `when` of its value first.
         */
        private fun value(values: List<String>): String {
            if (values.distinct().size == 1) return values.first()
            // A lambda without parameters is the block of the branch without parentheses
            if (values.any(LambdaWithoutParameters::containsMatchIn)) {
                return value(values.map { "($it)" })
            }
            val plan: SealedProperty? = sealed
            if (plan != null && scope == null) {
                val property: String = parameterName(plan.property)
                val branches: String =
                    plan.values.joinToString("; ") { sealedValue ->
                        val inner: String =
                            inScope(sealedValue) {
                                value(sealedValue.indices.map(values::get))
                            }
                        if (sealedValue.isObject) "${sealedValue.type} -> $inner"
                        else "is ${sealedValue.type} -> with($property) { $inner }"
                    }
                return "when ($property) { $branches }"
            }
            if (scope != null) scopeVaries = true
            val variants: List<PenpotVariant> = scopeVariants
            return if (scopeProperties.size == 1) {
                val entries: List<Pair<String, List<Int>>> =
                    variants.indices.groupBy { values[it] }.toList()
                val branches: String =
                    entries.withIndex().joinToString("; ") { (index, entry) ->
                        val (value: String, indexes: List<Int>) = entry
                        // The variants of a group aren't all the values of the property
                        val isElse: Boolean = group != null && index == entries.lastIndex
                        val names: String =
                            if (isElse) "else"
                            else indexes.joinToString { branch(variants[it], isLast = false) }
                        "$names -> $value"
                    }
                "${whenHeader()} { $branches }"
            } else if (variants.size > MostListedVariants) {
                nestedValue(variants.indices.toList(), variants, values)
            } else {
                val branches: String =
                    variants.indices.joinToString("; ") { index ->
                        "${branch(variants[index], index == variants.lastIndex)} -> ${values[index]}"
                    }
                "when { $branches }"
            }
        }

        /**
         * The value of the variants at [indexes], as a `when` of the property that tells them apart
         * best, with another one inside for the values of it that aren't enough: a component with
         * many variants would be too long with a line for each one.
         */
        private fun nestedValue(
            indexes: List<Int>,
            variants: List<PenpotVariant>,
            values: List<String>,
        ): String {
            if (indexes.distinctBy(values::get).size == 1) return values[indexes.first()]
            fun parts(property: String): Map<String, List<Int>> = indexes.groupBy {
                variants[it].properties.getValue(property)
            }
            val property: String =
                scopeProperties
                    .filter { parts(it).size > 1 }
                    .minBy { name -> parts(name).values.sumOf { it.distinctBy(values::get).size } }
            val branches: List<Pair<List<String>, String>> =
                parts(property)
                    .map { (value, part) -> value to nestedValue(part, variants, values) }
                    .groupBy({ it.second }, { "${enumOf(property)}.${entryName(it.first)}" })
                    .map { (value, names) -> names to value }
            if (branches.size == 1) return branches.single().second
            val code: String =
                branches.withIndex().joinToString("; ") { (index, branch) ->
                    val (names: List<String>, value: String) = branch
                    "${if (index == branches.lastIndex) "else" else names.joinToString()} -> $value"
                }
            return "when (${parameterName(property)}) { $code }"
        }

        /**
         * The default of a slot marked with `()`, declared at [indent]: a lambda with the design's
         * content of each variant, one call if they can share it, else a `when` of the variant,
         * empty in the variants without the layer.
         */
        private fun slotDefault(calls: List<Call?>, indent: String = "    "): String =
            "{\n${slotBody(calls, "$indent    ")}$indent}"

        /** The statements of [slotDefault] at [indent]. */
        private fun slotBody(calls: List<Call?>, indent: String): String = buildString {
            val present: List<Call> = calls.filterNotNull()
            val plan: SealedProperty? = sealed
            when {
                present.size == calls.size && present.all { it.sameShape(present.first()) } ->
                    renderCall(merge(present), indent = indent)
                plan != null && scope == null ->
                    append(
                        sealedWhen(plan, indent) { sealedValue, inner ->
                            slotBody(sealedValue.indices.map(calls::get), inner)
                        }
                    )
                // None of the variants of a value of the sealed property has the layer
                present.isEmpty() -> Unit
                else -> {
                    if (scope != null) scopeVaries = true
                    val variants: List<PenpotVariant> = scopeVariants
                    appendLine("$indent${whenHeader()} {")
                    calls.forEachIndexed { index, call ->
                        val isLast: Boolean = index == calls.lastIndex
                        append("$indent    ${branch(variants[index], isLast)} -> ")
                        if (call == null) appendLine("{}")
                        else renderCall(call, indent = "$indent    ", inline = true)
                    }
                    appendLine("$indent}")
                }
            }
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

        private fun Call.inline(): String =
            if (!isBlock) "$function(${arguments.joinToString { it.inline() }})"
            else
                buildString {
                    appendLine()
                    appendLine("    $function(")
                    arguments.forEach { appendLine("        ${it.inline()},") }
                    appendLine("    )")
                }

        /** How the screens call the composable: its parameters, as [file] declares them. */
        private fun api(
            params: List<Param>,
            members: Map<SealedValue, List<Param>>,
            builds: List<VariantBuild>,
        ): PenpotComponentApi {
            val lists: List<String> = params.mapNotNull { it.list }.distinct()
            val typeParameters: Map<String, String> =
                lists.withIndex().associate { (index, list) ->
                    list to if (lists.size == 1) "T" else "T${index + 1}"
                }
            fun parameter(param: Param): PenpotComponentParameter =
                PenpotComponentParameter(
                    name = param.name.removeSurrounding("`"),
                    type =
                        param.list?.let {
                            param.type.replace(TypeParameter, typeParameters.getValue(it))
                        } ?: param.type,
                    kind = PenpotComponentParameter.Kind.valueOf(param.kind.name),
                    doc = param.doc,
                    hasDefault = param.default != null,
                    default = param.default,
                    // The ones of the drawings too, which the components import apart
                    imports =
                        typeImports(param.type).toSet() +
                            DrawingTypeImports.filterKeys { name ->
                                    Regex("\\b$name\\b").containsMatchIn(param.type)
                                }
                                .values,
                )
            fun variant(property: String, enum: String, variants: List<PenpotVariant>) =
                PenpotComponentVariant(
                    enum = enum,
                    entries =
                        variants
                            .mapNotNull { it.properties[property] }
                            .distinct()
                            .associateWith(::entryName),
                )
            val plan: SealedProperty? = sealed
            val nested: Set<String> = plan?.values?.flatMap { it.nested }?.toSet().orEmpty()
            return PenpotComponentApi(
                penpotName = component.name,
                function = functionName,
                marks = component.marks,
                lines =
                    component.variants
                        .flatMap { texts(it.root) }
                        .mapNotNull { text -> text.maxLines?.let { text.name.trim() to it } }
                        .groupBy({ it.first }, { it.second })
                        .mapValues { (_, lines) -> lines.max() },
                accessibleNames = PenpotAccessibleNames.of(component.variants.map { it.root }),
                typeParameters = typeParameters.values.toList(),
                parameters = params.map(::parameter),
                iconFunction = iconFunction,
                isClicked = isClicked(component),
                clickLooks =
                    component.variants.associate { it.properties to clickLook(component, it) },
                unclicked =
                    if (isClicked(component))
                        component.variants
                            .filter { it.marks.clickable == null }
                            .map { it.properties }
                            .toSet()
                    else emptySet(),
                toggle = toggle(),
                states = drawnStates.api(),
                hasClicks = hasClicks(component),
                fillsWidth = fillsWidth(component),
                itemIcons =
                    builds
                        .flatMap { it.itemCopies.entries }
                        .groupBy({ it.key.removeSurrounding("`") }, { it.value })
                        .mapValues { (_, copies) ->
                            copies
                                .flatten()
                                .filter { it.isIcon }
                                // An item that is an icon itself is the layer ""
                                .groupBy { it.layer.orEmpty() }
                                .mapValues { (_, same) -> same.first().values }
                        },
                itemCopies =
                    builds
                        .flatMap { it.itemCopies.entries }
                        .groupBy({ it.key.removeSurrounding("`") }, { it.value })
                        .mapValues { (_, copies) ->
                            copies
                                .flatten()
                                .filter { !it.isIcon && it.layer == null }
                                .groupBy { it.component }
                                .mapValues { (_, same) -> sameItemValues(same) }
                                .filterValues { it.isNotEmpty() }
                        }
                        .filterValues { it.isNotEmpty() },
                unspecified =
                    builds
                        .filter { it.unspecified.isNotEmpty() }
                        .associate { it.variant.properties to it.unspecified },
                variants =
                    propertyNames
                        .filter { it != plan?.property && it !in nested }
                        .associateWith { variant(it, enumName(it), component.variants) },
                sealed =
                    plan
                        ?.let {
                            mapOf(
                                it.property to
                                    PenpotComponentSealed(
                                        type = it.type,
                                        values =
                                            it.values.associate { sealedValue ->
                                                sealedValue.value to
                                                    PenpotComponentSealedValue(
                                                        type = sealedValue.type,
                                                        parameters =
                                                            members
                                                                .getValue(sealedValue)
                                                                .map(::parameter),
                                                        variants =
                                                            sealedValue.nested.associateWith {
                                                                property ->
                                                                variant(
                                                                    property,
                                                                    sealedValue.enums.getValue(
                                                                        property
                                                                    ),
                                                                    sealedValue.variants,
                                                                )
                                                            },
                                                    )
                                            },
                                    )
                            )
                        }
                        .orEmpty(),
            )
        }

        private fun file(
            params: List<Param>,
            members: Map<SealedValue, List<Param>>,
            body: String,
            official: PenpotMaterial3Call?,
        ): String {
            official?.let { imports += it.imports }
            imports += Imports.Composable
            imports += Imports.Modifier
            (params + members.values.flatten()).forEach { param ->
                imports += typeImports(param.type)
            }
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
                append(variantTypes(members))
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
                            if (param.isLayerStyle) !official.uses(param)
                            else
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
                                if (param.isLayerStyle) official.uses(param)
                                else param.name !in styles || param.name in official.styles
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

        /**
         * The enum of each variant property, and the sealed interface of the [sealed] one, with the
         * [members] of the class of each value and the enums of its nested properties.
         */
        private fun variantTypes(members: Map<SealedValue, List<Param>>): String = buildString {
            fun enum(name: String, doc: String, values: List<String>) {
                appendLine("/** $doc */")
                appendLine("public enum class $name {")
                values.forEach { appendLine("    ${entryName(it)},") }
                appendLine("}")
                appendLine()
            }
            val plan: SealedProperty? = sealed
            val written: MutableSet<String> = mutableSetOf()
            propertyNames.forEach { property ->
                val holders: List<SealedValue> =
                    plan?.values?.filter { property in it.nested }.orEmpty()
                when {
                    plan != null && property == plan.property -> sealedInterface(plan, members)
                    holders.isNotEmpty() ->
                        holders
                            .groupBy { it.enums.getValue(property) }
                            .filterKeys { it !in written }
                            .forEach { (name, values) ->
                                written += name
                                val classes: String =
                                    values.joinToString(" and ") { "[${it.type}]" }
                                enum(
                                    name = name,
                                    doc =
                                        "The `$property` variants of $classes, as Penpot names them.",
                                    values =
                                        values
                                            .flatMap { it.variants }
                                            .mapNotNull { it.properties[property] }
                                            .distinct(),
                                )
                            }
                    else ->
                        enum(
                            name = enumName(property),
                            doc =
                                "The `$property` variants of [$functionName], as Penpot names them.",
                            values =
                                component.variants
                                    .mapNotNull { it.properties[property] }
                                    .distinct(),
                        )
                }
            }
        }

        /** The sealed interface of [plan], with a class for each value that holds its [members]. */
        private fun StringBuilder.sealedInterface(
            plan: SealedProperty,
            members: Map<SealedValue, List<Param>>,
        ) {
            appendLine("/**")
            appendLine(
                " * The `${plan.property}` variants of [$functionName], as Penpot names them, each " +
                    "one with what only its variants have."
            )
            appendLine(" */")
            appendLine("public sealed interface ${plan.type} {")
            plan.values.forEach { sealedValue ->
                val fields: List<Param> = members.getValue(sealedValue)
                val name: String = entryName(sealedValue.value)
                val doc = "The `${plan.property}=${sealedValue.value}` variants."
                appendLine()
                if (fields.isEmpty()) {
                    appendLine("    /** $doc */")
                    appendLine("    public data object $name : ${plan.type}")
                    return@forEach
                }
                appendLine("    /**")
                appendLine("     * $doc")
                appendLine("     *")
                fields.forEach {
                    appendLine("     * @property ${it.name.removeSurrounding("`")} ${it.doc}")
                }
                appendLine("     */")
                appendLine("    public data class $name(")
                fields.forEach { field ->
                    val default: String = field.default?.let { " = $it" }.orEmpty()
                    appendLine("        public val ${field.name}: ${field.type}$default,")
                }
                appendLine("    ) : ${plan.type}")
            }
            appendLine("}")
            appendLine()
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
            val problems: MutableList<Problem> = mutableListOf()

            /** The layers of the variant down to the one that is drawing, by name. */
            private val layerNames: MutableList<String> = mutableListOf()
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

            /** The space around the clicked layers whose neighbors are near. */
            private val clickSpaces: MutableMap<PenpotShape, Call> = java.util.IdentityHashMap()

            /**
             * Finds the space of the clicked layers of a flex [board], up to their neighbors and to
             * the edges of a board with a background.
             */
            private fun markClickSpaces(board: PenpotShape) {
                if (board.layout != "flex") return
                fun distance(
                    key: String,
                    value: Double?,
                    shape: PenpotShape = board,
                ): PenpotClickEffects.Distance =
                    PenpotClickEffects.Distance(value ?: 0.0) {
                        if (!shape.isSet(key, value ?: 0.0)) null
                        else tokenReference(shape, shape.tokens[key], TokenKind.Dp, key)
                    }
                fun margin(shape: PenpotShape): List<PenpotClickEffects.Distance> = MarginKeys.map {
                    distance(it, shape.margin[it], shape)
                }
                val isVertical: Boolean = board.flexDirection.startsWith("column")
                val (gapKey: String, linesKey: String) =
                    if (isVertical) "rowGap" to "columnGap" else "columnGap" to "rowGap"
                val flow: List<PenpotShape> = board.children.filterNot { it.isAbsolute }
                // What is left between the layers isn't known, unless one of them takes it all
                val isFilled: Boolean = flow.any {
                    (if (isVertical) it.verticalSizing else it.horizontalSizing) == "fill"
                }
                val gap: PenpotClickEffects.Distance? =
                    distance(gapKey, board.gap[gapKey]).takeIf {
                        it.value > 0.0 || isFilled || !board.justifyContent.startsWith("space-")
                    }
                flow.forEachIndexed { index, layer ->
                    val main: PenpotComponent? = componentsByName[layer.component]
                    val kind: PenpotClickEffects.Kind =
                        when {
                            layer === visibilityLayer -> PenpotClickEffects.Kind.Circle
                            main != null ->
                                if (isClicked(main)) clickLook(main, variantOf(layer, main)).kind
                                else null
                            layer.clicked != null -> clickLook(counterparts(layer)).kind
                            else -> null
                        } ?: return@forEachIndexed
                    fun neighbor(at: Int, side: Int): PenpotClickEffects.Neighbor? =
                        flow.getOrNull(at)?.let {
                            PenpotClickEffects.Neighbor(hasClicks(it), margin(it)[side])
                        }
                    val spaces: List<Pair<String, String>> =
                        PenpotClickEffects.spaces(
                            PenpotClickEffects.Clicked(kind, layer.width, layer.height),
                            PenpotClickEffects.Place(
                                isVertical = isVertical,
                                before = neighbor(index - 1, if (isVertical) 2 else 1),
                                after = neighbor(index + 1, if (isVertical) 0 else 3),
                                gap = gap,
                                lines =
                                    distance(linesKey, board.gap[linesKey]).takeIf {
                                        board.wrap == "wrap"
                                    },
                                padding =
                                    PaddingKeys.map { distance(it, board.padding[it]) }
                                        .takeIf {
                                            board.fills.isNotEmpty() || board.strokes.isNotEmpty()
                                        },
                                margin = margin(layer),
                            ),
                        )
                    if (spaces.isEmpty()) return@forEachIndexed
                    if (spaces.any { it.second == "0.dp" }) imports += Imports.Dp
                    clickSpaces[layer] =
                        Call(
                            PenpotClickEffects.space(themePrefix),
                            spaces.map { (side, code) -> Arg(side, code) },
                        )
                }
            }

            /** The design's content of each slot marked with `()` in this variant, by parameter. */
            val slotDefaults: MutableMap<String, Call> = mutableMapOf()

            /** The colors that each slot takes and this variant doesn't give: see [slotColors]. */
            val unspecified: MutableMap<String, Set<String>> = mutableMapOf()

            /** The copies that the items of each list draw, by the parameter of the item. */
            val itemCopies: MutableMap<String, List<ItemCopy>> = mutableMapOf()

            /** The layers marked as slots, as `value()`, whose size is the caller's. */
            private val slotLayers: MutableSet<PenpotShape> = mutableSetOf()

            /** The layers that a copy hides whose parameter is null without them. */
            private val nullableLayers: MutableSet<PenpotShape> = mutableSetOf()

            /** When a layer that a copy hides is drawn, as `icon != null`. */
            private val conditions: MutableMap<PenpotShape, String> = mutableMapOf()

            private val paramLayers: MutableMap<String, String> = mutableMapOf()

            /**
             * The parameter of each picture that a blurred copy draws again: see [blurredCopies].
             */
            private val pictureParams: MutableMap<PenpotShape, String> = mutableMapOf()

            /** The pictures that the glow behind them draws again: see [pictureGlow]. */
            private val glowPictures: MutableSet<PenpotShape> = mutableSetOf()

            /**
             * The pictures that are a blurred copy of another one of this variant, as the glow
             * behind a photo, by that picture: the same image, one blurred, or inside a blurred
             * board, and the other one not. Both are always the same picture, so they share its
             * parameter. With two pictures of the same image, which one it copies isn't known, so
             * each one keeps its own.
             */
            private val blurredCopies: Map<PenpotShape, PenpotShape> by lazy {
                val pictures: MutableList<Pair<PenpotShape, Boolean>> = mutableListOf()
                fun collect(shape: PenpotShape, isInBlur: Boolean) {
                    val isBlurred: Boolean = isInBlur || shape.blur?.type == LayerBlur
                    if (isPicture(shape) && shape.componentKind != PenpotComponentKind.Icon) {
                        pictures += shape to isBlurred
                    }
                    if (shape.component == null) {
                        shape.children.forEach { collect(it, isBlurred) }
                    }
                }
                collect(variant.root, isInBlur = false)
                val (blurred, sharp) = pictures.partition { it.second }
                blurred
                    .mapNotNull { (copy) ->
                        sharp
                            .map { it.first }
                            .filter { it.hasPictureOf(copy) }
                            .distinctBy { it.name }
                            .singleOrNull()
                            ?.let { copy to it }
                    }
                    .toMap()
            }

            private fun PenpotShape.hasPictureOf(other: PenpotShape): Boolean {
                if (component != null || other.component != null)
                    return component == other.component
                val image: JsonElement? = fills.firstNotNullOfOrNull { it["image"] }
                return image != null && image == other.fills.firstNotNullOfOrNull { it["image"] }
            }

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

            /** The layers of a calendar, whose days its dates give. */
            val calendarLayers: PenpotCalendarLayers? =
                marks.calendar?.let { view ->
                    (PenpotCalendarLayers.of(view, variant.root)
                            as? PenpotCalendarLayers.Result.Found)
                        ?.layers
                }

            /** The sizes and the gaps of the days of a calendar. */
            var calendarStyle: PenpotCalendarStyle? = null

            /** The folder of the colors that change with the month of a calendar. */
            var monthColors: String? = null
                private set

            /** The names of the days of the week of a calendar, each one in its column. */
            private fun calendarWeekdays(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                imports += Imports.BasicText
                val weekday: String = PenpotCalendarParameter.Weekday
                fun label(text: PenpotShape): Call? {
                    val textStyle: TextStyleCall = textStyle(text) ?: return null
                    return Call(
                        function = "BasicText",
                        arguments =
                            listOf(
                                Arg("text", "$weekday(dayOfWeek)"),
                                Arg("style", call = textStyle.call),
                            ) + lineArguments(text, Parent.Row, shape),
                        modifiers = listOf(baseline(text)),
                    )
                }
                val marks: List<PenpotShape> = shape.children.filter { it.type != "text" }
                if (marks.isNotEmpty()) {
                    return markedWeekdays(shape, marks, parent, parentShape, ::label)
                }
                val label: Call = label(shape.children.first()) ?: return null
                imports += listOf(Imports.Row, Imports.Box, Imports.Alignment)
                return Call(
                    function = "Row",
                    modifiers = placement(shape, parent, parentShape),
                    children =
                        listOf(
                            Call(
                                function = "daysOfWeek(firstDayOfWeek).forEach",
                                lambda = listOf("dayOfWeek"),
                                children =
                                    listOf(
                                        Call(
                                            function = "Box",
                                            arguments =
                                                listOf(Arg("contentAlignment", "Alignment.Center")),
                                            modifiers =
                                                listOf(Call("weight", listOf(Arg(null, "1f")))),
                                            children = listOf(label),
                                        )
                                    ),
                            )
                        ),
                )
            }

            /**
             * The names of the days of the week, with the ones of the weekend in [marks], a board
             * with both or one for each, whose background is behind both. The two halves of the
             * design are only one here, so their stroke, which hides their joint, isn't drawn: it
             * has the color of their fill.
             */
            private fun markedWeekdays(
                shape: PenpotShape,
                marks: List<PenpotShape>,
                parent: Parent,
                parentShape: PenpotShape?,
                label: (PenpotShape) -> Call?,
            ): Call? {
                val mark: PenpotShape = marks.first()
                val fills: List<String?> = marks.map { it.tokens["fill"] }.distinct()
                if (marks.sumOf { it.children.size } != Weekend.size || fills.size > 1) {
                    problem(
                        PenpotComponentRule.Layers,
                        "${shape.what()} has ${marks.sumOf { it.children.size }} days of the week " +
                            "in boards: only the 2 days of the weekend have one, or one each " +
                            "with the same fill, and the other 5 are out of it",
                    )
                    return null
                }
                if (
                    marks.any {
                        it.strokes.isNotEmpty() && it.tokens["strokeColor"] != fills.single()
                    }
                ) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${mark.what()} has a stroke of another color than its fill, which the " +
                            "days of the week don't draw: remove it, or give it the color of the fill",
                    )
                    return null
                }
                if (marks.any { it.strokes.isNotEmpty() }) weekendStrokes += component.name
                val hasHeight: Boolean = mark.verticalSizing == "fix"
                val height: String =
                    if (!hasHeight) "null"
                    else {
                        val token: String? = mark.tokens["height"]
                        tokenReference(mark, token, TokenKind.Dp, "height") {
                            "${mark.prefix()}height ${mark.height.format()} is fixed: make it hug " +
                                "or apply a sizing token to its height"
                        } ?: return null
                    }
                val plain: PenpotShape = shape.children.first { it.type == "text" }
                val days: String = Weekend.joinToString()
                val fill: Call =
                    background(mark, shapeExpression = null)
                        ?: run {
                            problem(
                                PenpotComponentRule.Layers,
                                "${mark.what()} has no fill, which is what marks its days: add one, or " +
                                    "take its texts out of it",
                            )
                            return null
                        }
                imports += "androidx.compose.foundation.layout.PaddingValues"
                // Of two halves, the corners of the start of the first one are the ones of both
                val corners: String =
                    (if (marks.size == 1) designShape(mark)
                    else if (!mark.isSet("r1", mark.radius["r1"] ?: 0.0)) null
                    else
                        tokenReference(mark, mark.tokens["r1"], TokenKind.Dp, "r1")?.let {
                            imports += Imports.RoundedCornerShape
                            "RoundedCornerShape($it)"
                        })
                        ?: "RoundedCornerShape(0.dp)"
                            .also { imports += listOf(Imports.RoundedCornerShape, Imports.Dp) }
                val markedLabel: Call = label(mark.children.first()) ?: return null
                val content: List<Call> =
                    listOf(
                        Call("if (dayOfWeek in weekend)", children = listOf(markedLabel)),
                        Call("else", children = listOf(label(plain) ?: return null)),
                    )
                return Call(
                    function = "${calendarPrefix}CalendarWeekdays",
                    arguments =
                        listOf(
                            Arg("firstDayOfWeek", "firstDayOfWeek"),
                            Arg("weekend", "setOf($days)"),
                            Arg("color", fill.arguments.first().value),
                            Arg("shape", corners),
                            Arg(
                                "contentPadding",
                                paddingValues(mark, mark.padding, PaddingKeys, what = "padding"),
                            ),
                            Arg("height", height),
                        ),
                    modifiers =
                        placement(shape, parent, parentShape) +
                            listOfNotNull(
                                padding(shape, shape.padding, PaddingKeys, what = "padding")
                            ),
                    lambda = listOf("weekend", "dayOfWeek"),
                    children = content,
                )
            }

            /**
             * The place of the days, or of the months, of a calendar, whose code its card takes.
             */
            private fun calendarContent(
                layers: PenpotCalendarLayers,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                val view: PenpotCalendarView = marks.calendar ?: return null
                val isMonths: Boolean = view == PenpotCalendarView.Months
                val mark: String = PenpotMarks.mark(PenpotMarks.Calendar, view.value)
                fun gap(shape: PenpotShape, key: String): String? {
                    val value: Double = shape.gap[key] ?: 0.0
                    if (!shape.isSet(key, value)) return null
                    return tokenReference(shape, shape.tokens[key], TokenKind.Dp, key) {
                        "${shape.prefix()}the gap ${value.format()} has no token: " +
                            hints.apply(PenpotTokenHints.Kind.Spacing, value)
                    }
                }
                val content: PenpotShape = layers.content
                val row: PenpotShape = layers.rows.first()
                if (!isMonths) {
                    layers.rows
                        .filter { it.isSet("columnGap", it.gap["columnGap"] ?: 0.0) }
                        .forEach {
                            problem(
                                PenpotComponentRule.Layout,
                                "${it.what()} is a week of `$mark`, whose 7 days have equal " +
                                    "columns: remove its gap, and spread its days",
                            )
                        }
                }
                val item: PenpotShape = layers.items.first()
                val main: PenpotShape? =
                    componentsByName[layers.component]?.variants?.firstOrNull()?.root
                val width: String? = item.tokens["width"] ?: main?.tokens?.get("width")
                val height: String? = item.tokens["height"] ?: main?.tokens?.get("height")
                val isFixed: Boolean = item.horizontalSizing == "fix"
                val minWidth: String? =
                    item.tokens["layoutItemMinW"] ?: main?.tokens?.get("layoutItemMinW")
                if (isMonths && minWidth == null) {
                    problem(
                        PenpotComponentRule.Sizes,
                        "it is `$mark`, but a month has no minimum width, which says how many " +
                            "fit in a row: apply a sizing token to the minimum width of the main " +
                            "of `${layers.component}`",
                    )
                }
                fun size(name: String?): String? = name?.let {
                    tokenReference(item, it, TokenKind.Dp, "width")
                }
                val hasYears: Boolean = !isMonths && variant.root.tokens["layoutItemMinW"] != null
                val scaled: PenpotShape? = drawnStates.scaled
                if (hasYears && scaled != null && scaled.tokens["layoutItemMinW"] == null) {
                    problem(
                        PenpotComponentRule.Sizes,
                        "its smaller drawing has no minimum width, which says how narrow a month " +
                            "of a year can be: apply a sizing token to it",
                    )
                }
                calendarStyle =
                    PenpotCalendarStyle(
                        rowGap = gap(if (layers.rows.size > 1) content else row, "rowGap"),
                        columnGap = if (isMonths) gap(row, "columnGap") else null,
                        itemWidth = if (isFixed) size(width) else null,
                        itemRatio =
                            when {
                                // As high as wide, with any width
                                width != null && width == height -> "1f"
                                item.proportionLock && item.height > 0.0 && height == null ->
                                    "${item.width.format()}f / ${item.height.format()}f"
                                else -> null
                            },
                        itemMinWidth = size(minWidth.takeIf { isMonths }),
                        minWidth = size(variant.root.tokens["layoutItemMinW"]),
                        scaledWidth = size(drawnStates.scaled?.tokens?.get("layoutItemMinW")),
                        columns =
                            if (layers.rows.size > 1) row.children.size
                            else PenpotCalendarLayers.MonthsOfYear,
                    )
                val modifiers: List<Call> =
                    placement(content, parent, parentShape) +
                        decoration(content, shapeOf(content)) +
                        listOfNotNull(
                            padding(content, content.padding, PaddingKeys, what = "padding")
                        )
                imports += Imports.Box
                return Call(
                    function = "Box",
                    modifiers = modifiers,
                    children = listOf(Call(PenpotCalendarCode.Content)),
                )
            }

            private fun styleDefault(name: String, value: () -> String) {
                if (name !in styleDefaults) styleDefaults[name] = value()
            }

            fun build() {
                checkTextField()
                if (errorState != null) {
                    behavior(
                        variant.root,
                        name = PenpotFieldStates.Error,
                        type = "String?",
                        default = "null",
                        doc =
                            "the message of the error that `${marks.error}` shows, or null without " +
                                "one. The field is drawn with an error until it is null: when to " +
                                "check its text is of its caller.",
                    )
                }
                root = node(variant.root, Parent.Root, parentShape = null)
                if (marks.shadowFromImage) root = root?.let(::shadowsFromImage)
            }

            /**
             * The photo whose color its drop shadows and gradients take, with `@shadow-from-image`.
             */
            var imagePhoto: Param? = null

            /** Its drop shadows or gradients take the color of [imagePhoto]. */
            var usesImageColor: Boolean = false

            /** Its keys move the focus, with the `FocusManager` of the composition. */
            var usesFocusManager: Boolean = false

            /** The drawings of this variant of a field with the focus and with an error. */
            private val index: Int = component.variants.indexOf(variant)
            private val focusedState: PenpotDrawnStates.State? =
                if (hasFieldCopy) null else drawnStates.focused.getOrNull(index)
            private val errorState: PenpotDrawnStates.State? =
                if (hasFieldCopy) null else drawnStates.error.getOrNull(index)

            /** What changes with those states, by the name that the code gives it. */
            val stateValues: MutableMap<String, StateValue> = mutableMapOf()

            /** What is over the copy of its field needs the height of its message. */
            var usesFieldMessage: Boolean = false
                private set

            /** Something is drawn while the field has the focus. */
            val usesFocus: Boolean
                get() = focusedState != null

            /** The names of the boards from the root to [shape], and its own one. */
            private fun pathOf(
                shape: PenpotShape,
                from: PenpotShape = variant.root,
            ): List<String>? {
                if (shape === from) return emptyList()
                return from.children.firstNotNullOfOrNull { child ->
                    pathOf(shape, child)?.let { listOf(child.name) + it }
                }
            }

            /**
             * The name of the value of [shape] that changes with the states of a field, over
             * [base], or null if [read] gives them the same one: [read] is what they change, and
             * [write] its code.
             */
            private fun <T> stateValue(
                shape: PenpotShape,
                kind: StateValue.Kind,
                read: (PenpotShape) -> T,
                write: (PenpotShape) -> String?,
                base: () -> String?,
            ): String? {
                if (focusedState == null && errorState == null) return null
                val path: List<String> = pathOf(shape) ?: return null
                fun changed(state: PenpotDrawnStates.State?): String? {
                    val (default: PenpotShape, drawn: PenpotShape) =
                        state?.layers(path) ?: return null
                    return if (read(default) == read(drawn)) null else write(drawn)
                }
                val focused: String? = changed(focusedState)
                val error: String? = changed(errorState)
                if (focused == null && error == null) return null
                val layer: String = if (shape === variant.root) "" else shape.name
                val name: String = "$layer state ${kind.name}".trim().toCamelName()
                val value = StateValue(kind, base() ?: return null, focused, error)
                stateValues[name] = value
                when (kind) {
                    StateValue.Kind.Color -> {
                        imports += PenpotFieldStates.ColorImports
                        helpers += PenpotFieldStates.color(stateDuration)
                    }
                    StateValue.Kind.Border -> {
                        imports += PenpotFieldStates.BorderImports
                        helpers += PenpotFieldStates.border(stateDuration)
                    }
                }
                return name
            }

            /**
             * The color of [shape], which is [color] but in the states of a field that change it.
             */
            private fun stateColor(shape: PenpotShape, color: String): String {
                fun token(shape: PenpotShape): String? =
                    if (shape.component != null) shape.colors.singleOrNull()
                    else shape.tokens["fill"]
                return stateValue(
                    shape,
                    StateValue.Kind.Color,
                    read = ::token,
                    write = { tokenReference(it, token(it), TokenKind.Color, "fill") },
                    base = { color },
                ) ?: color
            }

            /**
             * The border of [shape] if it changes with the states of a field, as
             * `fieldStateBorder`, else null.
             */
            private fun stateBorder(shape: PenpotShape): String? {
                fun stroke(shape: PenpotShape): String? =
                    shape.strokes.singleOrNull().let { stroke ->
                        if (stroke == null) "null"
                        else borderStroke(shape, stroke, shape.tokens, shape.strokeWidthToken)
                    }
                return stateValue(
                    shape,
                    StateValue.Kind.Border,
                    read = {
                        listOf(it.strokes.size, it.tokens["strokeColor"], it.strokeWidthToken)
                    },
                    write = { drawn ->
                        if (
                            drawn.strokes.any {
                                it.text("alignment").ifEmpty { "inner" } != "inner"
                            }
                        ) {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}the border of a state of the field isn't inside " +
                                    "of it: align it inside",
                            )
                        }
                        stroke(drawn)
                    },
                    base = {
                        if (shape === variant.root && style.border) {
                            styleDefault("border") { stroke(shape) ?: "null" }
                            "border"
                        } else {
                            // A copy changes the one without focus nor error
                            copyBorder(shape) ?: stroke(shape)
                        }
                    },
                )
            }

            /** [shape] is the text with the message of the error of a field. */
            private fun isErrorText(shape: PenpotShape): Boolean =
                errorState != null && shape.type == "text" && shape.name.trim() == marks.error

            /** The box of its field gives it the focus: see [isFieldArea]. */
            var usesFieldFocus: Boolean = false
                private set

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
                problems += Problem(rule, message, layerNames.toList())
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
                // A copy that keeps the name that Penpot gives it, as `Buttons / close`, is `close`
                val parameter: String =
                    if (name == shape.name) name.substringAfterLast(" / ").toCamelName()
                    else name.toCamelName()
                when {
                    // The name of a root is the one of its component
                    checkLayerName && shape === variant.root -> {
                        problem(
                            PenpotComponentRule.Names,
                            "the root board is a photo, so its parameter has no name: put the " +
                                "photo in a layer inside it, named as its parameter, as `photo`",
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

            /**
             * The `Painter` parameter of the picture [shape], or the one of the picture that it is
             * a blurred copy of: see [blurredCopies].
             */
            private fun painterParam(shape: PenpotShape, doc: (PenpotShape) -> String): String? {
                val picture: PenpotShape = blurredCopies[shape] ?: shape
                // The blurred copy is under its picture, so it comes first
                if (picture !== shape && isOptionalPicture(picture)) nullableLayers += picture
                val painter: String =
                    pictureParams[picture]
                        ?: param(
                            picture,
                            type = "Painter",
                            kind = ParamKind.Value,
                            doc = doc(picture),
                            name = ownName(picture, "image"),
                        )
                        ?: return null
                if (picture in blurredCopies.values || picture in glowPictures) {
                    pictureParams[picture] = painter
                }
                conditions[picture]?.let { conditions[shape] = it }
                return painter
            }

            /** What the parameter of the [picture] is. */
            private fun pictureDoc(picture: PenpotShape): String {
                val board: PenpotShape? = boardOf(picture)?.takeIf { croppingPhoto(it) === picture }
                if (board == null) return "the image of `${picture.name}`."
                val what: String = picture.component?.let { ", a copy of `$it`" }.orEmpty()
                return "the image of `${picture.name}`$what, cropped to `${board.name}`."
            }

            /** A copy of the component hides [picture], or the board that it covers. */
            private fun isOptionalPicture(picture: PenpotShape): Boolean {
                val board: PenpotShape? = boardOf(picture)?.takeIf { croppingPhoto(it) === picture }
                return listOfNotNull(picture, board).any {
                    val name: String = it.name.trim()
                    (it.isHidden || name in hiddenLayers[component.name].orEmpty()) &&
                        optionalLayer(component.name, name) == OptionalLayer.Nullable
                }
            }

            // endregion

            // region nodes

            private fun node(shape: PenpotShape, parent: Parent, parentShape: PenpotShape?): Call? {
                if (shape === variant.root) return drawn(shape, parent, parentShape)
                layerNames += shape.name.trim()
                return drawn(shape, parent, parentShape).also {
                    layerNames.removeAt(layerNames.lastIndex)
                }
            }

            private fun drawn(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                if (isErrorText(shape) && shape.isHidden)
                    return errorText(shape, parent, parentShape)
                if (isOfOtherVariants(shape)) return null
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

            /**
             * [shape] is hidden in this variant, another variant draws it, and no copy changes
             * that, as the photo of a person in the variant without a person: this variant doesn't
             * have it, so it isn't an optional parameter of it, and it stays one that the others
             * need.
             */
            private fun isOfOtherVariants(shape: PenpotShape): Boolean {
                val name: String = shape.name.trim()
                if (!shape.isHidden || !hasOwnParameter(shape)) return false
                val isChanged: Boolean =
                    name in hiddenLayers[component.name].orEmpty() ||
                        copiesByComponent[component.name].orEmpty().any { copy ->
                            copy.layers.any { it.isShown && it.name.trim() == name }
                        }
                if (isChanged) return false
                fun draws(board: PenpotShape): Boolean =
                    board.children.any { child ->
                        !child.isHidden && (child.name.trim() == name || draws(child))
                    }
                return component.variants.any { draws(it.root) }
            }

            /**
             * Makes [shape] optional if a copy of the component hides it, see [hiddenLayers], or if
             * the main hides it, [PenpotShape.isHidden], and only the copies that show it draw it:
             * then it is left out by default, as a null text or a false `show` flag.
             */
            private fun checkOptional(shape: PenpotShape) {
                val name: String = shape.name.trim()
                val isHidden: Boolean = shape.isHidden
                if (!isHidden && name !in hiddenLayers[component.name].orEmpty()) return
                val path: String = layerPath(shape).trim()
                when (val optional: OptionalLayer = optionalLayer(component.name, path)) {
                    OptionalLayer.Nullable -> nullableLayers += shape
                    is OptionalLayer.Flag ->
                        param(
                                shape,
                                type = "Boolean",
                                kind = ParamKind.OptionalLayer,
                                doc =
                                    if (isHidden)
                                        "if `$name` is drawn, hidden in the design by default."
                                    else "if `$name` is drawn, as in the design by default.",
                                name = optional.parameter,
                                default = if (isHidden) "false" else "true",
                            )
                            ?.let { conditions[shape] = it }
                    is OptionalLayer.Required ->
                        // The copy that hides it reports it
                        if (isHidden) {
                            problem(
                                PenpotComponentRule.Layers,
                                "${shape.what()} is hidden in the main, so it is optional, which " +
                                    "it can't be, as ${optional.reason}: show it, or delete it",
                            )
                        }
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
                val isSized: Boolean = modifiers.any {
                    it.function !in PositionFunctions &&
                        it.function != PenpotClickEffects.space(themePrefix)
                }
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
             * The name of the parameter of [shape] itself: its name, with the one of its board if
             * other layers have it too: see [repeatedNames]. A layer marked as a slot, whose name
             * is the slot's, one with the name of a variant property, or of a layer of another
             * [kind] in other variants, also has its kind, as `value text`.
             */
            private fun ownName(shape: PenpotShape, kind: String): String {
                if (shape in slotLayers) return "${slotName(shape)} $kind"
                val name: String = layerPath(shape).replace(PathSeparator, " ")
                val kinds: Set<String> = layerKinds[shape.name.trim()].orEmpty()
                val isProperty: Boolean = propertyNames.any {
                    it.toCamelName() == name.toCamelName()
                }
                val isOther: Boolean = kinds.size > 1 && kind != LayerKinds.first { it in kinds }
                return if (isProperty || isOther) "$name $kind" else name
            }

            /**
             * The name of [shape], as `title`, or with the one of its board, as `header › title`,
             * if other layers have it too: see [repeatedNames].
             */
            private fun layerPath(shape: PenpotShape): String {
                val name: String = shape.name
                if (name.trim() !in repeatedNames) return name
                fun board(of: PenpotShape): PenpotShape? =
                    if (of.children.any { it === shape }) of
                    else of.children.firstNotNullOfOrNull(::board)
                val board: PenpotShape = board(variant.root) ?: return name
                return if (board === variant.root) name
                else "${board.name.trim()}$PathSeparator${name.trim()}"
            }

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
                if (shape in nullableLayers) nullableLayers += photo
                modifiers += click(shape, shapeExpression)
                // The photo covers the board, its corners too
                modifiers += decoration(shape, shapeExpression, shapeExpression, isCovered = true)
                if (photo.component != null && photo.componentKind == PenpotComponentKind.Icon) {
                    return icon(
                        photo,
                        crop = true,
                        modifiers,
                        what = ", cropped to `${shape.name}`",
                    )
                }
                val painter: String = painterParam(photo, ::pictureDoc) ?: return null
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
                calendarLayers?.let { layers ->
                    if (shape === layers.weekdays) {
                        return calendarWeekdays(shape, parent, parentShape)
                    }
                    if (shape === layers.content) {
                        return calendarContent(layers, parent, parentShape)
                    }
                }
                markClickSpaces(shape)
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
                modifiers += intrinsicSizes(shape)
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
                // The click is out of the clip of the board, as its effects can be larger
                modifiers += click(shape, shapeExpression)
                modifiers +=
                    decoration(shape, shapeExpression, clip, isCovered = reachesCorner(shape))
                if (isFieldArea(shape) && component.name in overlaidFields) {
                    modifiers += Call(PenpotFieldMessage.box(themePrefix))
                }
                if (isFieldArea(shape)) {
                    usesFieldFocus = true
                    helpers += FieldArea
                    imports += FieldAreaImports
                    modifiers +=
                        Call(
                            "fieldArea",
                            listOf(Arg("focus", FieldFocus), Arg("enabled", "enabled")),
                        )
                }
                if (!clips && shape.clipsContent && hasOverflow(shape)) {
                    imports += Imports.ClipToBounds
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
                    imports += Imports.Box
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
                if (scrolls(shape))
                    modifiers += listScroll(shape, parent, parentShape) ?: return null
                if (shape === variant.root && style.contentPadding) {
                    imports += Imports.Padding
                    styleDefault("contentPadding") {
                        paddingValues(shape, shape.padding, PaddingKeys, "padding")
                    }
                    modifiers += flowPadding(shape, isRow, "contentPadding")
                } else if (shape.component == null && shape.name in style.paddingLayers) {
                    imports += Imports.Padding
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
                                    imports += Imports.Padding
                                    flowPadding(
                                        shape,
                                        isRow,
                                        paddingValues(shape, shape.padding, PaddingKeys, "padding"),
                                    )
                                }
                        }
                    } else {
                        imports += Imports.Padding
                        val design: String =
                            paddingValues(shape, shape.padding, PaddingKeys, "padding")
                        modifiers += flowPadding(shape, isRow, "$parameter ?: $design")
                    }
                }
                if (isRow && !isList && shape.children.any(::isCollapsed)) {
                    modifiers += Call(PenpotCollapse.row(themePrefix))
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
                // Layers with equal shares are placed by rounded edges, as Penpot does
                val layoutFunction: String =
                    if (isEqualRow(shape, isRow)) equalSharesRow() else function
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
                    val isSized: Boolean =
                        childParent == Parent.Row &&
                            !wraps &&
                            shape.children.none { it.horizontalSizing == "fix" } &&
                            PenpotSizedList(component.name, shape.name.trim()) in screenSizedLists
                    // Its copies share its width between the items, so the list fills it with them
                    val fills: Boolean =
                        parent == Parent.Row && shape.horizontalSizing == PenpotItemSizes.Hug
                    val forEach: Call =
                        if (isSized)
                            sizedItems(
                                list = shape,
                                items = items,
                                item = item,
                                modifiers = itemModifiers,
                                isOptional =
                                    PenpotItemSizes.isHuggedRow(component, shape.name.trim()),
                            ) ?: return null
                        else
                            Call(
                                function = "$items.forEach",
                                children =
                                    listOf(
                                        slotBox(Call(item, listOf(Arg(null, "it"))), itemModifiers)
                                    ),
                            )
                    if (isSized && fills) {
                        val width =
                            "if (${itemModifier(item)} == null) Modifier else Modifier.weight(1f)"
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
                    imports += Imports.BoxWithConstraints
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

            private fun itemModifier(item: String): String = "${item}Modifier"

            /**
             * The [items] of a [list] that is a row, drawn by [item], each one with the modifier
             * that a parameter gives by its index, as its copies have other widths, and with the
             * other [modifiers] of the design, as its height. An [isOptional] one is of a list that
             * hugs its items in a variant, whose copies that give them other widths fill it:
             * without it each variant draws its own widths.
             */
            private fun sizedItems(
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
                        doc =
                            "the modifier of each item of the `${list.name}` list, by its index, " +
                                "as its width: `Modifier.weight(1f)` shares the rest of the row." +
                                if (isOptional) " With it the list fills the width." else "",
                        name = itemModifier(item),
                        checkLayerName = false,
                    ) ?: return null
                val weight: Call? = modifiers.firstOrNull { it.function == "weight" }
                val designed = "Modifier${weight?.let { ".${it.inline()}" }.orEmpty()}"
                paramDefaults[modifier] = if (isOptional) "null" else "{ $designed }"
                val itemModifier: String =
                    if (isOptional) "$modifier?.invoke(this, index) ?: $designed"
                    else "$modifier(index)"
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
             * The [layers] of a [board], and the one that leaves with its space, as the message of
             * an error, or the text of a button marked with `@collapse`: it is in a [flow] of its
             * own with the one next to it, without a gap, as the gap goes with it.
             */
            private fun withoutGap(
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
                    if (isRow) collapsedNeighbor(board, layer.name.trim())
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
                        call.withArguments(PenpotCollapse.text(themePrefix), added)
                    } else {
                        val value: String? =
                            if (condition == null) gap
                            else gap?.let { "if ($condition) $it else 0.dp" }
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
                                    if (drawn.isCondition()) drawn.children.orEmpty()
                                    else listOf(drawn)
                                }
                                .flatMap { it.modifiers }
                                .filter { it.function in places }
                                .distinctBy { it.function },
                        children = pair,
                    )
                val first: Int = minOf(index, next)
                return calls.take(first) + group + calls.drop(first + 2)
            }

            /** A layer that is only drawn if something is true. */
            private fun Call.isCondition(): Boolean = function.startsWith("if (")

            /** The call to [name], this one or one of its modifiers, with the arguments [added]. */
            private fun Call.withArguments(name: String, added: List<Arg>): Call =
                when {
                    function == name -> copy(arguments = arguments + added)
                    isCondition() ->
                        copy(children = children?.map { it.withArguments(name, added) })
                    else ->
                        copy(
                            modifiers =
                                modifiers.map {
                                    if (it.function != name) it
                                    else it.copy(arguments = it.arguments + added)
                                }
                        )
                }

            /** The texts under a field that its error shows, which take their space with them. */
            private val animatedMessages: MutableSet<PenpotShape> =
                java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

            /** The gap between the layers of each board, as it is in the code. */
            private val flowGaps: MutableMap<PenpotShape, String> = java.util.IdentityHashMap()

            /** [shape] is the text that a copy of the component hides in a narrow row. */
            private fun isCollapsible(shape: PenpotShape): Boolean =
                shape.type == "text" &&
                    shape.name.trim() in collapsedTexts[component.name].orEmpty()

            /**
             * The sizes of a board that its content decides, and its layers measure:
             * - Across its flow, of a board that hugs its layers when one of them fills it, as the
             *   height of a row with a divider as tall as the row: in Penpot the other layers
             *   decide it. `fillMaxHeight()` takes the height that the parent of the row has, up to
             *   the window's, so the row first has the intrinsic one of its content. So does a
             *   board that [grows][growsWithTexts] over its token, when a layer fills its height.
             * - The width of a row that hugs its layers when one of them gives way (see
             *   [yieldingLayers]): its `weight` is a part of the width of the row, which has none
             *   in a parent that scrolls, as a row of chips, so the row first has its own one.
             */
            private fun intrinsicSizes(shape: PenpotShape): List<Call> {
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
                        shape.children.any { it in yieldingLayers }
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
                val height: Boolean =
                    (fillsAcross && isRow) || growsWithFill(shape, horizontal = false)
                return listOfNotNull(
                    Call("width", listOf(Arg(null, "IntrinsicSize.Max")))
                        .takeIf { width }
                        ?.also { imports += listOf(Imports.IntrinsicSize, Imports.Width) },
                    Call("height", listOf(Arg(null, "IntrinsicSize.Min")))
                        .takeIf { height }
                        ?.also { imports += listOf(Imports.IntrinsicSize, Imports.Height) },
                )
            }

            /**
             * [shape] is larger than its token along one axis with its texts, and one of its layers
             * fills it.
             */
            private fun growsWithFill(shape: PenpotShape, horizontal: Boolean): Boolean {
                val sizing: String =
                    if (horizontal) shape.horizontalSizing else shape.verticalSizing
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
             * [PenpotComponentRule.Layout] problem, as Compose draws the flow as one layer.
             *
             * The size of the root can be its caller's, so its flow has the minimum size of the
             * `Box`, as if it was the root, and not the absolute layers, which are in a `Box` of
             * their own then.
             */
            private fun absoluteLayers(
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
                    children = nodes(below) + flow + nodes(above),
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
                        val arguments: Map<String, PenpotItemArgument?> = buildMap {
                            style.params
                                .filter { it.group != null && it.group in touched }
                                .forEach { param ->
                                    put(
                                        param.name,
                                        describedArgument { overrideValue(item, param, style) },
                                    )
                                }
                            layerColors(item, style.contentColor).forEach { (layer, color) ->
                                put(
                                    layer?.let(::layerColorName) ?: ContentColor,
                                    describedArgument { colorReference(item, color) },
                                )
                            }
                            layerChanges(item)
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
                                values = arguments.mapValues { it.value?.code },
                                hidden = hiddenNames(item),
                                imports = arguments.mapValues { it.value?.imports.orEmpty() },
                            )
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
            private fun described(value: () -> String?): String? = describedArgument(value)?.code

            /**
             * The [value] of the design that the caller gives a copy that it draws, with the
             * imports that its code needs, even the ones that this component imports too; null if
             * it has none. As [described], it isn't a problem, and this component doesn't import
             * them.
             */
            private fun describedArgument(value: () -> String?): PenpotItemArgument? {
                val reported: Int = problems.size
                val usedImports: Set<String> = imports.toSet()
                val usedHelpers: List<String> = helpers.toList()
                imports.clear()
                val code: String? = value()
                val needed: Set<String> = imports.toSet()
                while (problems.size > reported) problems.removeAt(problems.lastIndex)
                imports.clear()
                imports += usedImports
                helpers.retainAll(usedHelpers)
                return code?.let { PenpotItemArgument(it, needed) }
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

            /**
             * The text with the message of the error, [shape], that the field only shows with one:
             * as the variant with the error draws it.
             */
            private fun errorText(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): Call? {
                val drawn: PenpotShape =
                    pathOf(shape)?.let { errorState?.layers(it) }?.second ?: return null
                val textStyle: TextStyleCall = textStyle(drawn) ?: return null
                imports += Imports.BasicText
                val text =
                    Call(
                        function = "BasicText",
                        arguments =
                            listOf(Arg("text", "it"), Arg("style", call = textStyle.call)) +
                                lineArguments(shape, parent, parentShape),
                        modifiers = placement(shape, parent, parentShape),
                    )
                animatedMessages += shape
                return animatedMessage(PenpotFieldStates.Error, text)
            }

            /**
             * The [text] of a field that shows a [message], which can be null or change with its
             * error: see [PenpotFieldStates.message].
             */
            private fun animatedMessage(message: String, text: Call): Call {
                imports += PenpotFieldStates.MessageImports
                helpers += PenpotFieldStates.message(stateDuration)
                val (place: List<Call>, own: List<Call>) =
                    text.modifiers.partition { it.function == "weight" || it.function == "align" }
                return Call(
                    function = PenpotFieldStates.AnimatedMessage,
                    arguments = listOf(Arg("message", message)),
                    modifiers = place + own.filter { it.function == "fillMaxWidth" },
                    children = listOf(text.copy(modifiers = own)),
                )
            }

            private fun text(shape: PenpotShape, parent: Parent, parentShape: PenpotShape?): Call? {
                // The placeholder of a field with a value is drawn by the field
                if (shape === placeholderLayer && valueLayer != null) return null
                if (shape === valueLayer || shape === placeholderLayer) {
                    return textField(shape, parent, parentShape)
                }
                val modifiers: MutableList<Call> = mutableListOf()
                modifiers += placement(shape, parent, parentShape)
                modifiers += effects(shape)
                val lineArguments: List<Arg> = lineArguments(shape, parent, parentShape)
                val textStyle: TextStyleCall? = textStyle(shape)
                val text: String =
                    param(
                        shape,
                        type = "String",
                        kind = ParamKind.Value,
                        doc = "the text of `${layerPath(shape)}`.",
                        name = ownName(shape, "text"),
                    ) ?: return null
                if (textStyle == null) return null
                drawnTexts[text] = DrawnText(shape, textStyle, lineArguments)
                imports += Imports.BasicText
                val isMessage: Boolean = isErrorText(shape)
                val arguments: List<Arg> =
                    listOf(
                        Arg("text", if (isMessage) "it" else text),
                        Arg("style", call = textStyle.call),
                    ) + lineArguments + listOfNotNull(autoSize(shape, textStyle))
                if (isCollapsible(shape)) {
                    modifiers.add(
                        0,
                        Call(PenpotCollapse.text(themePrefix), listOf(Arg("text", text))),
                    )
                }
                // A text that gets smaller to fit has the lines of a size that isn't known here
                if (shrinkOf(shape) == null) {
                    modifiers += baseline(shape)
                }
                if (shape.growType == "auto-width") {
                    imports += PenpotTextWidth.Imports
                    helpers += PenpotTextWidth.modifier(PenpotTextWidth.Function, "private")
                    modifiers += Call(PenpotTextWidth.Function)
                }
                val line: List<Arg>? =
                    if (shrinkOf(shape) != null) null
                    else
                        PenpotTextDecoration.arguments(
                                themes,
                                config.fonts,
                                shape.tokens["typography"],
                            )
                            ?.map { (name, value) -> Arg(name, value) }
                if (line != null) {
                    imports += PenpotTextDecoration.Imports
                    helpers += PenpotTextDecoration.text(PenpotTextDecoration.Function, "private")
                }
                val drawn =
                    Call(
                        function = if (line == null) "BasicText" else PenpotTextDecoration.Function,
                        arguments = arguments + line.orEmpty(),
                        modifiers = modifiers,
                    )
                if (!isMessage) return drawn
                // The message of the error takes the place of the text
                if (shape in nullableLayers) {
                    conditions -= shape
                    animatedMessages += shape
                }
                return animatedMessage("${PenpotFieldStates.Error} ?: $text", drawn)
            }

            /**
             * The sizes of a text that gets smaller to fit, as `@shrink: value = type.title` says:
             * from its own one down to the one of that token.
             */
            private fun autoSize(shape: PenpotShape, textStyle: TextStyleCall): Arg? {
                val shrink: PenpotShrink = shrinkOf(shape) ?: return null
                val smallest: String =
                    tokenReference(shape, shrink.token, TokenKind.Typography, "typography")
                        ?: return null
                val largest: String = textStyle.call.function.removeSuffix(".copy")
                imports += "androidx.compose.foundation.text.TextAutoSize"
                return Arg(
                    "autoSize",
                    call =
                        Call(
                            "TextAutoSize.StepBased",
                            listOf(
                                Arg("minFontSize", "$smallest.fontSize"),
                                Arg("maxFontSize", "$largest.fontSize"),
                            ),
                        ),
                )
            }

            private fun shrinkOf(shape: PenpotShape): PenpotShrink? =
                marks.shrinks
                    .firstOrNull { it.layer == shape.name.trim() }
                    ?.takeIf { shrink ->
                        // The text of another variant can be as small as its least size already
                        val least: Double? = themes.fontSize(shrink.token)
                        val size: Double? = shape.tokens["typography"]?.let(themes::fontSize)
                        least == null || size == null || size > least
                    }

            /** The padding with the [values] of the board [shape]: see [PenpotYieldingPadding]. */
            private fun flowPadding(shape: PenpotShape, isRow: Boolean, values: String): Call {
                if (!paddingYields(shape, isRow)) return Call("padding", listOf(Arg(null, values)))
                imports += PenpotYieldingPadding.Imports
                helpers += PenpotYieldingPadding.Helper
                return Call(PenpotYieldingPadding.Function, listOf(Arg(null, values)))
            }

            /** If [shape] is a row that centers a text as wide as its letters, with only layers. */
            private fun paddingYields(shape: PenpotShape, isRow: Boolean): Boolean =
                isRow &&
                    shape.wrap != "wrap" &&
                    shape.justifyContent == "center" &&
                    ((shape.padding["p2"] ?: 0.0) > 0.0 || (shape.padding["p4"] ?: 0.0) > 0.0) &&
                    shape.children.any { it.type == "text" && it.growType == "auto-width" } &&
                    shape.children.none { child ->
                        child.name.endsWith(ListMark) ||
                            isCollapsed(child) ||
                            child.type == "text" &&
                                (isCollapsible(child) ||
                                    shrinkOf(child) != null ||
                                    child === valueLayer ||
                                    child === placeholderLayer)
                    }

            /**
             * Rests the letters of the text [shape] where Penpot does. One that [isCentered] can be
             * in the middle of a taller box, which is a field's.
             */
            private fun baseline(shape: PenpotShape, isCentered: Boolean = false): Call {
                imports += PenpotTextBaseline.Imports
                helpers += PenpotTextBaseline.modifier(PenpotTextBaseline.Function, "private")
                return Call(
                    PenpotTextBaseline.Function,
                    PenpotTextBaseline.arguments(themes, config.fonts, shape.tokens["typography"])
                        .map { (name, value) -> Arg(name, value) } +
                        listOfNotNull(Arg("isCentered", "true").takeIf { isCentered }),
                )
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
                val box: FieldBox? = fieldBox(shape, parent, parentShape)
                val modifiers: List<Call> =
                    placement(shape, parent, parentShape) + box?.size.orEmpty()
                val textStyle: TextStyleCall? = textStyle(shape)?.let { it.aligned(box?.textAlign) }
                val placeholderStyle: TextStyleCall? = placeholderLayer?.let {
                    if (it === shape) textStyle else textStyle(it)?.aligned(box?.textAlign)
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
                    // The field is drawn before it
                    if (layer !== shape) checkOptional(layer)
                    param(
                        layer,
                        type = "String",
                        kind = ParamKind.Value,
                        doc = "the text of `${layer.name}`, shown while the field is empty.",
                        name = FieldPlaceholder,
                    ) ?: return null
                }
                val behavior: List<Arg> = textFieldBehavior(shape) ?: return null
                // A copy marked in its name as `@text-field: multiline` wraps its text, and one
                // marked as `@text-field` keeps it on one line
                val singleLine: Arg =
                    when (marks.textField) {
                        PenpotTextField.Password -> Arg("singleLine", "true")
                        else -> {
                            val name: String =
                                behavior(
                                    shape,
                                    name = "singleLine",
                                    type = "Boolean",
                                    default = "${marks.textField != PenpotTextField.Multiline}",
                                    doc =
                                        "if its text is on one line; false wraps it in as many " +
                                            "lines as it needs.",
                                ) ?: return null
                            Arg("singleLine", name)
                        }
                    }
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
                val shown: Arg = styledParts(shape, transformation) ?: return null
                val source: String = interactionSource(shape) ?: return null
                // The field and its box know that it has the focus from the same interactions
                val interactionSource: String =
                    if (!usesFocus) source
                    else
                        PenpotFieldStates.Source.also {
                            clickSources[it] = "$source ?: "
                        }
                // A copy marked in its name as `@select-on-focus` selects its text on focus
                val selectOnFocus: String =
                    behavior(
                        shape,
                        name = "selectOnFocus",
                        type = "Boolean",
                        default = "${marks.selectOnFocus}",
                        doc =
                            "if it selects all of its text when it gets the focus, so typing " +
                                "replaces it.",
                    ) ?: return null
                val keys: List<Call> = keyCalls(shape, value, onValueChange) ?: return null
                if (textStyle == null) return null
                imports += listOf(Imports.SolidColor)
                imports += SelectableTextFieldImports
                helpers += SelectableTextField
                val arguments: MutableList<Arg> =
                    (listOf(
                            Arg("value", value),
                            Arg("onValueChange", onValueChange),
                            Arg("selectOnFocus", selectOnFocus),
                            Arg("textStyle", call = textStyle.call),
                        ) +
                            behavior +
                            singleLine +
                            shown +
                            Arg("interactionSource", interactionSource) +
                            Arg("cursorBrush", "SolidColor(${textStyle.color})"))
                        .toMutableList()
                if (placeholder != null && placeholderStyle != null) {
                    // One that wraps in the design has all its lines in a field of one line too
                    val lines: Int? = placeholderLayer?.let {
                        designLines(it, parent, parentShape, checks = false)
                    }
                    val isOneLine: Arg = if (lines == 1) singleLine else Arg("singleLine", "false")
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
                                        isOneLine,
                                        Arg(
                                            "contentAlignment",
                                            // The field is narrower than its place
                                            box?.alignment
                                                ?: when (alignment(shape)) {
                                                    "TextAlign.Center" -> "Alignment.TopCenter"
                                                    "TextAlign.End" -> "Alignment.TopEnd"
                                                    else -> "Alignment.TopStart"
                                                },
                                        ),
                                    ),
                                ),
                        )
                } else if (box != null) {
                    imports += AlignedDecorationImports
                    helpers += AlignedDecoration
                    val space: PenpotClickEffects.Token = PenpotClickEffects.Token.SpaceY
                    val sides: String =
                        clickToken(space) ?: space.value.also { imports += Imports.Dp }
                    arguments +=
                        Arg(
                            "decorationBox",
                            call =
                                Call(
                                    "alignedDecoration",
                                    listOf(Arg(null, box.alignment), Arg(null, sides)),
                                ),
                        )
                }
                return Call(
                    function = "SelectableTextField",
                    arguments = arguments,
                    modifiers =
                        modifiers +
                            listOfNotNull(
                                Call("focusRequester", listOf(Arg(null, FieldFocus)))
                                    .takeIf { usesFieldFocus }
                                    ?.also {
                                        imports += "androidx.compose.ui.focus.focusRequester"
                                    },
                                if (errorState == null) null
                                else {
                                    imports += PenpotFieldStates.ErrorImports
                                    helpers += PenpotFieldStates.ErrorSemantics
                                    Call(
                                        PenpotFieldStates.FieldError,
                                        listOf(Arg(null, PenpotFieldStates.Error)),
                                    )
                                },
                            ) +
                            keys +
                            baseline(
                                shape,
                                isCentered =
                                    box?.alignment in
                                        setOf(
                                            "Alignment.Center",
                                            "Alignment.CenterStart",
                                            "Alignment.CenterEnd",
                                        ),
                            ) +
                            listOfNotNull(
                                Call(PenpotTextWidth.CenterFunction)
                                    .takeIf {
                                        box?.alignment == "Alignment.Center" &&
                                            shape.growType == "auto-width"
                                    }
                                    ?.also {
                                        imports += PenpotTextWidth.Imports
                                        helpers += PenpotTextWidth.Center
                                    }
                            ),
                )
            }

            /**
             * The [transformation] of the text of a field, with the words that its [value] has in
             * another style in the design, whose texts are a parameter named after them; null with
             * a problem.
             */
            private fun styledParts(value: PenpotShape, transformation: String): Arg? {
                val name = "visualTransformation"
                if (value.parts.isEmpty()) return Arg(name, transformation)
                val parts: List<Arg> =
                    value.parts
                        .groupBy { it.name.trim() }
                        .map { (name, words) ->
                            // A word in a line has no alignment of its own
                            fun PenpotShape.style(): Pair<Map<String, String>, Any> =
                                tokens to textStyles.map { it - "textAlign" }
                            val isMixed: Boolean = words.distinctBy { it.style() }.size > 1
                            if (name in value.plainParts || isMixed) {
                                problem(
                                    PenpotComponentRule.Names,
                                    "the words named `$name` of `${value.name}` have several " +
                                        "styles: give the ones with another color or " +
                                        "typography a name of their own, as `highlight`",
                                )
                                return null
                            }
                            val word: PenpotShape =
                                words.firstOrNull { alignment(it) == null } ?: words.first()
                            val style: TextStyleCall = textStyle(word) ?: return null
                            val texts: String =
                                behavior(
                                    value,
                                    name = name,
                                    type = "List<String>",
                                    default = "emptyList()",
                                    doc = PenpotStyledValues.doc(name),
                                ) ?: return null
                            Arg(
                                null,
                                call =
                                    Call(
                                        "StyledWords",
                                        listOf(
                                            Arg("words", texts),
                                            Arg("style", call = style.call),
                                        ),
                                    ),
                            )
                        }
                imports += StyledValueImports
                helpers += StyledValue
                return Arg(
                    name,
                    call =
                        Call(
                            "StyledValue",
                            listOf(
                                Arg("transformation", transformation),
                                Arg("parts", call = Call("listOf", parts)),
                            ),
                        ),
                )
            }

            /**
             * [board] is the box of the field, the nearest board around its text with a background,
             * a border or corners in some variant: a click on its padding, or on an icon in it that
             * isn't clicked, is a click on the field.
             */
            private fun isFieldArea(board: PenpotShape): Boolean {
                val field: PenpotShape = valueLayer ?: placeholderLayer ?: return false
                fun boxes(shape: PenpotShape): List<PenpotShape>? =
                    if (field in shape.children) listOf(shape)
                    else shape.children.firstNotNullOfOrNull(::boxes)?.let { it + shape }
                val box: PenpotShape? =
                    boxes(variant.root)?.firstOrNull { layer ->
                        counterparts(layer).any(::isPainted)
                    }
                return box === board
            }

            /**
             * The size and the alignment of a field that is alone in the row of its box and hugs
             * its text, as the number of a stepper, or null for another one. A field as wide as its
             * text changes its width as it is edited, and only a click on the text reaches it, so
             * it takes the whole box, with the text where the row has it.
             */
            private fun fieldBox(
                shape: PenpotShape,
                parent: Parent,
                parentShape: PenpotShape?,
            ): FieldBox? {
                if (parent != Parent.Row || parentShape == null) return null
                if (!holdsField(parentShape)) return null
                val (alignment: String, textAlign: String?) =
                    when (parentShape.justifyContent) {
                        "start" -> "Alignment.CenterStart" to null
                        "center" -> "Alignment.Center" to "TextAlign.Center"
                        "end" -> "Alignment.CenterEnd" to "TextAlign.End"
                        else -> return null
                    }
                val height: String? =
                    if (parentShape.padding.values.any { it > 0.0 }) null
                    else
                        described {
                            (extent(parentShape, horizontal = false, Parent.Box) as? Extent.Minimum)
                                ?.reference
                        }
                val minHeight: Call? = height?.let {
                    imports += Imports.HeightIn
                    Call("heightIn", listOf(Arg("min", it)))
                }
                return FieldBox(
                    size = listOfNotNull(Call("weight", listOf(Arg(null, "1f"))), minHeight),
                    alignment = alignment,
                    textAlign = textAlign,
                )
            }

            /** [board] is the box of a field, a row with only its text, as wide as it is. */
            private fun holdsField(board: PenpotShape): Boolean {
                val field: PenpotShape =
                    board.children.filterNot { it.isAbsolute }.singleOrNull() ?: return false
                return (field === valueLayer || field === placeholderLayer) &&
                    field.horizontalSizing != "fill" &&
                    board.hasFlow &&
                    board.flexDirection == "row" &&
                    board.horizontalSizing != "auto"
            }

            /** This style with [textAlign], unless the design aligns the text itself. */
            private fun TextStyleCall.aligned(textAlign: String?): TextStyleCall {
                if (textAlign == null || call.arguments.any { it.name == "textAlign" }) return this
                imports += Imports.TextAlign
                val arguments: List<Arg> = call.arguments + Arg("textAlign", textAlign)
                return copy(call = Call(call.function, arguments))
            }

            /**
             * What the keys of its `@key` marks do while the field has the focus, as
             * `onKey(Key.DirectionUp, action = { … })`: they step its number between `minValue` and
             * `maxValue`, move the focus, or call `onSubmit` or `onDismiss`.
             */
            private fun keyCalls(
                shape: PenpotShape,
                value: String,
                onValueChange: String,
            ): List<Call>? {
                if (marks.keys.isEmpty()) return emptyList()
                val actions: Set<PenpotKeyAction> = marks.keys.map { it.action }.toSet()
                val steps: Boolean =
                    PenpotKeyAction.Increment in actions || PenpotKeyAction.Decrement in actions
                fun bound(name: String, default: String, doc: String): String? =
                    if (!steps) name
                    else behavior(shape, name = name, type = "Int", default = default, doc = doc)
                fun callback(name: String, action: PenpotKeyAction, doc: String): String? =
                    if (action !in actions) name
                    else
                        param(
                            shape,
                            type = "() -> Unit",
                            kind = ParamKind.Click,
                            doc = doc,
                            name = name,
                            checkLayerName = false,
                        )
                val field =
                    PenpotKeyboard.Field(
                        value = value,
                        onValueChange = onValueChange,
                        minValue =
                            bound(
                                PenpotKeyboard.MinValueParameter,
                                PenpotKeyboard.MinValue,
                                "the smallest number that its keys step down to.",
                            ) ?: return null,
                        maxValue =
                            bound(
                                PenpotKeyboard.MaxValueParameter,
                                PenpotKeyboard.MaxValue,
                                "the largest number that its keys step up to.",
                            ) ?: return null,
                        submit =
                            "${callback(PenpotKeyboard.SubmitParameter, PenpotKeyAction.Submit, "called when a key of the field `${shape.name}` submits it.") ?: return null}()",
                        dismiss =
                            "${callback(PenpotKeyboard.DismissParameter, PenpotKeyAction.Dismiss, "called when a key of the field `${shape.name}` dismisses it.") ?: return null}()",
                    )
                if (PenpotKeyAction.Next in actions || PenpotKeyAction.Previous in actions) {
                    usesFocusManager = true
                }
                helpers += PenpotKeyboard.OnKey
                imports += PenpotKeyboard.OnKeyImports
                return marks.keys.map { binding ->
                    val action: PenpotKeyboard.Code = PenpotKeyboard.action(binding.action, field)
                    imports += action.imports
                    Call(
                        "onKey",
                        listOfNotNull(
                            Arg(null, binding.key.code),
                            Arg("shift", "true").takeIf { binding.key.shift },
                            Arg("action", "{ ${action.code} }"),
                        ),
                    )
                }
            }

            /**
             * The parameters that every text field takes from Compose's one, and passes to it: if
             * it is enabled and can be edited, and what its keyboard is and does. The mark decides
             * the default keyboard: one with a search key, or one for passwords.
             */
            private fun textFieldBehavior(shape: PenpotShape): List<Arg>? {
                val keyboard: String = keyboard()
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

            /**
             * The keyboard of the field, from its marks: one with a search key, one for passwords
             * or for what is written in it, as an email, and the action key of its `@enter`.
             */
            private fun keyboard(field: PenpotTextField? = marks.textField): String {
                val options: PenpotKeyboard.Code = PenpotKeyboard.options(field, marks.enter)
                imports += options.imports
                return options.code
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
                hasClick = true
                val toggle: Call =
                    clickCall(
                        shape = shape,
                        shapeExpression = null,
                        isRow = false,
                        rises = false,
                        enabled = "true",
                        source = null,
                        click =
                            Call(
                                "toggleable",
                                listOf(
                                    Arg("value", isVisible),
                                    Arg("role", "Role.Checkbox"),
                                    Arg("interactionSource", "null"),
                                    Arg("indication", ClickEffectsName),
                                    Arg("onValueChange", onChange),
                                ),
                            ),
                    )
                return call.copy(
                    modifiers = listOfNotNull(clickSpaces[shape], toggle) + call.modifiers
                )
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
                            (it.function == "weight" &&
                                (layout.function == "Row" || layout.function == equalSharesRow()))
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
                    children =
                        listOf(
                            layout.copy(children = listOf(repeat.withoutShare(layout.function)))
                        ),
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
                                "no token: " +
                                hints.applyColor(style["fill"]?.toString(), to = "its fill")
                        }
                        ?.let { stateColor(shape, layerColor(shape, it)) }
                        ?.let { styled(shape, PenpotLayerStyle.Color, it) }
                style["textTransform"]
                    ?.takeUnless { it.isEmpty() || it == "none" }
                    ?.let { transform ->
                        problem(
                            PenpotComponentRule.Tokens,
                            "${shape.what()} has the text transform `$transform`, which no token " +
                                "has: write the text as it is shown",
                        )
                    }
                val decoration: String? = style["textDecoration"]?.takeUnless(String::isEmpty)
                val ofToken: Set<String> =
                    if (typography == null) emptySet()
                    else shape.tokens["typography"]?.let(themes::textDecorations).orEmpty()
                // The code draws the one of the token
                if (decoration != null && decoration !in ofToken) {
                    if (decoration != "none") {
                        problem(
                            PenpotComponentRule.Tokens,
                            "${shape.what()} has the text decoration `$decoration`, which its " +
                                "typography token doesn't have: remove it, or apply a token with it",
                        )
                    } else if (ofToken.isNotEmpty()) {
                        problem(
                            PenpotComponentRule.Tokens,
                            "${shape.what()} has no text decoration, and its typography token has " +
                                "`${ofToken.joinToString()}`: apply the token again, or another one",
                        )
                    }
                }
                if (typography == null || color == null) return null
                val copyArguments: MutableList<Arg> = mutableListOf(Arg("color", color))
                val align: String? = alignment(shape)
                if (align != null) imports += Imports.TextAlign
                // The style that a copy gives to the text has its alignment too
                val textStyle: String =
                    styleParameter(shape, PenpotLayerStyle.Text)?.let { parameter ->
                        val design: String =
                            align?.let { "$typography.copy(textAlign = $it)" } ?: typography
                        "($parameter ?: $design)"
                    }
                        ?: typography.also {
                            align?.let { copyArguments += Arg("textAlign", it) }
                        }
                return TextStyleCall(Call("$textStyle.copy", copyArguments), color)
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
                modifiers += if (shape.component == null) effects(shape) else copyEffects(shape)
                val shapeExpression: String? = shapeOf(shape)
                // Penpot crops the image of a fill to its layer, and the copy of a drawing only
                // with
                // the proportion lock: without it, the copy of another proportion is stretched. A
                // blurred copy is cropped as its picture
                val isCropped: Boolean =
                    listOfNotNull(shape, blurredCopies[shape]).any {
                        it.component == null || it.proportionLock || it in coverPictures
                    } || covers(shape, parent, parentShape) || cropOf(shape) != null
                val isStretched: Boolean = !isCropped && isStretched(shape)
                modifiers += pictureShadows(shape, shapeExpression, isCropped || isStretched)
                if (shapeExpression != null) {
                    imports += Imports.Clip
                    modifiers += Call("clip", listOf(Arg(null, shapeExpression)))
                }
                // The theme paints a mask, so the caller only gives its shape
                val mask: MaskPaint? =
                    maskOf(shape)?.let { maskPaint(shape, it, shapeExpression) ?: return null }
                mask?.let { modifiers += it.modifiers }
                val painter: String =
                    painterParam(shape) { picture -> mask?.doc(picture) ?: pictureDoc(picture) }
                        ?: return null
                imports += listOf(Imports.Image, Imports.Painter)
                val arguments: MutableList<Arg> =
                    mutableListOf(Arg("painter", painter), Arg("contentDescription", "null"))
                if (mask != null) {
                    imports += Imports.ColorFilter
                    arguments += Arg("colorFilter", "ColorFilter.tint(${mask.color})")
                }
                if (isCropped) {
                    cropOf(shape)
                        ?.takeIf { it != 0.0 to 0.0 }
                        ?.let { (x, y) ->
                            imports += Imports.BiasAlignment
                            arguments += Arg("alignment", "BiasAlignment(${bias(x)}, ${bias(y)})")
                        }
                    imports += Imports.ContentScale
                    arguments += Arg("contentScale", "ContentScale.Crop")
                } else if (isStretched) {
                    imports += Imports.ContentScale
                    arguments += Arg("contentScale", "ContentScale.FillBounds")
                }
                return Call(function = "Image", arguments = arguments, modifiers = modifiers)
            }

            /** The side from which the copy of a drawing crops it, null if it doesn't. */
            private fun cropOf(shape: PenpotShape): Pair<Double, Double>? {
                val drawn: JsonObject = shape.drawn ?: return null
                val width: Double = shape.mainWidth?.takeIf { it > 0.0 } ?: return null
                val height: Double = shape.mainHeight?.takeIf { it > 0.0 } ?: return null
                return PenpotDrawnPicture.crop(drawn, shape.width, shape.height, width / height)
            }

            private fun bias(value: Double): String =
                "${kotlin.math.round(value * 100) / 100}f".replace(".0f", "f")

            /** If the copy of a drawing has another proportion than its main. */
            private fun isStretched(shape: PenpotShape): Boolean {
                val width: Double = shape.mainWidth?.takeIf { it > 0.0 } ?: return false
                val height: Double = shape.mainHeight?.takeIf { it > 0.0 } ?: return false
                return kotlin.math.abs(shape.width / width * height - shape.height) > SizeTolerance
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
                    mask.border
                        ?.takeUnless { shape.hidesStroke }
                        ?.let { stroke ->
                            val width: String =
                                tokenReference(
                                    shape,
                                    stroke.widthToken,
                                    TokenKind.Dp,
                                    "strokeWidth",
                                ) {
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
                        val design: String = stateColor(shape, layerColor(shape, it))
                        styled(shape, PenpotLayerStyle.Color, design)
                    } ?: return null
                val icon: String =
                    param(
                        shape,
                        type = "ImageVector",
                        kind = ParamKind.Value,
                        doc =
                            "the icon of `${layerPath(shape)}`, a copy of `${shape.component}`" +
                                "$what.",
                        name = ownName(shape, "icon"),
                    ) ?: return null
                val designStroke: String = iconStroke(shape, crop) ?: return null
                val copiedStroke: String? = styleParameter(shape, PenpotLayerStyle.Stroke)
                val stroke: String =
                    if (copiedStroke == null) designStroke
                    else "$copiedStroke ?: ${designStroke.ifEmpty { UnspecifiedDp }}"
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

            /**
             * The Boolean of each layer that the [copy] hides and has no parameter, as false, and
             * of each one hidden in its main that the copy shows, as true.
             */
            private fun hiddenArguments(copy: PenpotShape): List<SlotArgument> =
                copy.layers
                    .filter { (it.isHidden || it.isShown) && it.component == null }
                    .mapNotNull { layer ->
                        val optional: OptionalLayer =
                            optionalLayer(copy.component.orEmpty(), layer.name.trim())
                        if (optional !is OptionalLayer.Flag) return@mapNotNull null
                        SlotArgument(optional.parameter, "Boolean", "${layer.isShown}")
                    }
                    .distinctBy { it.name }

            /**
             * The colors of the layers inside its component that the [copy] overrides, which its
             * slot takes, as `contentColor`; the other styles of those layers are a problem.
             */
            private fun layerArguments(copy: PenpotShape, style: RootStyle): List<SlotArgument>? {
                val component: String = copy.component.orEmpty()
                val showsAll: Boolean = checkHiddenLayers(listOf(copy))
                val paddings: MutableList<SlotArgument> = mutableListOf()
                val changes: List<LayerChange> = layerChanges(copy)
                val (passed: List<LayerChange>, raw: List<LayerChange>) =
                    changes.partition { it.hasToken }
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
                                !followsShape(copy, layer, style, isTouched = false)
                        val own: List<PenpotLayerStyle> =
                            raw.filter { it.layer === layer }.map { it.style }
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
                                        "gives the size ${it.format()} to $what, which is " +
                                            layer.mainSize?.format().orEmpty()
                                    },
                                layer.stroke
                                    ?.takeIf { PenpotLayerStyle.Stroke in own }
                                    ?.let {
                                        "gives the stroke ${it.width.format()} to $what, which is " +
                                            it.mainWidth.format()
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
                            if (
                                values.distinct().size > 1 || changed.size < layersNamed(copy, name)
                            ) {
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
             * How many layers that the component of a [copy] draws have a [name], out of its
             * copies.
             */
            private fun layersNamed(copy: PenpotShape, name: String): Int {
                fun count(shape: PenpotShape): Int =
                    shape.children
                        .filter { it.component == null && !it.isHidden }
                        .sumOf { (if (it.name.trim() == name) 1 else 0) + count(it) }
                val component: PenpotComponent = componentsByName.getValue(copy.component.orEmpty())
                return variantOf(component, copy)?.root?.let(::count) ?: 0
            }

            /** The code of the token that a [copy] gives to a layer of its component. */
            private fun changeValue(copy: PenpotShape, change: LayerChange): String? {
                val component: PenpotComponent = componentsByName.getValue(copy.component.orEmpty())
                val stroke: PenpotStrokeOverride? = change.layer.stroke
                if (change.style == PenpotLayerStyle.Stroke) {
                    imports += Imports.DpType
                    return if (stroke?.token == null) UnspecifiedDp
                    else tokenReference(copy, stroke.token, TokenKind.Dp, "strokeWidth")
                }
                val values: PenpotShape = change.layer.overrides ?: return null
                fun dp(key: String): String? =
                    tokenReference(copy, values.tokens[key], TokenKind.Dp, key)
                fun none(): String = "0.dp".also { imports += Imports.Dp }
                return when (change.style) {
                    PenpotLayerStyle.Width -> dp("width")
                    PenpotLayerStyle.Height -> dp("height")
                    PenpotLayerStyle.Spacing -> {
                        val key: String = gapKey(component, copy, change.layer)
                        if (key in values.tokens) dp(key) else none()
                    }
                    PenpotLayerStyle.Padding ->
                        paddingValues(copy, values.padding, PaddingKeys, "padding", values.tokens)
                    PenpotLayerStyle.Shape ->
                        designShape(values, where = copy)
                            ?: "RectangleShape".also { imports += Imports.RectangleShape }
                    PenpotLayerStyle.Border -> {
                        imports += Imports.BorderStroke
                        val border: JsonObject? = values.strokes.singleOrNull()
                        if (border == null) {
                            imports += Imports.Color
                            "BorderStroke(${none()}, Color.Transparent)"
                        } else {
                            borderStroke(copy, border, values.tokens, values.strokeWidthToken)
                        }
                    }
                    PenpotLayerStyle.Text ->
                        tokenReference(
                                copy,
                                values.tokens["typography"],
                                TokenKind.Typography,
                                "typography",
                            )
                            ?.let { text ->
                                val align: String = alignment(values) ?: return@let text
                                imports += Imports.TextAlign
                                "$text.copy(textAlign = $align)"
                            }
                    PenpotLayerStyle.Glow -> {
                        val shadows: List<PenpotShadow> =
                            values.shadows.filterNot(PenpotShadow::isInner)
                        shadowList(values, shadows, inner = false, ofPicture = true)
                    }
                    PenpotLayerStyle.Color,
                    PenpotLayerStyle.Stroke -> null
                }
            }

            private fun copy(shape: PenpotShape, parent: Parent, parentShape: PenpotShape?): Call? {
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
                            modifiers =
                                coverOrPlacement(shape, parent, parentShape) + copyEffects(shape),
                        )
                    }
                    PenpotComponentKind.Image -> photo(shape, parent, parentShape)
                    PenpotComponentKind.Component -> {
                        // The overrides of the root style of its component are its parameters
                        val targetStyle: RootStyle =
                            componentsByName[component]?.let(::rootStyle) ?: RootStyle()
                        // A hidden copy is drawn or not, which isn't its style: see [checkOptional]
                        val touched: List<String> =
                            touched(shape).filter {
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
                            placement(shape, parent, parentShape) +
                                copyEffects(shape) +
                                listOfNotNull(
                                    notFocusable(shape),
                                    clickSpaces[shape],
                                    fieldMessage(PenpotFieldMessage.measured(themePrefix)).takeIf {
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
                        imports += arguments.mapNotNull { StyleImports[it.type.removeSuffix("?")] }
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
            private fun passedStyles(copy: PenpotShape, component: RootStyle): List<StyleParam> {
                if (copy.overrides == null) return emptyList()
                val touched: List<String> = touched(copy).filter { it in StyleOverrides }
                return component.params.filter { it.group != null && it.group in touched }
            }

            /**
             * The colors that the slot of [copy] takes in any variant, if some variants give
             * others, as the `containerColor` of a status that only the rows with a band behind
             * them override: its parameter has one type in all of them.
             */
            private fun slotColors(copy: PenpotShape): List<String> {
                val name: String = copy.name.trim()
                fun copies(shape: PenpotShape): List<PenpotShape> =
                    listOf(shape).filter { it.component != null && it.name.trim() == name } +
                        shape.children.flatMap(::copies)
                return component.variants
                    .flatMap { copies(it.root) }
                    .map { other ->
                        val style: RootStyle =
                            componentsByName[other.component]?.let(::rootStyle) ?: RootStyle()
                        passedStyles(other, style).filter { it.type == ColorType }.map { it.name } +
                            layerColors(other, style.contentColor).map { (layer) ->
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
            private inner class SlotStyle(
                val name: String,
                val type: String,
                val design: () -> String?,
            )

            /** The styles that a [copy] gives to its slot, besides its colors. */
            private fun slotStyles(copy: PenpotShape): List<SlotStyle> {
                val target: PenpotComponent = componentsByName[copy.component] ?: return emptyList()
                val style: RootStyle = rootStyle(target)
                val main: PenpotShape? = variantOf(target, copy)?.root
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
                                mainLayer(target, copy, layer)?.let {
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
                    layerChanges(copy)
                        .filter { it.hasToken }
                        .map { SlotStyle(it.style.parameter(it.name), it.style.type) { "null" } }
                val hidden: List<SlotStyle> =
                    hiddenArguments(copy).map { flag ->
                        SlotStyle(flag.name, flag.type) { "${flag.value != "true"}" }
                    }
                return ofRoot + paddings + ofLayers + hidden
            }

            /**
             * The styles that the slot of [copy] takes in other variants and not in this one, whose
             * values are the ones of the design: the slot has one type in all of them.
             */
            private fun missingStyles(copy: PenpotShape): List<SlotArgument>? {
                val name: String = copy.name.trim()
                fun copies(shape: PenpotShape): List<PenpotShape> =
                    listOf(shape).filter {
                        it.componentKind == PenpotComponentKind.Component && it.name.trim() == name
                    } + shape.children.flatMap(::copies)
                val own: Set<String> = slotStyles(copy).map { it.name }.toSet()
                return component.variants
                    .flatMap { copies(it.root) }
                    .filter { it.component != null }
                    .flatMap(::slotStyles)
                    .distinctBy { it.name }
                    .filter { it.name !in own }
                    .map { SlotArgument(it.name, it.type, it.design() ?: return null) }
            }

            /** The [slotColors] of [copy] that aren't in its [styles], as `Color.Unspecified`. */
            private fun unspecifiedColors(
                copy: PenpotShape,
                styles: List<SlotArgument>,
            ): List<SlotArgument> {
                val missing: List<String> = slotColors(copy) - styles.map { it.name }.toSet()
                if (missing.isNotEmpty()) imports += Imports.Color
                return missing.map { SlotArgument(it, ColorType, UnspecifiedColor) }
            }

            /**
             * The arguments in one order in every variant of [copy], if one of them misses some.
             */
            private fun List<SlotArgument>.inSlotOrder(copy: PenpotShape): List<SlotArgument> {
                val name: String = copy.name.trim()
                fun copies(shape: PenpotShape): List<PenpotShape> =
                    listOf(shape).filter {
                        it.componentKind == PenpotComponentKind.Component && it.name.trim() == name
                    } + shape.children.flatMap(::copies)
                val styles: List<List<String>> =
                    component.variants
                        .flatMap { copies(it.root) }
                        .filter { it.component != null }
                        .map { other -> slotStyles(other).map { it.name } }
                        .distinct()
                if (styles.size <= 1) return this
                val order: List<String> = styles.flatten().distinct().sorted()
                return sortedBy { order.indexOf(it.name) }
            }

            /**
             * The colors in the order of [slotColors] first, the same in every variant of [copy].
             */
            private fun List<SlotArgument>.sortedColors(copy: PenpotShape): List<SlotArgument> {
                val order: List<String> = slotColors(copy)
                if (order.isEmpty()) return this
                val (colors: List<SlotArgument>, others: List<SlotArgument>) =
                    partition { it.type == ColorType }
                return colors.sortedBy { order.indexOf(it.name) } + others
            }

            /**
             * `notFocusable()` for a clicked layer or a copy that the annotation marks as
             * `@not-focusable: <layer>`, so the focus of the keyboard skips it.
             */
            private fun notFocusable(shape: PenpotShape): Call? {
                if (shape.name.trim() !in marks.notFocusable) return null
                helpers += NotFocusable
                imports += NotFocusableImports
                return Call("notFocusable")
            }

            /**
             * The mark of the project that the component of the [copy] has, as `heatmap`, or the
             * copy in its name, as `map @heatmap`.
             */
            private fun customMark(copy: PenpotShape): String? =
                componentsByName[copy.component]?.marks?.custom
                    ?: PenpotMarks.ofCopy(copy.copyMarks, variant.customMarks).custom

            /**
             * If the marks in the name of a [copy], as `email @enter: next`, are valid: the screen
             * that draws the copy in its slot does what they say, but `@spin`, which turns the
             * slot. A copy of an icon only takes that one, and the one of an image, `@glow` too, or
             * a mark of the project alone, as `qr @qr-code`: its picture is data of the app.
             */
            private fun checkCopyMarks(copy: PenpotShape): Boolean {
                if (copy.copyMarks.isEmpty()) return true
                val keys: Set<String> = PenpotMarks.keysOf(copy.copyMarks)
                val custom: String? = customMark(copy)
                val (kind: String, taken: List<String>) =
                    when (copy.componentKind) {
                        PenpotComponentKind.Icon -> "an icon" to listOf(PenpotMarks.Spin)
                        PenpotComponentKind.Image ->
                            if (custom != null) "an image written by hand" to listOf(custom)
                            else "an image" to listOf(PenpotMarks.Spin, PenpotMarks.Glow)
                        PenpotComponentKind.Component -> "a component" to emptyList()
                    }
                if (taken.isNotEmpty() && keys.any { it !in taken }) {
                    problem(
                        PenpotComponentRule.Annotations,
                        "${copy.what()} has ${copy.copyMarks.joinToString(" and ") { "`$it`" }} " +
                            "in its name, but it is a copy of $kind, which only takes " +
                            "${taken.joinToString(" and ") { "`${PenpotMarks.mark(it)}`" }}: " +
                            "remove the others",
                    )
                    return false
                }
                if (taken.isEmpty() && PenpotMarks.Glow in keys) {
                    problem(
                        PenpotComponentRule.Annotations,
                        "${copy.what()} has `${PenpotMarks.mark(PenpotMarks.Glow)}` in its name, " +
                            "but its component, `${copy.component}`, draws its picture: write the " +
                            "mark there, in the name of the picture, or remove it",
                    )
                    return false
                }
                val errors: List<String> =
                    PenpotMarks.ofCopy(copy.copyMarks, variant.customMarks).errors
                errors.forEach { problem(PenpotComponentRule.Annotations, "${copy.what()}: $it") }
                return errors.isEmpty()
            }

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

            /**
             * The [modifier] that keeps what is over the copy of the field of a password over its
             * box, or null if its message never is under it.
             */
            private fun fieldMessage(modifier: String): Call? {
                if (passwordCopy?.component !in overlaidFields) return null
                usesFieldMessage = true
                return Call(modifier, listOf(Arg(null, PenpotFieldMessage.Height)))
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
                    SlotArgument(
                        "keyboardOptions",
                        "KeyboardOptions",
                        keyboard(PenpotTextField.Password),
                    ),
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
                override: PenpotShape? = shape.overrides,
            ): String? {
                if (override == null) return null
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
                            "${shape.prefix()}the gap ${gap.format()} has no token: " +
                                hints.apply(PenpotTokenHints.Kind.Spacing, gap)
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
                        val strokeStyle: String = strokeStyle(shape)
                        if (stroke.strokeStyle != strokeStyle) {
                            problem(
                                PenpotComponentRule.Unsupported,
                                "${shape.prefix()}its stroke is `${stroke.strokeStyle}`, and the " +
                                    "stroke of `${shape.component}` is `$strokeStyle`: give it " +
                                    "the same style, or add a variant to its component",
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

            /** The style of the stroke of the variant that a [copy] is of, `solid` without one. */
            private fun strokeStyle(copy: PenpotShape): String =
                componentsByName[copy.component]
                    ?.let { variantOf(it, copy) }
                    ?.root
                    ?.strokes
                    ?.singleOrNull()
                    ?.strokeStyle ?: "solid"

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
                val width: Extent = copiedExtent(shape, horizontal = true, parent)
                val height: Extent = copiedExtent(shape, horizontal = false, parent)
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
                        matchesFlow ->
                            listOfNotNull(
                                Call("matchParentSize"),
                                fieldMessage(PenpotFieldMessage.above(themePrefix)),
                            )
                        slot ->
                            listOfNotNull(
                                width.takeIf { it is Extent.Fill }?.call(horizontal = true),
                                height.takeIf { it is Extent.Fill }?.call(horizontal = false),
                            )
                        else ->
                            defaultSize(shape, width, height)
                                ?: sizes(
                                    width = width,
                                    height = height,
                                    widthLimits = limits(shape, horizontal = true, width),
                                    heightLimits = limits(shape, horizontal = false, height),
                                )
                    }
                val isCopy: Boolean = shape.component != null && shape !== variant.root
                if (isCopy && !slot && height is Extent.Minimum) {
                    modifiers += intrinsicSizes(shape)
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
                if (parent == Parent.Box && parentShape != null) {
                    outsets(shape, parentShape)?.let { modifiers += it }
                }
                if (spins(shape)) {
                    helpers += PenpotSpin.helper(functionName)
                    imports += PenpotSpin.SpinImports
                    modifiers += Call("spin")
                }
                return modifiers
            }

            /**
             * The sides that [shape] goes out of its [board] by along one axis, each one with the
             * padding that has that distance, as `p1` for the glow of a photo that ends 6 lower: a
             * layer at both edges, or out of them by a padding, whose token is the one of that
             * distance, the one of the opposite side before any other. The band behind a row that
             * is wider than it has both. It is drawn out of the board, as a shadow, and the board
             * keeps its size.
             */
            private fun outset(
                shape: PenpotShape,
                board: PenpotShape,
                horizontal: Boolean,
            ): List<Outset> {
                val isPlaced: Boolean = board.hasFlow && !shape.isAbsolute
                if (isPlaced || !fillsAxis(shape, horizontal, Parent.Box)) return emptyList()
                val near: Double = if (horizontal) shape.x else shape.y
                val far: Double =
                    if (horizontal) board.width - shape.width - near
                    else board.height - shape.height - near
                fun isNone(distance: Double): Boolean = kotlin.math.abs(distance) <= EdgeTolerance
                fun padding(opposite: String, distance: Double): String? =
                    (listOf(opposite) + PaddingSides).firstOrNull { key ->
                        distance < -EdgeTolerance && isNone((shape.padding[key] ?: 0.0) + distance)
                    }
                val (first: String, last: String) = if (horizontal) "p4" to "p2" else "p1" to "p3"
                val start: String? = padding(last, near)
                val end: String? = padding(first, far)
                val isPlacedBy: Boolean =
                    (start != null || isNone(near)) && (end != null || isNone(far))
                if (!isPlacedBy) return emptyList()
                return listOfNotNull(
                    start?.let { Outset(if (horizontal) "start" else "top", it) },
                    end?.let { Outset(if (horizontal) "end" else "bottom", it) },
                )
            }

            /** The `outset(bottom = …)` of a layer that goes out of its [board]: see [outset]. */
            private fun outsets(shape: PenpotShape, board: PenpotShape): Call? {
                val arguments: List<Arg> =
                    listOf(true, false)
                        .flatMap { outset(shape, board, horizontal = it) }
                        .mapNotNull { outset ->
                            val key: String = outset.padding
                            val value: String = (shape.padding[key] ?: 0.0).format()
                            tokenReference(shape, shape.tokens[key], TokenKind.Dp, key) {
                                    "${shape.prefix()}padding $value has no token: " +
                                        hints.apply(
                                            PenpotTokenHints.Kind.Spacing,
                                            shape.padding[key],
                                        )
                                }
                                ?.let { Arg(outset.side, it) }
                        }
                if (arguments.isEmpty()) return null
                imports += OutsetImports
                helpers += OutsetHelper
                return Call("outset", arguments)
            }

            /** [shape] turns, as `@spin` says in the annotation, for its root, or in its name. */
            private fun spins(shape: PenpotShape): Boolean =
                when {
                    shape === variant.root -> marks.spins
                    shape.component != null -> PenpotMarks.ofCopy(shape.copyMarks).spins
                    else -> PenpotMarks.ofLayer(shape.layerMarks).spins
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
             * a rating or the days of a week. A row marked with `@scroll: horizontal`, in the
             * annotation of the main for its root or in the name of a layer, always scrolls them.
             */
            private fun scrolls(shape: PenpotShape): Boolean {
                val isRow: Boolean = shape.layout == "flex" && shape.flexDirection == "row"
                val isList: Boolean = shape.name.trim().endsWith(ListMark)
                val items: List<PenpotShape> = shape.children
                if (!isRow || shape.wrap == "wrap" || codeCells?.board === shape) return false
                if (scrollMark(shape) == PenpotScroll.Horizontal) return true
                if (!isList) return false
                // The official bar gives an equal part of its width to each item
                if (marks.material == PenpotMaterial3Component.NavigationBar) return false
                if (items.isEmpty() || items.any { it.horizontalSizing == "fill" }) return false
                if (items.all { it.horizontalSizing == "auto" }) return true
                if (shape.horizontalSizing != "auto") {
                    return items.contentWidth(shape) - shape.width > SizeTolerance
                }
                return boardOf(shape)?.let { hugsOutOf(shape, it, horizontal = true) } == true
            }

            /**
             * The `@scroll` mark of [shape]: the one of the annotation of the main for its root,
             * the one in its name for a layer inside it, as `chips @scroll: horizontal`.
             */
            private fun scrollMark(shape: PenpotShape): PenpotScroll? =
                if (shape === variant.root) marks.scroll
                else if (shape.layerMarks.isEmpty()) null
                else PenpotMarks.ofLayer(shape.layerMarks).takeIf { it.errors.isEmpty() }?.scroll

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
                // The design shows the place of a row that it aligns to it
                val place: String? =
                    if (board == null || !hugsOutOf(list, board, horizontal = true)) {
                        list.justifyContent.takeIf {
                            list.children
                                .filterNot { it.isAbsolute || it.isHidden }
                                .contentWidth(list) - list.width > SizeTolerance
                        }
                    } else if (parent == Parent.Row) {
                        board.justifyContent
                    } else {
                        list.alignSelf ?: board.alignItems
                    }
                val initial: String =
                    if (place == "center") {
                        imports += PenpotScrolledRow.CenteredImports
                        helpers += PenpotScrolledRow.Centered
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
                if (width is Extent.Minimum && height is Extent.Minimum && !limited) {
                    imports += Imports.SizeIn
                    val arguments: List<Arg> =
                        listOf(
                            Arg("minWidth", width.reference),
                            Arg("minHeight", height.reference),
                        )
                    return listOf(Call("sizeIn", arguments))
                }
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
                if (extent is Extent.Shrink) return listOfNotNull(size, limits)
                if (limits == null || size?.function != "weight") return listOfNotNull(limits, size)
                val fill = Extent.Fill(Call(if (horizontal) "fillMaxWidth" else "fillMaxHeight"))
                return listOfNotNull(
                    size.copy(arguments = size.arguments + Arg("fill", "false")),
                    limits,
                    fill.call(horizontal),
                )
            }

            /**
             * The size of the root when it grows with its texts: a copy can give it a smaller one,
             * as a button of 48 of a main of 56, so its token is the minimum only without another
             * from its caller, as `defaultMinSize(minHeight = …)`. Null for another size.
             */
            private fun defaultSize(
                shape: PenpotShape,
                width: Extent,
                height: Extent,
            ): List<Call>? {
                if (shape !== variant.root || height !is Extent.Minimum) return null
                imports += Imports.DefaultMinSize
                val minWidth: Arg? =
                    (width as? Extent.Minimum)?.let { Arg("minWidth", it.reference) }
                val size =
                    Call(
                        "defaultMinSize",
                        listOfNotNull(minWidth, Arg("minHeight", height.reference)),
                    )
                val fixedWidth: Call? =
                    if (minWidth != null) null else width.call(horizontal = true)
                return listOfNotNull(fixedWidth, size)
            }

            /** The parameters of the styles that the copies change, by layer. */
            private val styleParameters: MutableMap<Pair<String, PenpotLayerStyle>, String> =
                mutableMapOf()

            /**
             * The parameter of the [style] of [shape] if a copy of the component changes it for
             * another token, as `titleColor`, null without it. The ones of the root are the ones of
             * [RootStyle].
             */
            private fun styleParameter(shape: PenpotShape, style: PenpotLayerStyle): String? {
                val layer: String = shape.name.trim()
                val ofRoot: RootStyle = this@ComponentGeneration.style
                val isOfRoot: Boolean =
                    (style == PenpotLayerStyle.Color && layer in ofRoot.layerColors) ||
                        (style == PenpotLayerStyle.Padding && layer in ofRoot.paddingLayers)
                if (
                    shape === variant.root ||
                        isOfRoot ||
                        PenpotStyledLayer(component.name, layer, style) !in styledLayers
                ) {
                    return null
                }
                // The layers with one name are one for the copy that changes them
                styleParameters[layer to style]?.let {
                    return it
                }
                val name: String =
                    param(
                        shape = shape,
                        type = style.type,
                        kind = ParamKind.Style,
                        doc = style.doc(layer),
                        name = style.parameter(layer),
                        checkLayerName = false,
                        default = "null",
                    ) ?: return null
                styleParameters[layer to style] = name
                imports += StyleImports.getValue(style.type.removeSuffix("?"))
                return name
            }

            /**
             * The [design] value of the [style] of [shape], or the one that a copy gives it, as
             * `lineHeight ?: SampleTheme.size.row`.
             */
            private fun styled(
                shape: PenpotShape,
                style: PenpotLayerStyle,
                design: String,
            ): String = styleParameter(shape, style)?.let { "$it ?: $design" } ?: design

            private fun sizeStyle(horizontal: Boolean): PenpotLayerStyle =
                if (horizontal) PenpotLayerStyle.Width else PenpotLayerStyle.Height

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
                                hints.apply(PenpotTokenHints.Kind.Size, value)
                        }
                        ?.let {
                            val isLeast: Boolean = name == "min"
                            Arg(name, if (isLeast) styled(shape, sizeStyle(horizontal), it) else it)
                        }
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
                    is Extent.Minimum -> {
                        imports += if (horizontal) Imports.WidthIn else Imports.HeightIn
                        Call(
                            if (horizontal) "widthIn" else "heightIn",
                            listOf(Arg("min", reference)),
                        )
                    }
                    Extent.Shrink -> Call("weight", listOf(Arg(null, "1f"), Arg("fill", "false")))
                    is Extent.Ratio -> call.also { imports += Imports.AspectRatio }
                    is Extent.Copied -> call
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
                val fills: Boolean = fillsAxis(shape, horizontal, parent)
                if (fills) {
                    val weighted: Boolean =
                        (parent == Parent.Row && horizontal) ||
                            (parent == Parent.Column && !horizontal)
                    if (weighted) return Extent.Fill(Call("weight", listOf(Arg(null, "1f"))))
                    val function: String = if (horizontal) "fillMaxWidth" else "fillMaxHeight"
                    return Extent.Fill(Call(function))
                }
                if (hugs(shape, horizontal)) {
                    val givesWay: Boolean =
                        horizontal && parent == Parent.Row && shape in yieldingLayers
                    return if (givesWay) Extent.Shrink else Extent.Content
                }
                aspectRatio(shape, horizontal, parent)?.let {
                    return it
                }
                val token: String? = shape.tokens[dimension]
                // Its height is its least one too, over which it grows with its texts
                val isLeast: Boolean =
                    !horizontal &&
                        token != null &&
                        token == shape.tokens["layoutItemMinH"] &&
                        shape.maxHeight == null &&
                        shape.type == "frame" &&
                        drawsText(shape)
                if (isLeast) return Extent.Content
                if (token != null) {
                    val reference: String =
                        tokenReference(shape, token, TokenKind.Dp, dimension)
                            ?: return Extent.Content
                    val size: String = styled(shape, sizeStyle(horizontal), reference)
                    return if (growsWithTexts(shape, horizontal)) Extent.Minimum(size)
                    else Extent.Token(size)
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
             * The [extent] of [shape], or the size that a copy gives it where the design has none,
             * as `then(figuresWidth?.let { Modifier.width(it) } ?: Modifier.weight(1f))`. A size
             * token, or the least one, is the default of that size: see [styled].
             */
            private fun copiedExtent(
                shape: PenpotShape,
                horizontal: Boolean,
                parent: Parent,
            ): Extent {
                val extent: Extent = extent(shape, horizontal, parent)
                val hasLeast: Boolean =
                    if (horizontal) shape.hasMinimum("layoutItemMinW", shape.minWidth)
                    else shape.hasMinimum("layoutItemMinH", shape.minHeight)
                if (extent is Extent.Token || extent is Extent.Minimum || hasLeast) return extent
                val parameter: String =
                    styleParameter(shape, sizeStyle(horizontal)) ?: return extent
                val size: String =
                    when {
                        horizontal -> "width(it)".also { imports += Imports.Width }
                        // Its texts can need more, as with a larger font
                        growsWithTexts(shape, horizontal = false) ->
                            "heightIn(min = it)".also { imports += Imports.HeightIn }
                        else -> "height(it)".also { imports += Imports.Height }
                    }
                val design: String =
                    extent.call(horizontal)?.let { "Modifier.${it.inline()}" } ?: "Modifier"
                val value = "$parameter?.let { Modifier.$size } ?: $design"
                return Extent.Copied(Call("then", listOf(Arg(null, value))))
            }

            /** [shape] has the size of its content along one axis. */
            private fun hugs(shape: PenpotShape, horizontal: Boolean): Boolean {
                val sizing: String =
                    if (horizontal) shape.horizontalSizing else shape.verticalSizing
                return when {
                    shape.type == "text" ->
                        shape.growType == "auto-width" ||
                            (!horizontal && shape.growType == "auto-height")
                    // Penpot hugs the layers of a layout: a board without one has a fixed size
                    else -> sizing == "auto" && (shape.component != null || shape.hasFlow)
                }
            }

            /**
             * The layer of each row of one line that gives way when they don't fit, so none of them
             * is cut: it takes the width that the others leave, up to its own, and its texts end
             * with an ellipsis or wrap. It is the first one with a text that wraps in some copy,
             * else the first one without a value, as an amount or a count, which stay whole, else
             * the first one. The last layer of a row already takes what the ones before it leave.
             * No layer gives way in a row that scrolls, with a layer that fills it, which does, or
             * in a row of equals: see [PenpotTextLines.areEquals].
             */
            private val yieldingLayers: Set<PenpotShape> by lazy {
                allLayers().mapNotNull(::yieldingLayer).toSet()
            }

            private fun yieldingLayer(row: PenpotShape): PenpotShape? {
                val isRow: Boolean =
                    row.layout == "flex" && row.flexDirection == "row" && row.wrap != "wrap"
                if (!isRow || row.component != null || scrolls(row)) return null
                if (row.name.trim().endsWith(ListMark) || codeCells?.board === row) return null
                val flow: List<PenpotShape> = row.children.filterNot { it.isAbsolute }
                if (flow.any { it.horizontalSizing == "fill" }) return null
                val texts: List<PenpotShape> = flow.filter {
                    hugs(it, horizontal = true) && drawsText(it)
                }
                if (PenpotTextLines.areEquals(texts.map { it.component })) return null
                fun wraps(layer: PenpotShape): Boolean =
                    if (layer.type == "text") wrapsInCopies(layer)
                    else layer.component == null && layer.children.any(::wraps)
                val yielding: PenpotShape =
                    texts.firstOrNull(::wraps)
                        ?: texts.firstOrNull { !drawsValue(it) }
                        ?: texts.firstOrNull()
                        ?: return null
                return yielding.takeIf { it !== flow.last() }
            }

            /**
             * [shape], fixed with a token along one axis, is at least that large, and grows with
             * its texts, which would be cut with a larger font: the height of a board with texts,
             * and the width too of a badge, as wide as it is high, and of the box of a number that
             * is edited, as the one of a stepper: see [holdsField]. Not one whose picture, or whose
             * layer that fills its height, has the size that the texts leave, nor a copy smaller
             * than its main with place for its texts at any font scale: see [holdsLargeTexts].
             */
            private fun growsWithTexts(shape: PenpotShape, horizontal: Boolean): Boolean {
                if (shape.type != "frame" || !drawsText(shape)) return false
                if (hasLimits(shape, horizontal = true) || hasLimits(shape, horizontal = false)) {
                    return false
                }
                val isSquare: Boolean = shape.tokens["width"] == shape.tokens["height"]
                if (horizontal && !isSquare && !holdsField(shape)) return false
                if (!horizontal && holdsLargeTexts(shape)) return false
                return boardsOf(shape).none { board ->
                    val isColumn: Boolean =
                        board.layout == "flex" && board.flexDirection == "column"
                    isPicture(board) ||
                        board.children.any { layer ->
                            isProgressFill(layer) ||
                                fillsWithPicture(layer) ||
                                (isColumn && !layer.isAbsolute && layer.verticalSizing == "fill")
                        }
                }
            }

            /**
             * [shape] is a copy smaller than its main, as a button of 40 of a main of 56, that has
             * place for its texts, of one line, with the largest font scale: its size is exact. As
             * a minimum one, a row that measures its layers first would take the one of the main.
             */
            private fun holdsLargeTexts(shape: PenpotShape): Boolean {
                val main: Double = shape.mainHeight ?: return false
                if (shape.component == null || shape === variant.root) return false
                if (shape.height >= main - SizeTolerance) return false
                return boardsOf(shape).all { board -> largeHeight(board) <= shape.height }
            }

            /** The height that [shape] needs for its texts with the largest font scale. */
            private fun largeHeight(shape: PenpotShape): Double {
                if (shape.type == "text") {
                    val style: Map<String, String> = shape.textStyles.firstOrNull().orEmpty()
                    val fontSize: Double = style["fontSize"]?.toDoubleOrNull() ?: 0.0
                    return LargestFontScale * shape.lines * fontSize * lineHeight(style)
                }
                if (shape.component != null && shape !== variant.root && !drawsText(shape))
                    return 0.0
                val flow: List<PenpotShape> = shape.children.filterNot { it.isAbsolute }
                val heights: List<Double> = flow.map(::largeHeight)
                val isColumn: Boolean = shape.layout == "flex" && shape.flexDirection == "column"
                val padding: Double = listOf("p1", "p3").sumOf { shape.padding[it] ?: 0.0 }
                return padding + if (isColumn) heights.sum() else heights.maxOrNull() ?: 0.0
            }

            /**
             * The boards that draw [shape]: itself, or the mains of its component if it is a copy.
             */
            private fun boardsOf(shape: PenpotShape): List<PenpotShape> =
                if (shape.component == null || shape === variant.root) listOf(shape)
                else componentsByName[shape.component]?.variants.orEmpty().map { it.root }

            /** [layer] is a picture without a height of its own, or a board that one fills. */
            private fun fillsWithPicture(layer: PenpotShape): Boolean {
                val hasHeight: Boolean =
                    layer.verticalSizing == "fix" && layer.tokens["height"] != null
                if (hasHeight || hugs(layer, horizontal = false)) return false
                return isPicture(layer) ||
                    boardsOf(layer).any { board ->
                        isPicture(board) || board.children.any(::fillsWithPicture)
                    }
            }

            /**
             * The size of [component] along one axis is fixed without a token, so it is its
             * caller's (see [extent]), and a copy of it with that size has to say it. One that
             * isn't generated, as it is drawn by hand, decides its own, and so does an official
             * component of Material 3, marked with `@material`, whose size is Material's.
             */
            private fun leavesSize(component: String, horizontal: Boolean): Boolean =
                componentsByName[component]
                    ?.takeIf { it.marks.material == null }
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
                    listOfNotNull(
                        fill,
                        hug,
                        hints.apply(
                            PenpotTokenHints.Kind.Size,
                            if (horizontal) shape.width else shape.height,
                            to = "its $dimension",
                        ),
                    )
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
                style["lineHeight"]?.toDoubleOrNull() ?: PenpotTextLines.DefaultLineHeight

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
             * The copies that draw [shape] on several lines, in any variant where it grows as in
             * this one: the variants of a checkbox wrap its label together, but the one line of an
             * overline doesn't follow a hint whose main already wraps.
             */
            private fun wrappedCopies(shape: PenpotShape): List<PenpotWrappedText> {
                fun texts(board: PenpotShape): List<PenpotShape> =
                    board.children.flatMap {
                        if (it.type == "text") listOf(it) else texts(it)
                    }
                return wrappedTexts[component.name].orEmpty().filter { copy ->
                    copy.layer == shape.name.trim() &&
                        component.variants
                            .filter { it.properties == copy.properties }
                            .flatMap { texts(it.root) }
                            .any { it.name.trim() == copy.layer && it.growType == shape.growType }
                }
            }

            /**
             * A copy of the component draws [shape], of auto width, on several lines, or its main.
             */
            private fun wrapsInCopies(shape: PenpotShape): Boolean =
                shape.type == "text" &&
                    shape.growType == "auto-width" &&
                    (shape.lines > 1 || wrappedCopies(shape).isNotEmpty())

            /**
             * Why [shape], as wide as its text in the main, can't wrap as its copies do, and what
             * to do in Penpot, or null if it can: a board around it is in a row that scrolls, or
             * where another layer has the width that it leaves, which it would take whole. A board
             * with a width of its own bounds it, and a layer that gives way in its row (see
             * [yieldingLayers]) takes only what the others leave.
             */
            private fun oneLineReason(shape: PenpotShape, board: PenpotShape?): String? {
                if (hasOnlyOneLine(shape, board) && !grows(board)) return tightBoard(board)
                var layer: PenpotShape = shape
                while (true) {
                    val row: PenpotShape = boardOf(layer) ?: return null
                    val hasOwnWidth: Boolean =
                        layer !== shape && layer.horizontalSizing == "fix" && row.hasFlow
                    if (hasOwnWidth || row.layout == "grid" || layer.isAbsolute) return null
                    if (row.layout == "flex" && row.flexDirection == "row" && row.wrap != "wrap") {
                        if (scrolls(row)) {
                            return "${row.what()} scrolls its layers, which gives it no width: " +
                                "make the text of the copy hug"
                        }
                        if (layer.horizontalSizing == "fill") return null
                        val other: PenpotShape? =
                            row.children.firstOrNull { other ->
                                other !== layer &&
                                    !other.isAbsolute &&
                                    (other.horizontalSizing == "fill" || other in yieldingLayers)
                            }
                        if (other != null) {
                            return "it would take the width of ${other.what()} in ${row.what()}: " +
                                "make ${layer.what()} fill the width of its row in the main" +
                                if (layer === shape) ", with auto height" else ""
                        }
                    }
                    layer = row
                }
            }

            /** The height of [board] grows with its texts: see [growsWithTexts]. */
            private fun grows(board: PenpotShape?): Boolean =
                board != null && growsWithTexts(board, horizontal = false)

            private fun tightBoard(board: PenpotShape?): String =
                "${board?.what() ?: "its board"} has the height of one line: make it hug, or " +
                    "shorten the text of the copy"

            /**
             * A text of [lines] in this variant that its main or a copy of it draws on more is a
             * [PenpotComponentRule.Sizes] problem, as the code would cut it, for that [reason].
             */
            private fun checkCut(shape: PenpotShape, lines: Int, reason: String) {
                val copy: PenpotWrappedText = mostLines(shape)
                if (copy.lines <= lines) return
                problem(
                    PenpotComponentRule.Sizes,
                    "${shape.what()} is cut to $lines ${if (lines == 1) "line" else "lines"}, " +
                        "and it has ${copy.lines} in `${copy.place}`: $reason",
                )
            }

            /** The copy of this variant that draws [shape] on the most lines, or its main. */
            private fun mostLines(shape: PenpotShape): PenpotWrappedText {
                val main =
                    PenpotWrappedText(
                        component = component.name,
                        properties = variant.properties,
                        layer = shape.name,
                        lines = shape.lines,
                        place = component.name,
                    )
                val copies: List<PenpotWrappedText> =
                    wrappedCopies(shape).filter {
                        it.properties == variant.properties
                    }
                return (copies + main).maxBy { it.lines }
            }

            /**
             * The most lines of [shape] before its ellipsis that a mark says, as `@lines: 2` in its
             * name, or in the annotation, with the name of the text if it has several ones; null
             * without a mark.
             */
            private fun markedLines(shape: PenpotShape): Int? =
                shape.maxLines
                    ?: marks.maxLines.firstOrNull { it.layer == shape.name.trim() }?.count
                    ?: marks.maxLines.firstOrNull { it.layer == null }?.count

            /**
             * A copy says the most lines of [shape] with `@lines` in its name, by its name or as
             * the only text of the component, so they are a parameter.
             */
            private fun isLimitedByCopies(shape: PenpotShape): Boolean {
                val layers: Set<String?> = limitedTexts[component.name].orEmpty()
                return shape.name.trim() in layers ||
                    (null in layers && allLayers().count { it.type == "text" } == 1)
            }

            /**
             * How a text takes its lines, so none is cut in silence, and what `maxLines` is:
             * - The lines of an `@lines` mark, with an ellipsis: see [markedLines].
             * - One of auto width is one line, with an ellipsis where it doesn't fit, unless a
             *   maximum width, its line breaks or a copy that draws it on several lines wrap it, as
             *   a label in a narrow screen: see [oneLineReason].
             * - One of auto height wraps in all the lines it needs, unless its [board]
             *   [hasOnlyOneLine]: then it is one line with an ellipsis.
             * - A fixed one has an ellipsis at its [fixedLines].
             *
             * They are a parameter, as `titleMaxLines`, if a copy says others.
             */
            private fun lineArguments(
                shape: PenpotShape,
                parent: Parent,
                board: PenpotShape?,
            ): List<Arg> {
                // One that gets smaller to fit is on one line, unless its mark says more
                val marked: Int? = markedLines(shape) ?: if (shrinkOf(shape) != null) 1 else null
                val isLimited: Boolean = isLimitedByCopies(shape)
                val lines: Int? = marked ?: designLines(shape, parent, board, checks = !isLimited)
                val maxLines: String =
                    if (!isLimited) lines?.toString() ?: return emptyList()
                    else {
                        val name: String =
                            param(
                                shape,
                                type = "Int",
                                kind = ParamKind.Style,
                                doc =
                                    "the most lines of `${shape.name.trim()}`, which ends with an " +
                                        "ellipsis if it has more, the design's by default.",
                                name = "${shape.name.trim()} max lines",
                                checkLayerName = false,
                            ) ?: return emptyList()
                        paramDefaults[name] = lines?.toString() ?: "Int.MAX_VALUE"
                        name
                    }
                imports += Imports.TextOverflow
                return listOf(Arg("maxLines", maxLines), Arg("overflow", "TextOverflow.Ellipsis"))
            }

            /**
             * The most lines of a text by how it grows in Penpot, or null for one that wraps in all
             * the ones it needs. With [checks], a text that has more in a copy is a problem.
             */
            private fun designLines(
                shape: PenpotShape,
                parent: Parent,
                board: PenpotShape?,
                checks: Boolean,
            ): Int? {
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
                        when {
                            shape.maxWidth != null -> null
                            !wrapsInCopies(shape) -> 1
                            else -> {
                                val reason: String? = oneLineReason(shape, board)
                                if (reason != null && checks) checkCut(shape, lines = 1, reason)
                                if (reason == null) null else 1
                            }
                        }
                    }
                    "fixed" ->
                        fixedLines(shape)?.also { lines ->
                            val most: Int = mostLines(shape).lines
                            if (checks)
                                checkCut(
                                    shape,
                                    lines,
                                    "its main has a fixed height, which cuts it with an " +
                                        "ellipsis: set the main to auto height, the copy to " +
                                        "the height of the main, or write `" +
                                        PenpotMarks.linesMark(most, shape.name.trim()) +
                                        "` in the name of the copy",
                                )
                        }
                    else ->
                        when {
                            !hasOnlyOneLine(shape, board) -> null
                            grows(board) -> if (mostLines(shape).lines > 1) null else 1
                            else -> {
                                if (checks) checkCut(shape, lines = 1, tightBoard(board))
                                1
                            }
                        }
                }
            }

            /**
             * The alignment of a layer in a board without layout, or with an absolute position in
             * one with it, as `Alignment.TopEnd`, or null at the top start. It comes only from its
             * Penpot constraints, as Penpot resizes it: the edge of each one, where it is at no
             * distance, its center, or both edges, which it fills. Any other place is a
             * [PenpotComponentRule.Layout] problem, as a distance needs a token, which only the
             * padding of a layout has: see also [outset].
             */
            private fun boxAlignment(shape: PenpotShape, parent: PenpotShape): String? {
                val axes: List<AxisPlacement> =
                    listOf(
                        axisPlacement(shape, parent, horizontal = true),
                        axisPlacement(shape, parent, horizontal = false),
                    )
                val distances: List<Distance> =
                    axes
                        .zip(listOf(true, false).map { outset(shape, parent, horizontal = it) })
                        .filter { (axis, outset) -> axis.constraint == null && outset.isEmpty() }
                        .flatMap { (axis) -> axis.distances }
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
                            val paddings: List<String> =
                                PaddingSides.filter { shape.tokens[it] != null }
                                    .mapNotNull { shape.padding[it]?.format() }
                                    .distinct()
                            // A layer has no token for its place, so its padding is the one of it
                            "move it to the edge, or make it stick out as much as one of its " +
                                "paddings with a token" +
                                if (paddings.isEmpty()) ""
                                else
                                    ", which ${if (paddings.size == 1) "is" else "are"} " +
                                        paddings.joinToString(" and ")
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
                                    hints.apply(PenpotTokenHints.Kind.Spacing, value)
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
                            "${shape.prefix()}the gap ${gapValue.format()} has no token: " +
                                hints.apply(PenpotTokenHints.Kind.Spacing, gapValue)
                        } ?: return null
                // The root of a component that takes its spacing spaces its layers by it
                val gap: String? =
                    if (shape === variant.root && style.spacing != null) {
                        styleDefault("spacing") {
                            designGap ?: "0.dp".also { imports += Imports.Dp }
                        }
                        "spacing"
                    } else {
                        styleParameter(shape, PenpotLayerStyle.Spacing)?.let {
                            if (designGap == null) imports += Imports.Dp
                            "$it ?: ${designGap ?: "0.dp"}"
                        } ?: designGap
                    }
                if (gap != null && !shape.justifyContent.startsWith("space")) flowGaps[shape] = gap
                if (isEqualRow(shape, isRow)) return equalShares(gap)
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
             * If the layers of the row [shape] share all of its width, in more than two parts, with
             * nothing that a `Row` has and the layout of the shares doesn't: a layer aligned on its
             * own, or a list whose items get their width from the code that calls it.
             */
            private fun isEqualRow(shape: PenpotShape, isRow: Boolean): Boolean {
                if (!isRow || shape.justifyContent != "start" || shape.wrap == "wrap") return false
                val layers: List<PenpotShape> =
                    shape.children.filterNot { it.isAbsolute || it.isHidden }
                val isSizedList: Boolean =
                    shape.name.trim().endsWith(ListMark) &&
                        shape.children.none { it.horizontalSizing == "fix" } &&
                        PenpotSizedList(component.name, shape.name.trim()) in screenSizedLists
                return layers.size > 2 &&
                    !isSizedList &&
                    layers.all {
                        it.horizontalSizing == "fill" &&
                            it.maxWidth == null &&
                            it.alignSelf !in setOf("start", "center", "end") &&
                            kotlin.math.abs(it.width - layers.first().width) < 0.1
                    }
            }

            /** The row of the layers with equal shares, which is a function of this file. */
            private fun equalSharesRow(): String = "$functionName${EqualSharesClass}Row"

            /**
             * The arguments of the row of the layers with equal shares, with the [gap] between
             * them.
             */
            private fun equalShares(gap: String?): Arg {
                if (gap == null) imports += Imports.Dp
                imports += EqualSharesImports
                helpers += EqualShares.replace(EqualSharesClass, "$functionName$EqualSharesClass")
                return Arg("spacing", gap ?: "0.dp")
            }

            /**
             * This layer of the row [layout] without the weight that a `Row` needs to share its
             * width: the row of equal shares gives each layer its part. It is looked for in what
             * only repeats or hides the layers.
             */
            private fun Call.withoutShare(layout: String): Call {
                if (layout != equalSharesRow()) return this
                val passes: Boolean =
                    function == "repeat" ||
                        function.endsWith(".forEach") ||
                        function.endsWith(".forEachIndexed") ||
                        isCondition()
                if (passes) return copy(children = children?.map { it.withoutShare(layout) })
                return copy(
                    modifiers =
                        modifiers.filterNot { modifier ->
                            modifier.function == "weight" &&
                                modifier.arguments.map(Arg::value) == listOf("1f")
                        }
                )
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
                        "${shape.prefix()}the gap ${gapValue.format()} has no token: " +
                            hints.apply(PenpotTokenHints.Kind.Spacing, gapValue)
                    } ?: return null
                imports += Imports.Arrangement
                // Penpot stretches the lines to the board, so its layers are at its end or center
                val sizing: String? = if (isRow) shape.verticalSizing else shape.horizontalSizing
                val side: String? =
                    when (shape.alignItems.takeIf { sizing != PenpotItemSizes.Hug }) {
                        "end" -> if (isRow) "Alignment.Bottom" else "Alignment.End"
                        "center" ->
                            if (isRow) "Alignment.CenterVertically"
                            else "Alignment.CenterHorizontally"
                        else -> null
                    }
                if (side != null) imports += Imports.Alignment
                return Arg(
                    if (isRow) "verticalArrangement" else "horizontalArrangement",
                    "Arrangement.spacedBy(${listOfNotNull(gap, side).joinToString()})",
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
                            // Each layer already fills the board, so nothing is left to stretch
                            val parent: Parent = if (isRow) Parent.Row else Parent.Column
                            val areFilled: Boolean =
                                shape.alignItems == "stretch" &&
                                    shape.children
                                        .filterNot { it.isAbsolute }
                                        .all { fillsAxis(it, horizontal = !isRow, parent) }
                            if (areFilled) return null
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
                        ((shape.component == null || isImage(shape)) &&
                            shape.name in style.shapeLayers)
                if (followsRoot && style.shape) {
                    styleDefault("shape") {
                        designShape(clickedCorners())
                            ?: "RectangleShape".also { imports += Imports.RectangleShape }
                    }
                    return styled(shape, PenpotLayerStyle.Shape, "shape")
                }
                val design: String? = designShape(shape)
                return styleParameter(shape, PenpotLayerStyle.Shape)?.let {
                    if (design == null) imports += Imports.RectangleShape
                    "$it ?: ${design ?: "RectangleShape"}"
                } ?: design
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
                            "${where.prefix()}the radius ${value.format()} has no token: " +
                                hints.apply(PenpotTokenHints.Kind.Radius, value)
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
             * The blur and the opacity of a [shape], in that order: Compose's `alpha` clips the
             * layer to its bounds, so it goes inside the blur, which spreads out of them: the blur
             * of a translucent layer is the translucent blur of the layer.
             */
            private fun effects(shape: PenpotShape): List<Call> {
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
                return modifiers
            }

            /**
             * The [effects] that a [copy] has and its main doesn't, in its place, as the opacity of
             * a disabled button. The ones that its component draws can't be changed out of it.
             */
            private fun copyEffects(copy: PenpotShape): List<Call> {
                val changes: List<String> =
                    listOfNotNull(copy.mainEffects?.let { "$it of" }) +
                        copy.layerEffects.map { "$it in" }
                changes.forEach { what ->
                    problem(
                        PenpotComponentRule.Overrides,
                        "${copy.what()} changes $what `${copy.component}`, which draws it: reset " +
                            "it, or add a variant to `${copy.component}`",
                    )
                }
                return if (copy.mainEffects == null) effects(copy) else emptyList()
            }

            /**
             * The decoration of a layer, its [effects], drop shadows, fill, inner shadows and
             * border, in that order, as Penpot draws them, as each modifier draws under the next
             * ones, and [clip], the shape that it cuts its layers to. If a layer reaches a corner,
             * [isCovered], the fill and the layers are cut together, see [clipOnce].
             */
            private fun decoration(
                shape: PenpotShape,
                shapeExpression: String?,
                clip: String? = null,
                isCovered: Boolean = false,
            ): List<Call> {
                val modifiers: MutableList<Call> = effects(shape).toMutableList()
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
                val glow: PenpotGlow? = glowOf(shape)
                if (glow != null) {
                    pictureGlow(shape, glow, shapeArgument(), crops = true)?.let { modifiers += it }
                }
                if (takesShadows) {
                    // The root of a component that takes its shadows draws them
                    val (inner: List<PenpotShadow>, drop: List<PenpotShadow>) =
                        shape.shadows.partition { it.isInner }
                    if (style.shadows && glow == null) {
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
                        if (glow == null) {
                            modifiers += dropShadowsCall(outside, shapeArgument(), "$layers.drop")
                        }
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
                            glow != null -> Unit
                            outside ->
                                modifiers +=
                                    dropShadowsCall(outside, shapeArgument(), "listOf($shadow)")
                            else -> modifiers += shadowCall(inner = false, shapeArgument(), shadow)
                        }
                    }
                } else {
                    val (inner: List<PenpotShadow>, drops: List<PenpotShadow>) =
                        shape.shadows.partition { it.isInner }
                    val drop: List<PenpotShadow> = if (glow == null) drops else emptyList()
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
                val bounds: Call? = clickBounds(shape, shapeExpression)
                val together: Boolean = clip != null && isCovered
                val fill: Call? = background(shape, shapeExpression.takeIf { !together })
                if (together && clip != null && fill != null) {
                    // The border is over the fill and the layers, out of the cut
                    modifiers += border(shape, shapeExpression)
                    bounds?.let { modifiers += it }
                    modifiers += clipOnce(clip)
                    modifiers += fill
                    modifiers += innerShadows
                    return modifiers
                }
                fill?.let { modifiers += it }
                modifiers += innerShadows
                modifiers += border(shape, shapeExpression)
                bounds?.let { modifiers += it }
                if (clip != null) {
                    imports += Imports.Clip
                    modifiers += Call("clip", listOf(Arg(null, clip)))
                }
                return modifiers
            }

            /** The `@glow` of [shape], in the annotation of the main or in its name. */
            private fun glowOf(shape: PenpotShape): PenpotGlow? =
                when {
                    shape === variant.root -> marks.glow
                    shape.component != null -> PenpotMarks.ofCopy(shape.copyMarks).glow
                    else -> PenpotMarks.ofLayer(shape.layerMarks).glow
                }

            /**
             * The drop shadows of a picture, [shape], or its [glowOf], with the corners of its
             * copy.
             */
            private fun pictureShadows(
                shape: PenpotShape,
                shapeExpression: String?,
                isCropped: Boolean,
            ): List<Call> {
                val glow: PenpotGlow? = glowOf(shape)
                val drop: List<PenpotShadow> = shape.shadows.filterNot { it.isInner }
                if (glow == null && drop.isEmpty() && !hasTokenShadow(shape, inner = false)) {
                    return emptyList()
                }
                val outline: String =
                    shapeExpression ?: "RectangleShape".also { imports += Imports.RectangleShape }
                if (glow != null) {
                    return listOfNotNull(pictureGlow(shape, glow, outline, isCropped))
                }
                val shadows: String = shadowList(shape, drop, inner = false)
                return listOf(dropShadowsCall(outside = false, outline, shadows))
            }

            /**
             * The [glow] of the picture of [shape], which is itself or the only one in it, with the
             * drop shadows of the design, whose color isn't used: see [PenpotPictureGlow].
             */
            private fun pictureGlow(
                shape: PenpotShape,
                glow: PenpotGlow,
                outline: String,
                crops: Boolean,
            ): Call? {
                val mark: String = PenpotMarks.mark(PenpotMarks.Glow, glow.value)
                val what = "${shape.what()} is `$mark`"
                val drop: List<PenpotShadow> = shape.shadows.filterNot { it.isInner }
                val takesShadows: Boolean = shape === variant.root && style.shadows
                if (!takesShadows && drop.isEmpty() && !hasTokenShadow(shape, inner = false)) {
                    problem(
                        PenpotComponentRule.Annotations,
                        "$what, and it has no drop shadow, which gives the glow its offset, blur " +
                            "and opacity: add one to it, or remove the mark",
                    )
                    return null
                }
                fun pictures(layer: PenpotShape): List<PenpotShape> =
                    if (isPicture(layer)) listOf(layer)
                    else if (layer.component != null) emptyList()
                    else layer.children.flatMap(::pictures)
                val pictures: List<PenpotShape> =
                    pictures(shape).filter {
                        it !in blurredCopies &&
                            (it.component == null || it.componentKind != PenpotComponentKind.Icon)
                    }
                val picture: PenpotShape? = pictures.singleOrNull()
                if (picture == null) {
                    val found: String =
                        if (pictures.isEmpty()) "it has no picture"
                        else
                            "it has the pictures " +
                                pictures.joinToString(" and ") { "`${it.name}`" }
                    problem(
                        PenpotComponentRule.Annotations,
                        "$what, and $found: write the mark in the name of the picture that glows, " +
                            "with its shadow, or remove it",
                    )
                    return null
                }
                if (maskOf(picture) != null) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "$what, and its image, `${picture.component}`, is a mask, which the theme " +
                            "paints with one color: remove the mark, and apply a shadow token to it",
                    )
                    return null
                }
                glowPictures += picture
                if (isOptionalPicture(picture)) nullableLayers += picture
                val painter: String = painterParam(picture, ::pictureDoc) ?: return null
                val design: String = shadowList(shape, drop, inner = false, ofPicture = true)
                if (takesShadows) styleDefault("shadows") { design }
                imports += PenpotPictureGlow.Imports
                helpers += PenpotPictureGlow.RememberImageColor
                helpers += PenpotPictureGlow.helper("private", themePrefix)
                return Call(
                    PenpotPictureGlow.Function,
                    listOf(
                        Arg("image", painter),
                        Arg("shape", outline),
                        Arg(
                            "shadows",
                            if (takesShadows) "shadows"
                            else styled(shape, PenpotLayerStyle.Glow, design),
                        ),
                        Arg("reflects", "${glow == PenpotGlow.Reflection}"),
                        Arg("crops", "$crops"),
                    ),
                )
            }

            /** The edges of a layer with a background for the effects of the clicks inside it. */
            private fun clickBounds(shape: PenpotShape, shapeExpression: String?): Call? {
                if (!isAnythingClicked || !isSeen(shape)) return null
                if (shape.children.none(::mayHaveClicks)) return null
                hasClick = true
                return Call(
                    PenpotClickEffects.bounds(themePrefix),
                    listOfNotNull(shapeExpression?.let { Arg("shape", it) }),
                )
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
                if (blur.type != LayerBlur) {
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
            private fun shadow(
                shape: PenpotShape,
                layer: PenpotShadow,
                ofPicture: Boolean = false,
            ): String? {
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
                if (ofPicture) {
                    imports += PenpotPictureGlow.shadowImports(layer)
                    return PenpotPictureGlow.shadow(layer)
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
             * The ones [ofPicture] take its color, so they are without the one of the design.
             */
            private fun shadowList(
                shape: PenpotShape,
                layers: List<PenpotShadow>,
                inner: Boolean,
                tokens: Map<String, String> = shape.tokens,
                ofPicture: Boolean = false,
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
                    .mapNotNull { shadow(shape, it, ofPicture) }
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
                        // A copy can give it a color
                        fill == null ->
                            styleParameter(shape, PenpotLayerStyle.Color)?.let {
                                "color" to "$it ?: Color.Transparent"
                            }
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
                                    "${shape.prefix()}the fill $color has no token: " +
                                        hints.applyColor(color)
                                }
                                ?.let { color ->
                                    val isRoot: Boolean = shape === variant.root
                                    "color" to
                                        if (isRoot) color
                                        else
                                            styled(
                                                shape,
                                                PenpotLayerStyle.Color,
                                                stateColor(shape, layerColor(shape, color)),
                                            )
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
                            if (brush) Arg("brush", style.containerName)
                            else Arg("color", stateColor(shape, style.containerName)),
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
                val alignment: String = stroke?.text("alignment").orEmpty().ifEmpty { "inner" }
                if (alignment !in FillInsets) return shapeExpression
                // The fill shows between its dashes
                if (stroke != null && stroke.strokeStyle != "solid") return shapeExpression
                fun isOpaque(token: String?): Boolean =
                    token != null && !themes.canBeTranslucent(token)
                val border: String =
                    stateBorder(shape)
                        ?: copyBorder(shape)
                        ?: if (shape === variant.root && style.border) {
                            val colors: List<String?> =
                                component.variants.map { it.root.tokens["strokeColor"] } +
                                    copiesByComponent[component.name].orEmpty().map {
                                        it.overrides?.tokens?.get("strokeColor")
                                    }
                            if (colors.none(::isOpaque)) return shapeExpression
                            "border"
                        } else {
                            if (stroke == null || !isOpaque(shape.tokens["strokeColor"])) {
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
                val isOuter: Boolean = alignment == "outer"
                val shapeClass: String =
                    functionName + (if (isOuter) "Outer" else "") + FillShapeClass
                helpers +=
                    FillShape.replace(FillShapeClass, shapeClass)
                        .replace(FillInsets.getValue("inner"), FillInsets.getValue(alignment))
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
                stateBorder(shape)?.let {
                    return listOf(borderHelper("inner", it, shapeArgument()))
                }
                if (shape === variant.root && style.border) {
                    styleDefault("border") {
                        stroke?.let {
                            borderStroke(shape, it, shape.tokens, shape.strokeWidthToken)
                        } ?: "null"
                    }
                    if (stroke != null && stroke.isInnerDashes) {
                        imports += dashesImports(stroke) + Imports.BorderStroke
                        helpers += dashes(stroke).ofBorder()
                        return listOf(
                            Call(
                                "${stroke.strokeStyle}Border",
                                listOf(Arg(null, "border"), Arg(null, shapeArgument())),
                            )
                        )
                    }
                    return listOf(borderHelper(alignment, "border", shapeArgument()))
                }
                copyBorder(shape)?.let {
                    return listOf(borderHelper(alignment, it, shapeArgument()))
                }
                if (stroke == null) return emptyList()
                stroke.child(PenpotSideBorder.Key)?.let { sides ->
                    return listOfNotNull(sideBorder(shape, stroke, sides, alignment))
                }
                val strokeStyle: String = stroke.strokeStyle
                if (strokeStyle in DashStyles) {
                    if (alignment != "inner") {
                        problem(
                            PenpotComponentRule.Unsupported,
                            "${shape.prefix()}the $strokeStyle stroke is `$alignment`: align it inside",
                        )
                        return emptyList()
                    }
                    val (width: String, color: String) =
                        strokeTokens(shape, stroke, shape.tokens, shape.strokeWidthToken)
                            ?: return emptyList()
                    imports += dashesImports(stroke)
                    val helper: String = dashes(stroke)
                    val helperOrNone: String = helper.orNoneAtZero()
                    if (canBeHairline(shape.strokeWidthToken)) {
                        helpers -= helper
                        helpers += helperOrNone
                    } else if (helperOrNone !in helpers) {
                        helpers += helper
                    }
                    return listOf(
                        Call(
                            "${strokeStyle}Border",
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

            /** The `sideBorder(color = …, bottom = …)` of a stroke of some [sides] of [shape]. */
            private fun sideBorder(
                shape: PenpotShape,
                stroke: JsonObject,
                sides: JsonObject,
                alignment: String,
            ): Call? {
                val isSquare: Boolean = shape.radius.values.all { it == 0.0 }
                val isSolid: Boolean = stroke.text("style").ifEmpty { "solid" } == "solid"
                if (alignment != "inner" || !isSolid || !isSquare) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}its stroke has another width at each side: make it " +
                            "solid, inside and with square corners, or give the four sides one " +
                            "width",
                    )
                    return null
                }
                val color: String =
                    tokenReference(
                        shape,
                        shape.tokens["strokeColor"],
                        TokenKind.Color,
                        "strokeColor",
                    ) {
                        "${shape.prefix()}the stroke ${stroke.text("color")} has no token: " +
                            hints.applyColor(stroke.text("color"))
                    } ?: return null
                val widths: List<Arg> =
                    PenpotSideBorder.drawn(sides).map { (key, width) ->
                        val side: String = PenpotSideBorder.Sides.getValue(key)
                        val token: String =
                            tokenReference(shape, shape.tokens[key], TokenKind.Dp, key) {
                                "${shape.prefix()}the stroke width ${width.format()} at its $side " +
                                    "has no token: " +
                                    hints.apply(PenpotTokenHints.Kind.Border, width)
                            } ?: return null
                        Arg(side, token)
                    }
                imports += PenpotSideBorder.Imports
                helpers += PenpotSideBorder.modifier("sideBorder", "private")
                return Call("sideBorder", listOf(Arg("color", color)) + widths)
            }

            /**
             * The border of [shape] if a copy changes it, over the one of the design; else null.
             */
            private fun copyBorder(shape: PenpotShape): String? {
                val parameter: String =
                    styleParameter(shape, PenpotLayerStyle.Border) ?: return null
                val stroke: JsonObject = shape.strokes.singleOrNull() ?: return parameter
                val design: String =
                    borderStroke(shape, stroke, shape.tokens, shape.strokeWidthToken)
                        ?: return parameter
                return "$parameter ?: $design"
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

            /**
             * `BorderStroke(width, color)` of a stroke, with its tokens. One that isn't solid is
             * only the border of a root, which draws its dashes, or of a copy of it.
             */
            private fun borderStroke(
                shape: PenpotShape,
                stroke: JsonObject,
                tokens: Map<String, String>,
                widthToken: String?,
            ): String? {
                val strokeStyle: String = stroke.strokeStyle
                val isDrawn: Boolean =
                    shape.component != null ||
                        shape === variant.root && style.border && stroke.isInnerDashes
                if (strokeStyle != "solid" && !isDrawn) {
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
                val strokeStyle: String = stroke.strokeStyle
                if (stroke.containsKey("gradient")) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}its stroke is a gradient, which is not supported: apply a " +
                            "color token to it",
                    )
                    return null
                }
                if (strokeStyle !in setOf("solid", "dashed", "dotted")) {
                    problem(
                        PenpotComponentRule.Unsupported,
                        "${shape.prefix()}the stroke is `$strokeStyle`, and only solid, dashed " +
                            "and dotted ones are supported: use one of them",
                    )
                }
                val width: Double = (stroke["width"] as? JsonPrimitive)?.doubleOrNull ?: 1.0
                val color: String? =
                    tokenReference(shape, tokens["strokeColor"], TokenKind.Color, "strokeColor") {
                        "${shape.prefix()}the stroke ${stroke.text("color")} has no token: " +
                            hints.applyColor(stroke.text("color"))
                    }
                val widthReference: String? =
                    tokenReference(shape, widthToken, TokenKind.Dp, "strokeWidth") {
                        "${shape.prefix()}the stroke width ${width.format()} has no token: " +
                            hints.apply(PenpotTokenHints.Kind.Border, width)
                    }
                if (color == null || widthReference == null) return null
                return widthReference to color
            }

            /**
             * A click, with the effects of [PenpotClickEffects] in the corners of
             * [shapeExpression]. A component marked as `@clickable` calls a nullable lambda, and it
             * isn't clickable without it: `combinedClickable`, `selectable` for one of several, as
             * a tab, or `toggleable` for one that is on or off, with the role of the mark for
             * accessibility and the parameters of Compose. A layer inside with a click interaction
             * in Penpot is `clickable`. It goes before the decoration of the layer, whose clip
             * would cut the effects.
             */
            private fun click(shape: PenpotShape, shapeExpression: String?): List<Call> {
                if (shape !== variant.root) return layerClick(shape, shapeExpression)
                val clickable: PenpotClickable = variant.marks.clickable ?: return emptyList()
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
                        ?.let { if (isDisabled) "false" else it } ?: return emptyList()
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
                        clickable.isToggleable -> Arg("value", selectedOf(variant).orEmpty())
                        clickable.isSelectable -> Arg("selected", selectedOf(variant).orEmpty())
                        else -> null
                    }
                val rises: Boolean = rises(component.variants.map { it.root }, clickable)
                val source: String =
                    if (!rises) interactionSource
                    else "clickSource".also { clickSources[it] = "$interactionSource ?: " }
                val arguments: List<Arg> =
                    listOfNotNull(state, Arg("enabled", enabled), role) +
                        options +
                        Arg("interactionSource", source) +
                        Arg("indication", ClickEffectsName) +
                        Arg(if (clickable.isToggleable) "onValueChange" else "onClick", lambda)
                val call: Call =
                    clickCall(
                        shape = shape,
                        shapeExpression = shapeExpression,
                        isRow =
                            clickable.isToggleable ||
                                clickable.isSelectable ||
                                component.variants.none { it.root.horizontalSizing == "auto" },
                        rises = rises,
                        enabled = enabled,
                        source = interactionSource,
                        click = Call(function, arguments),
                        lambda = lambda,
                    )
                return listOfNotNull(
                    accessibleName(shape),
                    call,
                    rise(source, enabled, shapeExpression).takeIf { rises },
                )
            }

            /**
             * A layer of a component with a click interaction in Penpot, a button, or with
             * `@clickable` in its name, as `minus @clickable: button`.
             */
            private fun layerClick(shape: PenpotShape, shapeExpression: String?): List<Call> {
                val clicked: PenpotClickable = shape.clicked ?: return emptyList()
                val lambda: String =
                    param(
                        shape,
                        type = "() -> Unit",
                        kind = ParamKind.Click,
                        doc = "called on a click on `${shape.name}`.",
                        name = "on ${shape.name} click",
                    ) ?: return emptyList()
                imports += Imports.Clickable
                val role: Arg? =
                    clicked.role?.let {
                        imports += Imports.Role
                        Arg("role", "Role.$it")
                    }
                val rises: Boolean = rises(counterparts(shape), clicked)
                val source: String =
                    if (!rises) "null"
                    else "${shape.name} click source".toCamelName().also { clickSources[it] = "" }
                val enabled: String = (!isDisabled).toString()
                val call: Call =
                    clickCall(
                        shape = shape,
                        shapeExpression = shapeExpression,
                        isRow = shape.horizontalSizing != "auto",
                        rises = rises,
                        enabled = enabled,
                        source = null,
                        click =
                            Call(
                                "clickable",
                                listOfNotNull(
                                    Arg("enabled", enabled),
                                    role,
                                    Arg("interactionSource", source),
                                    Arg("indication", ClickEffectsName),
                                    Arg("onClick", lambda),
                                ),
                            ),
                    )
                return listOfNotNull(
                    notFocusable(shape),
                    clickSpaces[shape],
                    accessibleName(shape),
                    call,
                    rise(source, enabled, shapeExpression).takeIf { rises },
                )
            }

            /**
             * What a clicked [shape] is for who can't see it, a parameter if a variant draws it
             * without words, as an arrow: see [PenpotAccessibleNames].
             */
            private fun accessibleName(shape: PenpotShape): Call? {
                val isRoot: Boolean = shape === variant.root
                val same: List<PenpotShape> =
                    if (isRoot) component.variants.map { it.root }
                    else
                        component.variants
                            .flatMap { layers(it.root) }
                            .filter { it.component == null && it.name == shape.name }
                val isMarked: Boolean = isRoot && marks.accessibleName != null
                if (!isMarked && same.all(::drawsWords)) return null
                val name: String =
                    behavior(
                        shape = shape,
                        name = PenpotAccessibleNames.parameter(shape.name.takeIf { !isRoot }),
                        type = "String?",
                        default = "null",
                        doc = PenpotAccessibleNames.doc(shape.name.takeIf { !isRoot }),
                    ) ?: return null
                helpers += PenpotAccessibleNames.Helper
                imports += PenpotAccessibleNames.Imports
                return Call(PenpotAccessibleNames.Function, listOf(Arg(null, name)))
            }

            /** The variant is a disabled one, as `state=disabled`, so its clicks do nothing. */
            private val isDisabled: Boolean =
                variant.properties.values.any { it.trim().equals("disabled", ignoreCase = true) }

            /**
             * The [click] on [shape] with its effects: what they cover, and the colors under and
             * over them. With a [lambda] it is only clicked if it isn't null, and else it still has
             * the effects of its [source], as the ones of a calendar whose column is clicked.
             */
            private fun clickCall(
                shape: PenpotShape,
                shapeExpression: String?,
                isRow: Boolean,
                rises: Boolean,
                enabled: String,
                source: String?,
                click: Call,
                lambda: String? = null,
            ): Call {
                hasClick = true
                val same: List<PenpotShape> = counterparts(shape)
                val look: PenpotClickEffects.Look = clickLook(same)
                val kind: PenpotClickEffects.Kind = look.kind
                val corners: String =
                    when {
                        kind == PenpotClickEffects.Kind.Circle -> "null"
                        // A row without corners of its own has the ones of the effects
                        kind == PenpotClickEffects.Kind.Around -> shapeExpression ?: "null"
                        shapeExpression != null -> shapeExpression
                        same.any(::isPainted) ->
                            designShape(clickedCorners(shape))
                                ?: "RectangleShape".also { imports += Imports.RectangleShape }
                        else -> "null"
                    }
                val code: String = buildString {
                    appendLine("{ $ClickEffectsName ->")
                    if (lambda != null) {
                        appendLine("            if ($lambda == null) null")
                        appendLine("            else")
                    }
                    val indent: String = if (lambda != null) "                " else "            "
                    appendLine("${indent}Modifier.${click.function}(")
                    click.arguments.forEach { appendLine("$indent    ${it.inline()},") }
                    appendLine("$indent)")
                    append("        }")
                }
                val effects =
                    Call(
                        function = PenpotClickEffects.click(themePrefix),
                        arguments =
                            listOfNotNull(
                                Arg("enabled", enabled),
                                Arg("kind", PenpotClickEffects.kind(themePrefix, kind)),
                                Arg("content", clickContent(shape)),
                                Arg("container", clickContainer(shape)),
                                Arg("shape", corners),
                                Arg("isRow", "true").takeIf {
                                    isRow && kind == PenpotClickEffects.Kind.Around
                                },
                                *look.flags.map { Arg(it, "true") }.toTypedArray(),
                                Arg("rises", "true").takeIf { rises },
                                source?.let { Arg("source", it) },
                                // A branch of a `when` with braces would be a block
                                Arg("click", if (sealed == null) code else "($code)"),
                            ),
                        isBlock = true,
                    )
                return Call("then", listOf(Arg(null, call = effects)))
            }

            /** The shadow of a button that rises on a hover, under its background. */
            private fun rise(source: String, enabled: String, shapeExpression: String?): Call =
                Call(
                    "then",
                    listOf(
                        Arg(
                            null,
                            call =
                                Call(
                                    PenpotClickEffects.rise(themePrefix),
                                    listOf(
                                        Arg(null, source),
                                        Arg("enabled", enabled),
                                        Arg(
                                            "shape",
                                            shapeExpression
                                                ?: "RectangleShape"
                                                    .also {
                                                        imports += Imports.RectangleShape
                                                    },
                                        ),
                                    ),
                                ),
                        )
                    ),
                )

            /**
             * If the clicked [layers], the ones of each variant, are a button with a solid fill
             * that stands out of the surface and no stroke, which rises on a hover: a shade over
             * its color wouldn't be seen. One that has a selected state is an option, and one with
             * almost the color of the surface, as a chip, shows the shade as the other layers.
             */
            private fun rises(layers: List<PenpotShape>, clickable: PenpotClickable): Boolean =
                clickable == PenpotClickable.Button &&
                    selectedValues == null &&
                    layers.all { layer ->
                        val fill: String? = layer.tokens["fill"]
                        layer.strokes.isEmpty() &&
                            layer.fills.none { it.containsKey("gradient") } &&
                            fill != null &&
                            !themes.canBeTranslucent(fill) &&
                            standsOut(fill)
                    }

            /** The color token [fill] is seen over the surface in every theme. */
            private fun standsOut(fill: String): Boolean {
                val surface: String = PenpotClickEffects.Token.Backdrop.token
                val contrast: Double = themes.contrast(fill, surface) ?: return true
                return contrast >= FilledContrast
            }

            /** [shape] in each variant that only differs in its state, by its name. */
            private fun counterparts(shape: PenpotShape): List<PenpotShape> =
                if (shape === variant.root) stateVariants(component, variant).map { it.root }
                else
                    stateVariants(component, variant)
                        .flatMap { layers(it.root) }
                        .filter { it.component == null && it.name == shape.name }
                        .ifEmpty { listOf(shape) }

            /**
             * The layer whose corners the effects of a click on [shape] have: its own ones, or the
             * ones of its most similar variant that has them, first a selected one, as the option
             * of a menu that only has a background once it is selected.
             */
            private fun clickedCorners(shape: PenpotShape = variant.root): PenpotShape {
                val isClicked: Boolean =
                    if (shape === variant.root) variant.marks.clickable != null
                    else shape.clicked != null
                val isOwn: Boolean =
                    hasCorners(shape) || shape.fills.isNotEmpty() || shape.strokes.isNotEmpty()
                if (!isClicked || isOwn) return shape
                return component.variants
                    .flatMap { other ->
                        val layers: List<PenpotShape> =
                            if (shape === variant.root) listOf(other.root)
                            else layers(other.root).filter { it.name == shape.name }
                        layers.filter(::hasCorners).map { other to it }
                    }
                    .maxByOrNull { (other, _) ->
                        val same: Int =
                            other.properties.count { (key, value) ->
                                variant.properties[key] == value
                            }
                        same * 2 + if (isSelected(other)) 1 else 0
                    }
                    ?.second ?: shape
            }

            /**
             * The color of the content of a clicked [shape], which is the one of its effects: the
             * one of its largest text, or of its first icon.
             */
            private fun clickContent(shape: PenpotShape): String {
                fun inside(layer: PenpotShape): List<PenpotShape> =
                    if (layer.isHidden) emptyList()
                    else listOf(layer) + layer.children.flatMap(::inside)
                val layers: List<PenpotShape> = inside(shape)
                fun PenpotShape.number(key: String): Double =
                    textStyles.firstOrNull()?.get(key)?.toDoubleOrNull() ?: 0.0
                val text: PenpotShape? =
                    layers
                        .filter { it.type == "text" && it.component == null }
                        .filter { it.tokens["fill"] != null }
                        .sortedWith(
                            compareByDescending<PenpotShape> { it.number("fontSize") }
                                .thenByDescending { it.number("fontWeight") }
                        )
                        .firstOrNull()
                val icon: PenpotShape? = layers.firstOrNull {
                    it.componentKind == PenpotComponentKind.Icon &&
                        it.colors.singleOrNull()?.startsWith("#") == false
                }
                val (layer: PenpotShape, token: String) =
                    text?.let { it to it.tokens.getValue("fill") }
                        ?: icon?.let { it to it.colors.single() }
                        ?: (shape to OnSurface)
                if (layer === shape && layer.type != "text" && layer.component == null) {
                    imports += Imports.Color
                    return if (OnSurface in tokensByName) themeReference(OnSurface)
                    else "Color.Unspecified"
                }
                val color: String =
                    tokenReference(layer, token, TokenKind.Color, "fill")
                        ?: return "Color.Unspecified"
                return layerColor(layer, color)
            }

            /** The color of the background of a clicked [shape], under its effects. */
            private fun clickContainer(shape: PenpotShape): String {
                if (shape === variant.root && style.container == "Color") return "containerColor"
                imports += Imports.Color
                val fill: String? = shape.tokens["fill"].takeIf { shape.type != "text" }
                return when {
                    shape.component != null || shape.fills.isEmpty() -> "Color.Transparent"
                    fill == null || shape.fills.any { it.containsKey("gradient") } ->
                        "Color.Unspecified"
                    else ->
                        tokenReference(shape, fill, TokenKind.Color, "fill")?.let {
                            layerColor(shape, it)
                        } ?: "Color.Unspecified"
                }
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
                if (kind == TokenKind.Color && marks.calendar == PenpotCalendarView.Month) {
                    PenpotMonthTokens.of(tokenName)?.let {
                        return monthReference(shape, it)
                    }
                }
                return themeReference(tokenName)
            }

            /** How the card reads a color that changes with the month: see [monthColors]. */
            private fun monthReference(shape: PenpotShape, tokens: PenpotMonthTokens): String? {
                val missing: List<String> = tokens.names.filter { tokensByName[it] == null }
                if (missing.isNotEmpty()) {
                    problem(
                        PenpotComponentRule.Tokens,
                        "${shape.prefix()}its color is the one of a month, `${tokens.pattern}`, " +
                            "but there is no ${missing.joinToString(" nor ") { "`$it`" }}: add it",
                    )
                    return null
                }
                val folder: String = monthColors ?: tokens.folder.also { monthColors = it }
                if (folder != tokens.folder || monthColorsType(folder) == null) {
                    problem(
                        PenpotComponentRule.Tokens,
                        if (folder != tokens.folder) {
                            "${shape.prefix()}its color is one of the months of " +
                                "`${tokens.folder}`, and others are of `$folder`: use one folder"
                        } else {
                            "${shape.prefix()}its color is the one of a month, " +
                                "`${tokens.pattern}`, but the folders of `$folder` don't have " +
                                "the same color tokens: give them all the same ones"
                        },
                    )
                    return null
                }
                return "${PenpotCalendarCode.MonthColors}.${tokens.name.toCamelName()}"
            }

            private fun themeReference(tokenName: String): String =
                "$theme.${PenpotTokenFolder.path(tokenName)}"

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

    /**
     * The row of layers with equal shares of its width. Penpot rounds each edge of the parts, and a
     * `Row` each size, so its last part would end some pixels before the edge.
     */
    private val EqualShares: String =
        """
        |/**
        | * A row whose layers share its width in equal parts, with [spacing] between them. Each edge
        | * is rounded to a pixel on its own, as Penpot does, so the parts can differ by a pixel and
        | * the last one ends at the edge of the row.
        | */
        |@Composable
        |private fun EqualSharesRow(
        |    spacing: Dp,
        |    modifier: Modifier = Modifier,
        |    verticalAlignment: Alignment.Vertical = Alignment.Top,
        |    content: @Composable () -> Unit,
        |) {
        |    Layout(
        |        content = content,
        |        modifier = modifier,
        |        measurePolicy = EqualSharesPolicy(spacing, verticalAlignment),
        |    )
        |}
        |
        |private data class EqualSharesPolicy(
        |    val spacing: Dp,
        |    val verticalAlignment: Alignment.Vertical,
        |) : MeasurePolicy {
        |
        |    override fun MeasureScope.measure(
        |        measurables: List<Measurable>,
        |        constraints: Constraints,
        |    ): MeasureResult {
        |        val gap: Float = spacing.toPx()
        |        // Without a width to share, each part is as wide as its widest layer
        |        val total: Int =
        |            if (constraints.hasBoundedWidth) constraints.maxWidth
        |            else contentWidth(measurables, gap) { it.maxIntrinsicWidth(constraints.maxHeight) }
        |        val placeables: List<Placeable> =
        |            measurables.mapIndexed { index, measurable ->
        |                val (start: Int, end: Int) = edges(index, measurables.size, total, gap)
        |                val width: Int = (end - start).coerceAtLeast(0)
        |                measurable.measure(
        |                    Constraints(
        |                        minWidth = width,
        |                        maxWidth = width,
        |                        maxHeight = constraints.maxHeight,
        |                    )
        |                )
        |            }
        |        val height: Int =
        |            (placeables.maxOfOrNull { it.height } ?: 0)
        |                .coerceIn(constraints.minHeight, constraints.maxHeight)
        |        return layout(total.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
        |            placeables.forEachIndexed { index, placeable ->
        |                val (start: Int, _) = edges(index, placeables.size, total, gap)
        |                placeable.placeRelative(start, verticalAlignment.align(placeable.height, height))
        |            }
        |        }
        |    }
        |
        |    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        |        measurables: List<IntrinsicMeasurable>,
        |        height: Int,
        |    ): Int = contentWidth(measurables, spacing.toPx()) { it.minIntrinsicWidth(height) }
        |
        |    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        |        measurables: List<IntrinsicMeasurable>,
        |        height: Int,
        |    ): Int = contentWidth(measurables, spacing.toPx()) { it.maxIntrinsicWidth(height) }
        |
        |    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        |        measurables: List<IntrinsicMeasurable>,
        |        width: Int,
        |    ): Int = partsHeight(measurables, width) { part, size -> part.minIntrinsicHeight(size) }
        |
        |    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        |        measurables: List<IntrinsicMeasurable>,
        |        width: Int,
        |    ): Int = partsHeight(measurables, width) { part, size -> part.maxIntrinsicHeight(size) }
        |
        |    /** The width of the row for the widest layer in each part: [of] gives each layer's. */
        |    private fun contentWidth(
        |        measurables: List<IntrinsicMeasurable>,
        |        gap: Float,
        |        of: (IntrinsicMeasurable) -> Int,
        |    ): Int =
        |        (measurables.maxOfOrNull(of) ?: 0) * measurables.size +
        |            (gap * (measurables.size - 1).coerceAtLeast(0)).roundToInt()
        |
        |    /** The height of the row for the tallest layer in a part of [width]: [of] gives each layer's. */
        |    private fun IntrinsicMeasureScope.partsHeight(
        |        measurables: List<IntrinsicMeasurable>,
        |        width: Int,
        |        of: (IntrinsicMeasurable, Int) -> Int,
        |    ): Int {
        |        val gap: Float = spacing.toPx()
        |        return measurables
        |            .mapIndexed { index, measurable ->
        |                val (start: Int, end: Int) = edges(index, measurables.size, width, gap)
        |                of(measurable, (end - start).coerceAtLeast(0))
        |            }
        |            .maxOrNull() ?: 0
        |    }
        |
        |    /** The edges of the part [index] of [count] in [total] pixels, each one rounded alone. */
        |    private fun edges(index: Int, count: Int, total: Int, gap: Float): Pair<Int, Int> {
        |        val step: Double = (total + gap.toDouble()) / count.coerceAtLeast(1)
        |        val start: Int = (index * step).roundToInt()
        |        val end: Int = ((index + 1) * step - gap).roundToInt()
        |        return start to end
        |    }
        |}
        |"""
            .trimMargin()

    private val EqualSharesClass: String = "EqualShares"

    private val EqualSharesImports: List<String> =
        listOf(
            "androidx.compose.runtime.Composable",
            "androidx.compose.ui.Alignment",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.layout.IntrinsicMeasurable",
            "androidx.compose.ui.layout.IntrinsicMeasureScope",
            "androidx.compose.ui.layout.Layout",
            "androidx.compose.ui.layout.Measurable",
            "androidx.compose.ui.layout.MeasurePolicy",
            "androidx.compose.ui.layout.MeasureResult",
            "androidx.compose.ui.layout.MeasureScope",
            "androidx.compose.ui.layout.Placeable",
            "androidx.compose.ui.unit.Constraints",
            "androidx.compose.ui.unit.Dp",
            "kotlin.math.roundToInt",
        )

    /** The shape of a fill under an inner or an outer border. */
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

    /** How far in the middle of a border is, by its alignment: an outer one is out of the shape. */
    private val FillInsets: Map<String, String> =
        mapOf(
            "inner" to "val inset = with(density) { border.width.toPx() } / 2f",
            "outer" to "val inset = -with(density) { border.width.toPx() } / 2f",
        )

    /** Draws a layer out of its board: see `outset` of the generator. */
    private val OutsetHelper: String =
        """
        |/** Makes a layer larger than its place, which it goes out of by these sides, as in Penpot. */
        |private fun Modifier.outset(
        |    start: Dp = 0.dp,
        |    top: Dp = 0.dp,
        |    end: Dp = 0.dp,
        |    bottom: Dp = 0.dp,
        |): Modifier = layout { measurable, constraints ->
        |    val horizontal: Int = (start + end).roundToPx()
        |    val vertical: Int = (top + bottom).roundToPx()
        |    val placeable: Placeable = measurable.measure(constraints.offset(horizontal, vertical))
        |    val width: Int = (placeable.width - horizontal).coerceAtLeast(0)
        |    val height: Int = (placeable.height - vertical).coerceAtLeast(0)
        |    layout(width, height) { placeable.placeRelative(-start.roundToPx(), -top.roundToPx()) }
        |}
        |"""
            .trimMargin()

    private val PaddingSides: List<String> = listOf("p1", "p2", "p3", "p4")

    private val OutsetImports: List<String> =
        listOf(
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.layout.Placeable",
            "androidx.compose.ui.layout.layout",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.dp",
            "androidx.compose.ui.unit.offset",
        )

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
     * dashes and gaps of 10 more than the stroke, as Penpot draws them. A layer smaller than the
     * stroke, as one measured at zero before it has content, has no inside for it, so it draws
     * none.
     */
    private val DashedBorder: String =
        """
        |/** Draws a dashed inner stroke, which `border` can't. */
        |private fun Modifier.dashedBorder(width: Dp, color: Color, shape: Shape): Modifier =
        |    drawWithContent {
        |        drawContent()
        |        val stroke: Float = width.toPx()
        |        // Nothing is inside a layer smaller than its stroke
        |        if (size.width < stroke || size.height < stroke) return@drawWithContent
        |        val dash: Float = stroke + 10.dp.toPx()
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

    /**
     * [DashedBorder] or [DottedBorder] for a width that is 0 in some theme, which would be a
     * hairline.
     */
    private fun String.orNoneAtZero(): String =
        replace("    drawWithContent {", "    if (width == 0.dp) this else drawWithContent {")

    /**
     * A dotted inner stroke, as Penpot draws it: round dots as wide as twice the stroke, at the
     * width and 5 more from one to the next, of which only the half inside the outline is seen.
     */
    private val DottedBorder: String =
        """
        |/** Draws a dotted inner stroke, which `border` can't. */
        |private fun Modifier.dottedBorder(width: Dp, color: Color, shape: Shape): Modifier =
        |    drawWithContent {
        |        drawContent()
        |        val stroke: Float = width.toPx()
        |        // Nothing is inside a layer smaller than its stroke
        |        if (size.width < stroke || size.height < stroke) return@drawWithContent
        |        val outline: Outline = shape.createOutline(size, layoutDirection, this)
        |        val dots: PathEffect = PathEffect.dashPathEffect(floatArrayOf(0f, stroke + 5.dp.toPx()))
        |        clipPath(Path().apply { addOutline(outline) }) {
        |            drawOutline(
        |                outline = outline,
        |                color = color,
        |                style = Stroke(width = stroke * 2, cap = StrokeCap.Round, pathEffect = dots),
        |            )
        |        }
        |    }
        |"""
            .trimMargin()

    private val DashStyles: Set<String> = setOf("dashed", "dotted")

    private val JsonObject.strokeStyle: String
        get() = text("style").ifEmpty { "solid" }

    /** The stroke has dashes or dots inside the outline, the ones that a helper draws. */
    private val JsonObject.isInnerDashes: Boolean
        get() = strokeStyle in DashStyles && text("alignment").ifEmpty { "inner" } == "inner"

    /** The helper that draws the dashes of a [stroke]. */
    private fun dashes(stroke: JsonObject): String =
        if (stroke.strokeStyle == "dotted") DottedBorder else DashedBorder

    private fun dashesImports(stroke: JsonObject): List<String> =
        if (stroke.strokeStyle == "dotted") DottedBorderImports else DashedBorderImports

    /** [DashedBorder] or [DottedBorder] with the `border` that a root takes. */
    private fun String.ofBorder(): String =
        replace("(width: Dp, color: Color, shape: Shape)", "(border: BorderStroke?, shape: Shape)")
            .replace("    drawWithContent {", "    if (border == null) this else drawWithContent {")
            .replace("width.toPx()", "border.width.toPx()")
            .replace("color = color", "brush = border.brush")

    private val DottedBorderImports: List<String> =
        listOf(
            "androidx.compose.ui.draw.drawWithContent",
            "androidx.compose.ui.graphics.Color",
            "androidx.compose.ui.graphics.Outline",
            "androidx.compose.ui.graphics.Path",
            "androidx.compose.ui.graphics.PathEffect",
            "androidx.compose.ui.graphics.Shape",
            "androidx.compose.ui.graphics.StrokeCap",
            "androidx.compose.ui.graphics.addOutline",
            "androidx.compose.ui.graphics.drawOutline",
            "androidx.compose.ui.graphics.drawscope.Stroke",
            "androidx.compose.ui.graphics.drawscope.clipPath",
            "androidx.compose.ui.unit.Dp",
            "androidx.compose.ui.unit.dp",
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
        |/**
        | * Shows [placeholder] in [style] while [value] is empty, as the empty field of the design: on one
        | * line, with an ellipsis if it doesn't fit, or on all the ones it needs without [singleLine].
        | */
        |private fun placeholderDecoration(
        |    value: String,
        |    placeholder: String?,
        |    style: TextStyle,
        |    singleLine: Boolean,
        |    contentAlignment: Alignment,
        |): @Composable (innerTextField: @Composable () -> Unit) -> Unit = { innerTextField ->
        |    Box(contentAlignment = contentAlignment) {
        |        if (value.isEmpty() && placeholder != null) {
        |            BasicText(
        |                text = placeholder,
        |                style = style,
        |                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
        |                overflow = TextOverflow.Ellipsis,
        |            )
        |        }
        |        innerTextField()
        |    }
        |}
        |"""
            .trimMargin()

    /** The `FocusRequester` of the field of a component, for the clicks on its box. */
    private val FieldFocus: String = "fieldFocus"

    /** The box of a field, whose padding is clicked as its text. */
    private val FieldArea: String =
        """
        |/** A click on the box of a field, out of its text, gives it the [focus]. */
        |private fun Modifier.fieldArea(focus: FocusRequester, enabled: Boolean): Modifier =
        |    if (!enabled) this
        |    else
        |        pointerHoverIcon(PointerIcon.Text).pointerInput(focus) {
        |            detectTapGestures { focus.requestFocus() }
        |        }
        |"""
            .trimMargin()

    private val FieldAreaImports: List<String> =
        listOf(
            "androidx.compose.foundation.gestures.detectTapGestures",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.focus.FocusRequester",
            "androidx.compose.ui.input.pointer.PointerIcon",
            "androidx.compose.ui.input.pointer.pointerHoverIcon",
            "androidx.compose.ui.input.pointer.pointerInput",
        )

    /** The text of a field that is larger than it, as the number of a stepper in its box. */
    private val AlignedDecoration: String =
        """
        |/**
        | * The text at [alignment] in its field, which is larger, so a click around it reaches it, with
        | * the space [sides] at its sides, as with a large font.
        | */
        |private fun alignedDecoration(
        |    alignment: Alignment,
        |    sides: Dp,
        |): @Composable (innerTextField: @Composable () -> Unit) -> Unit = { innerTextField ->
        |    Box(modifier = Modifier.padding(horizontal = sides), contentAlignment = alignment) {
        |        innerTextField()
        |    }
        |}
        |"""
            .trimMargin()

    private val AlignedDecorationImports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.layout.padding",
            "androidx.compose.runtime.Composable",
            "androidx.compose.ui.Alignment",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.unit.Dp",
        )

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

    /**
     * The text field of a component marked as `@text-field`: Compose's one, with its cursor at the
     * end when a click on its text doesn't give it the focus, or all of its text selected with
     * `selectOnFocus`, as `@select-on-focus` says; and as high empty as with a text.
     */
    private val SelectableTextField: String =
        """
        |/**
        | * A `BasicTextField` whose cursor is at the end when it gets the focus without a click on its
        | * text, as from the code, from the keyboard or from its padding, and after its caller changes
        | * [value] while it is there.
        | *
        | * With [selectOnFocus], as `@select-on-focus` says, it selects all of its text then, and keeps
        | * it selected while its caller changes [value], so typing replaces it. The click that gives it
        | * the focus selects all of it too, and the next one places the cursor; dragging from the first
        | * one selects a part, as usual.
        | */
        |@Composable
        |private fun SelectableTextField(
        |    value: String,
        |    onValueChange: (String) -> Unit,
        |    selectOnFocus: Boolean,
        |    textStyle: TextStyle,
        |    enabled: Boolean,
        |    readOnly: Boolean,
        |    keyboardOptions: KeyboardOptions,
        |    keyboardActions: KeyboardActions,
        |    singleLine: Boolean,
        |    visualTransformation: VisualTransformation,
        |    interactionSource: MutableInteractionSource?,
        |    cursorBrush: Brush,
        |    modifier: Modifier = Modifier,
        |    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { it() },
        |) {
        |    var state: TextFieldValue by remember {
        |        mutableStateOf(TextFieldValue(value))
        |    }
        |    var isFocused: Boolean by remember { mutableStateOf(false) }
        |    var isFocusClick: Boolean by remember { mutableStateOf(false) }
        |    val field: TextFieldValue =
        |        when {
        |            state.text == value -> state
        |            isFocused && selectOnFocus -> TextFieldValue(value, TextRange(0, value.length))
        |            !isFocused -> TextFieldValue(value)
        |            state.selection.end == state.text.length ->
        |                state.copy(text = value, selection = TextRange(value.length))
        |            else -> state.copy(text = value)
        |        }
        |    SideEffect { if (field != state) state = field }
        |    BasicTextField(
        |        value = field,
        |        onValueChange = { new ->
        |            state =
        |                if (selectOnFocus && isFocusClick && new.text == field.text) {
        |                    new.copy(selection = TextRange(0, new.text.length))
        |                } else {
        |                    new
        |                }
        |            if (new.text != value) onValueChange(new.text)
        |        },
        |        modifier =
        |            modifier
        |                .onFocusChanged { focus ->
        |                    if (focus.isFocused && !isFocused && (selectOnFocus || !isFocusClick)) {
        |                        val end: Int = field.text.length
        |                        state = field.copy(selection = TextRange(if (selectOnFocus) 0 else end, end))
        |                    }
        |                    // Without the focus, a text longer than its field shows its start
        |                    if (!focus.isFocused && isFocused && field.selection.collapsed) {
        |                        state = field.copy(selection = TextRange.Zero)
        |                    }
        |                    isFocused = focus.isFocused
        |                }
        |                .pointerInput(Unit) {
        |                    while (true) {
        |                        awaitPointerEventScope {
        |                            val down = awaitFirstDown(false, PointerEventPass.Initial)
        |                            isFocusClick = !isFocused
        |                            do {
        |                                val event = awaitPointerEvent(PointerEventPass.Initial)
        |                                val moved = event.changes.any {
        |                                    (it.position - down.position).getDistance() > viewConfiguration.touchSlop
        |                                }
        |                                if (moved) isFocusClick = false
        |                            } while (event.changes.any { it.pressed })
        |                        }
        |                        // The field places its cursor after this, in the same event
        |                        withFrameNanos {}
        |                        isFocusClick = false
        |                    }
        |                },
        |        enabled = enabled,
        |        readOnly = readOnly,
        |        // A field cuts its text at the height of its line, as the end of a `g` in a low one
        |        textStyle =
        |            if (singleLine) textStyle.copy(lineHeight = TextUnit.Unspecified) else textStyle,
        |        keyboardOptions = keyboardOptions,
        |        keyboardActions = keyboardActions,
        |        singleLine = singleLine,
        |        visualTransformation = visualTransformation,
        |        interactionSource = interactionSource,
        |        cursorBrush = cursorBrush,
        |        decorationBox = { innerTextField ->
        |            decorationBox { if (singleLine) TextLine(textStyle, innerTextField) else innerTextField() }
        |        },
        |    )
        |}
        |
        |/** The [text] of a field of one line, in the middle of a line of [style]: Compose makes it higher. */
        |@Composable
        |private fun TextLine(style: TextStyle, text: @Composable () -> Unit) {
        |    Layout(content = text) { measurables, constraints ->
        |        val lineHeight: Float =
        |            when {
        |                style.lineHeight.isSp -> style.lineHeight.toPx()
        |                style.lineHeight.isEm && style.fontSize.isSp ->
        |                    style.lineHeight.value * style.fontSize.toPx()
        |                else -> 0f
        |            }
        |        // The rounding of a line, as 15.9999, isn't another pixel
        |        val height: Int = ceil(lineHeight - 0.01f).toInt()
        |        val isLine: Boolean = height > 0 && height in constraints.minHeight..constraints.maxHeight
        |        val placeable: Placeable =
        |            measurables
        |                .first()
        |                .measure(
        |                    if (isLine) constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        |                    else constraints
        |                )
        |        layout(placeable.width, if (isLine) height else placeable.height) {
        |            placeable.place(0, if (isLine) (height - placeable.height) / 2 else 0)
        |        }
        |    }
        |}
        |"""
            .trimMargin()

    private val SelectableTextFieldImports: List<String> =
        listOf(
            "androidx.compose.foundation.gestures.awaitFirstDown",
            "androidx.compose.ui.input.pointer.PointerEventPass",
            "androidx.compose.ui.input.pointer.pointerInput",
            "androidx.compose.runtime.withFrameNanos",
            "androidx.compose.ui.layout.Layout",
            "androidx.compose.ui.layout.Placeable",
            "androidx.compose.ui.unit.Constraints",
            "kotlin.math.ceil",
            "androidx.compose.foundation.interaction.MutableInteractionSource",
            "androidx.compose.foundation.text.BasicTextField",
            "androidx.compose.foundation.text.KeyboardActions",
            "androidx.compose.foundation.text.KeyboardOptions",
            "androidx.compose.runtime.Composable",
            "androidx.compose.runtime.SideEffect",
            "androidx.compose.runtime.getValue",
            "androidx.compose.runtime.mutableStateOf",
            "androidx.compose.runtime.remember",
            "androidx.compose.runtime.setValue",
            "androidx.compose.ui.Modifier",
            "androidx.compose.ui.focus.onFocusChanged",
            "androidx.compose.ui.graphics.Brush",
            "androidx.compose.ui.text.TextRange",
            "androidx.compose.ui.text.TextStyle",
            "androidx.compose.ui.text.input.TextFieldValue",
            "androidx.compose.ui.text.input.VisualTransformation",
            "androidx.compose.ui.unit.TextUnit",
        )

    /** The modifier of a layer that the focus skips, as `@not-focusable` says. */
    private val NotFocusable: String =
        """
        |/** The focus of the keyboard skips it, which is still clicked, as `@not-focusable` says. */
        |private fun Modifier.notFocusable(): Modifier = focusProperties { canFocus = false }
        |"""
            .trimMargin()

    private val NotFocusableImports: List<String> =
        listOf("androidx.compose.ui.Modifier", "androidx.compose.ui.focus.focusProperties")

    private val StyledValueImports: List<String> =
        listOf(
            "androidx.compose.ui.text.AnnotatedString",
            "androidx.compose.ui.text.TextStyle",
            "androidx.compose.ui.text.buildAnnotatedString",
            "androidx.compose.ui.text.input.TransformedText",
            "androidx.compose.ui.text.input.VisualTransformation",
        )

    /** The words of the value of a field in a style of their own, while it is edited. */
    private val StyledValue: String =
        """
        |/** The [words] of the text of a field that the design draws in another [style]. */
        |private data class StyledWords(val words: List<String>, val style: TextStyle) {
        |
        |    /** Where the words are in [text], as whole words. */
        |    fun rangesIn(text: String): List<IntRange> = words.filter(String::isNotEmpty).flatMap { word ->
        |        val ranges: MutableList<IntRange> = mutableListOf()
        |        var start: Int = text.indexOf(word)
        |        while (start >= 0) {
        |            val end: Int = start + word.length
        |            val follows: Boolean =
        |                start > 0 && text[start - 1].isLetterOrDigit() && word.first().isLetterOrDigit()
        |            val goesOn: Boolean =
        |                end < text.length && text[end].isLetterOrDigit() && word.last().isLetterOrDigit()
        |            if (!follows && !goesOn) ranges += start until end
        |            start = text.indexOf(word, startIndex = end)
        |        }
        |        ranges
        |    }
        |}
        |
        |/** The text of a field with its [parts] in their own style, which it keeps while it is edited. */
        |private data class StyledValue(
        |    val transformation: VisualTransformation,
        |    val parts: List<StyledWords>,
        |) : VisualTransformation {
        |
        |    override fun filter(text: AnnotatedString): TransformedText {
        |        val shown: TransformedText = transformation.filter(text)
        |        val styled: AnnotatedString = buildAnnotatedString {
        |            append(shown.text)
        |            for (part: StyledWords in parts) {
        |                for (range: IntRange in part.rangesIn(shown.text.text)) {
        |                    addStyle(part.style.toSpanStyle(), range.first, range.last + 1)
        |                }
        |            }
        |        }
        |        return TransformedText(styled, shown.offsetMapping)
        |    }
        |}
        |"""
            .trimMargin()

    private val PlaceholderDecorationImports: List<String> =
        listOf(
            "androidx.compose.foundation.layout.Box",
            "androidx.compose.foundation.text.BasicText",
            "androidx.compose.runtime.Composable",
            "androidx.compose.ui.Alignment",
            "androidx.compose.ui.text.TextStyle",
            "androidx.compose.ui.text.style.TextOverflow",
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
            "RowScope" to "androidx.compose.foundation.layout.RowScope",
            "Shadow" to Imports.Shadow,
            "Shape" to "androidx.compose.ui.graphics.Shape",
            "KeyboardActions" to "androidx.compose.foundation.text.KeyboardActions",
            "KeyboardOptions" to "androidx.compose.foundation.text.KeyboardOptions",
            "MutableInteractionSource" to
                "androidx.compose.foundation.interaction.MutableInteractionSource",
            "VisualTransformation" to "androidx.compose.ui.text.input.VisualTransformation",
        )

    /** The types of the icons and the images, for the callers of the components. */
    private val DrawingTypeImports: Map<String, String> =
        mapOf(
            "ImageVector" to "androidx.compose.ui.graphics.vector.ImageVector",
            "Painter" to "androidx.compose.ui.graphics.painter.Painter",
        )

    /** The functions that draw the drop shadows of a component that takes them, by default. */
    private val DropShadowsFunctions: Set<String> = setOf("dropShadows", "outerDropShadows")

    /** The most vivid color of the photo of a component marked with `@shadow-from-image`. */
    private val ImageColor: String = "imageColor"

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

    /** The import of the type of each style that a layer or a slot takes. */
    private val StyleImports: Map<String, String> =
        mapOf(
            "BorderStroke" to Imports.BorderStroke,
            "Color" to Imports.Color,
            "Dp" to Imports.DpType,
            "List<Shadow>" to Imports.Shadow,
            "PaddingValues" to Imports.PaddingValues,
            "Shape" to Imports.Shape,
            "TextStyle" to Imports.TextStyle,
        )

    private object Imports {
        const val Alignment = "androidx.compose.ui.Alignment"
        const val BiasAlignment = "androidx.compose.ui.BiasAlignment"
        const val Alpha = "androidx.compose.ui.draw.alpha"
        const val Arrangement = "androidx.compose.foundation.layout.Arrangement"
        const val AspectRatio = "androidx.compose.foundation.layout.aspectRatio"
        const val Background = "androidx.compose.foundation.background"
        const val BasicText = "androidx.compose.foundation.text.BasicText"
        const val Border = "androidx.compose.foundation.border"
        const val BorderStroke = "androidx.compose.foundation.BorderStroke"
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
        const val SizeIn = "androidx.compose.foundation.layout.sizeIn"
        const val DefaultMinSize = "androidx.compose.foundation.layout.defaultMinSize"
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
        const val TextStyle = "androidx.compose.ui.text.TextStyle"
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

        /** The parameter with the effects of a click, its indication. */
        const val ClickEffectsName: String = "effects"

        /** The color of the content of a clicked layer without texts nor icons. */
        const val OnSurface: String = "color.on-surface"

        /** A clicked layer without texts is an icon if it is at most this wide for its height. */
        const val IconRatio: Double = 1.25

        /** The longest side of a layer that is only an icon, whose click is a circle. */
        const val IconSize: Double = 56.0

        /**
         * The least space above and below the content of a row that ends at the lines of a list.
         */
        const val ListedPadding: Double = 12.0

        /** The most height of a line between the rows of a list. */
        const val LineSize: Double = 2.0

        /** The names of the properties whose values are states of the same layer. */
        val StateProperties: Set<String> =
            setOf("state", "selected", "active", "checked", "current", "enabled", "disabled")

        /** The values that are states of the same layer, in a property with any name. */
        val StateValues: Set<String> =
            setOf(
                "selected",
                "unselected",
                "active",
                "inactive",
                "checked",
                "unchecked",
                "disabled",
            )

        /** The padding of a layer without a background that already has space for its effects. */
        const val ClickPadding: Double = 8.0

        /** The style parameter of the color of the texts and the icons. */
        const val ContentColor: String = "contentColor"

        /** The type of the colors that a slot takes, and one that the design doesn't give. */
        const val ColorType: String = "Color"

        /** The type of the modifier of each item of a list that is a row. */
        /** The start of a lambda, as `{ Modifier }`, which isn't `{ effects -> … }`. */
        val LambdaWithoutParameters: Regex = Regex("""^\{(?!\s*\w+(, \w+)* ->)""")

        const val ItemModifierType: String = "@Composable RowScope.(index: Int) -> Modifier"
        /** Between the name of a board and the one of a layer inside it. */
        const val PathSeparator: String = " › "

        /** What a copy of a component is, as a parameter. */
        const val ContentKind: String = "content"

        /** What a layer is, the first one with the name of the layer as its parameter. */
        val LayerKinds: List<String> = listOf(ContentKind, "text", "icon", "image")

        const val UnspecifiedColor: String = "Color.Unspecified"
        const val UnspecifiedDp: String = "Dp.Unspecified"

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
            setOf("align", "padding", "outset", "wrapContentWidth", "wrapContentHeight", "spin")

        /**
         * The least contrast with the surface of the fill of a button that rises: a tint of a chip
         * has less, and the lightest color of a main button, as a yellow, has more.
         */
        const val FilledContrast: Double = 1.3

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

        /** The most lines of the body of a composable whose calls are all in it. */
        const val MaxBodyLines: Int = 1_000
        const val SplitFunction: String = "Variant"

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

        /** With more variants, a value of each one is a `when` of each property. */
        const val MostListedVariants: Int = 8

        const val FieldValue: String = "value"
        /** The largest font scale of Android's settings. */
        const val LargestFontScale: Double = 2.0

        const val FieldPlaceholder: String = "placeholder"

        /** The layer of a password that shows its text, and the parameter that says if it does. */
        const val VisibilityLayer: String = "toggle visibility"
        const val IsTextVisible: String = "isTextVisible"

        /** The variant values of a selected, checked or active component. */
        val SelectedValues: Set<String> =
            setOf("selected", "active", "checked", "on", "true", "yes")

        /** The blur of a layer and all it draws, the only one that Compose draws. */
        const val LayerBlur: String = "layer-blur"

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
                "^(text|rectangle|ellipse|board|frame|group|path|vector|line|curve|bool|" +
                    "component|layer|copy of .*|.* copy)( \\d+)?$|^\\d*$",
                RegexOption.IGNORE_CASE,
            )
    }
}

/** `trips` → `trip`, `categories` → `category`, `addresses` → `address`, `data` → `dataItem`. */
internal fun singular(name: String): String {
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
