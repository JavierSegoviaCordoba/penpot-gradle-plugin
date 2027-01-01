package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotPatternsSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotResultSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.check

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
    internal val tokens: PenpotTokens,
    internal val config: PenpotComponentsConfig,
    internal val drawings: PenpotDrawings = PenpotDrawings(),
    /** The layers that the copies of the screens hide: they are optional in their components. */
    screenHiddenLayers: List<PenpotHiddenLayer> = emptyList(),
    /** The texts of several lines of the copies of the screens: their components wrap them. */
    screenWrappedTexts: List<PenpotWrappedText> = emptyList(),
    /** The texts whose most lines the copies of the screens say. */
    internal val screenLimitedTexts: List<PenpotLimitedText> = emptyList(),
    /** The texts that the copies of the screens hide in a narrow row. */
    internal val screenCollapsedTexts: List<PenpotCollapsedText> = emptyList(),
    /** The lists whose items have other widths in the copies of the screens. */
    internal val screenSizedLists: Set<PenpotSizedList> = emptySet(),
    /** The boards whose copies in the screens have another sizing token. */
    internal val screenStyledLayers: Set<PenpotStyledLayer> = emptySet(),
    /** A screen has a board that is clicked, so it needs the effects of the clicks. */
    internal val screensHaveClicks: Boolean = false,
    /** The screens draw icons out of the components, with their same function. */
    internal val screensHaveIcons: Boolean = false,
) {
    /** The variants that no caller chooses, as the ones of a field with the focus, by component. */
    internal val states: Map<String, PenpotDrawnStates> = sources.associate {
        it.name to PenpotDrawnStates.of(it)
    }

    /** The components as they are in Penpot, with those variants. */
    internal val sourcesByName: Map<String, PenpotComponent> = sources.associateBy { it.name }

    internal val components: List<PenpotComponent> = sources.map { source ->
        // Two components with one name, which is a violation, are the last one there
        if (sourcesByName[source.name] === source) states.getValue(source.name).component
        else source
    }

    internal val screenHiddenLayers: List<PenpotHiddenLayer> = screenHiddenLayers.map { hidden ->
        states[hidden.component]?.let {
            hidden.copy(properties = it.properties(hidden.properties))
        } ?: hidden
    }

    internal val screenWrappedTexts: List<PenpotWrappedText> = screenWrappedTexts.map { wrapped ->
        states[wrapped.component]?.let {
            wrapped.copy(properties = it.properties(wrapped.properties))
        } ?: wrapped
    }

    /**
     * The fields that another one has a copy of, as the one of a password, and whose message is
     * only under their box with an error: see [PenpotFieldMessage].
     */
    internal val overlaidFields: Set<String> by lazy {
        fun copies(shape: PenpotShape): List<String> =
            listOfNotNull(shape.component) + shape.children.flatMap(::copies)
        components
            .filter { it.facts.textField == PenpotTextField.Password }
            .flatMap { component -> component.variants.flatMap { copies(it.root) } }
            .filter { name ->
                val field: PenpotComponent? = componentsByName[name]
                val message: String? = field?.facts?.error?.text
                message != null &&
                    field.variants.all { variant ->
                        val last: PenpotShape? = variant.root.children.lastOrNull()
                        last != null && last.isHidden && last.name.trim() == message
                    }
            }
            .toSet()
    }

    internal val theme: String = "${config.themeName.toPascalName()}Theme"

    internal val tokensByName: Map<String, PenpotToken> =
        tokens.sets.values.flatten().associateBy { it.name }

    internal val themes: PenpotThemes = PenpotThemes(tokens)

    internal val hints = PenpotTokenHints(tokens)

    /** The theme group that says if a component is the official one of Material 3. */
    internal val material3Group: PenpotThemeGroup? = config.material3Theme?.let(themes::group)

    /**
     * The property [key] of a shape is drawn: its [value] isn't [nothing], as a padding of 0, or
     * its token is other than that in some theme, as the file only has the value of the active
     * ones.
     */
    internal fun PenpotShape.isSet(key: String, value: Double?, nothing: Double = 0.0): Boolean =
        (value ?: nothing) != nothing || canDiffer(tokens[key], nothing)

    internal val componentsByName: Map<String, PenpotComponent> = components.associateBy { it.name }

    /**
     * The components whose copies are inside a code, as its cells: the code draws each cell with
     * the enum of its state, so their variants stay enums.
     */
    internal val codeCellComponents: Set<String> by lazy {
        fun copies(shape: PenpotShape): List<String> =
            shape.children.flatMap { child -> listOfNotNull(child.component) + copies(child) }
        components
            .filter { it.facts.textField == PenpotTextField.Code }
            .flatMap { component -> component.variants.flatMap { copies(it.root) } }
            .toSet()
    }

    /**
     * The root style groups that copies override, by the name of their component, as `stroke-group`
     * for a copy with another border: the component takes them as parameters.
     */
    internal val overriddenGroups: Map<String, Set<String>> by lazy {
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
     * The styles of the layers of the components that a copy changes: they are parameters. The
     * official component of Material takes no more styles than its own, so there the others aren't
     * used.
     */
    internal val styledLayers: Set<PenpotStyledLayer> by lazy {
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

    /** The copies of each component inside the other components, by the name of its component. */
    internal val copiesByComponent: Map<String, List<PenpotShape>> by lazy {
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
     * The copies of images that cover the board that clips them in a component, whose copies resize
     * them to cover their board when they resize it, as the photo of a thumbnail in a cover, and
     * never to another size: Penpot keeps a centered layer at its size, so each copy stretches it,
     * and the code crops it to the board, as with the proportion lock. In a board that doesn't clip
     * its layers, as the one of a shadow, they have its size.
     */
    internal val coverPictures: Set<PenpotShape> by lazy {
        coverPicturesByComponent.values.flatten().toSet()
    }

    /** The [coverPictures] of each component, by its name. */
    internal val coverPicturesByComponent: Map<String, List<PenpotShape>> by lazy {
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

    /**
     * The layers that a copy hides, by the name of the component that draws them: they are optional
     * in it.
     */
    internal val hiddenLayers: Map<String, Set<String>> by lazy {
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
    internal val wrappedTexts: Map<String, List<PenpotWrappedText>> by lazy {
        fun inCopies(shape: PenpotShape, place: String): List<PenpotWrappedText> =
            PenpotTextLines.ofCopy(shape.wrappedTexts, place) +
                shape.children.flatMap { inCopies(it, place) }
        val inComponents: List<PenpotWrappedText> = components.flatMap { component ->
            component.variants.flatMap { inCopies(it.root, component.name) }
        }
        (inComponents + screenWrappedTexts).groupBy { it.component }
    }

    /**
     * The texts whose most lines a copy says with its `room`, in the screens or inside another
     * component, by the name of their component: they are parameters of it.
     */
    internal val limitedTexts: Map<String, Set<String?>> by lazy {
        fun inCopies(shape: PenpotShape): List<PenpotLimitedText> =
            PenpotTextLines.limited(shape.component, shape.copyFacts) +
                shape.children.flatMap(::inCopies)
        (components.flatMap { it.variants }.flatMap { inCopies(it.root) } + screenLimitedTexts)
            .groupBy({ it.component }, { it.layer })
            .mapValues { (_, layers) -> layers.toSet() }
    }

    /**
     * The texts that the copies of a component hide in a narrow row, by its name: the ones of its
     * own `room`, and the ones of the `room` of its copies.
     */
    internal val collapsedTexts: Map<String, Set<String>> by lazy {
        fun inCopies(shape: PenpotShape): List<PenpotCollapsedText> =
            listOfNotNull(PenpotCollapse.of(shape.component, shape.copyFacts)) +
                shape.children.flatMap(::inCopies)
        val inComponents: List<PenpotCollapsedText> = components.flatMap { component ->
            listOfNotNull(
                component.facts.collapses?.let { PenpotCollapsedText(component.name, it) }
            ) + component.variants.flatMap { inCopies(it.root) }
        }
        (inComponents + screenCollapsedTexts).groupBy({ it.component }, { it.layer }).mapValues {
            (_, layers) ->
            layers.toSet()
        }
    }

    /** What the texts of each component are, by its name: see [drawsText]. */
    internal val textsByComponent: MutableMap<String, Boolean> = mutableMapOf()
    internal val valuesByComponent: MutableMap<String, Boolean> = mutableMapOf()
    internal val wordsByComponent: MutableMap<String, Boolean> = mutableMapOf()

    internal val optionalLayers: MutableMap<Pair<String, String>, OptionalLayer> = mutableMapOf()

    internal val rootStyles: MutableMap<String, RootStyle> = mutableMapOf()

    fun generate(): PenpotGeneratedComponents {
        val names: List<String> =
            components.map { it.name } + (drawings.icons + drawings.images).map { it.name }
        val warnings: MutableList<String> =
            PenpotRules.patterns
                .check(PenpotPatternsSubject(config.includes, config.excludes, names))
                .toMutableList()

        val included: List<PenpotComponent> = components.filter { config.includes(it.name) }
        val (excluded: List<PenpotComponent>, selected: List<PenpotComponent>) =
            included.partition { config.excludes(it.name) }

        // A copy of a skipped component in another component is a slot, as any UI component
        val (skipped: List<PenpotComponent>, drawnByApp: List<PenpotComponent>) =
            selected.partition { component -> component.variants.all { it.facts.isCustom } }
        // The system draws its bars, and a screen only leaves their space
        val (systemBars: List<PenpotComponent>, generating: List<PenpotComponent>) =
            drawnByApp.partition { it.facts.systemBar != null }
        val custom: Map<String, String> = buildMap {
            skipped.forEach { component -> component.facts.custom?.let { put(component.name, it) } }
        }

        val violations: MutableList<PenpotComponentViolation> = mutableListOf()
        (skipped + systemBars).forEach { violations += PenpotRules.skippedComponents.check(it) }
        val functionNames: Map<String, String> = functionNames(generating)
        // A calendar takes what its days take, so they are generated before it
        val (calendars: List<PenpotComponent>, others: List<PenpotComponent>) =
            generating.partition { it.facts.calendar != null }
        val generatedByName: MutableMap<String, Generated> = mutableMapOf()
        (others + calendars).forEach { component ->
            val items: Map<String, PenpotComponentApi> =
                if (component.facts.calendar == null) emptyMap()
                else generatedByName.mapValues { it.value.api }
            warnings += PenpotRules.values.check(component)
            val generation = PenpotComponentWriter(this, component, functionNames, items)
            generation.generate()?.let {
                generatedByName[component.name] = it
                warnings += generation.variantWarnings
                warnings += clickBoxWarnings(component)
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
            val subject =
                PenpotResultSubject(
                    component = component.name,
                    functionName = result.functionName,
                    uses = result.uses,
                    valid = valid,
                    failed = failed,
                    namesakes =
                        results
                            .filter { it.second.functionName == result.functionName }
                            .map { it.first.name }
                            .filterNot { it == component.name },
                )
            val found: List<PenpotComponentViolation> = PenpotRules.results.check(subject)
            if (found.isEmpty()) {
                files += PenpotGeneratedFile("${result.functionName}.kt", result.content)
                generated += component.name
            } else {
                violations += found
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
        val sharedFiles: Set<PenpotSharedFile> =
            results
                .filter { (component, _) -> component.name in generated }
                .flatMap { (_, it) -> it.sharedFiles }
                .toSet()
        if (PenpotSharedFile.PictureGlow in sharedFiles) {
            files += PenpotPictureGlow.designFile(themePrefix, config.packageName)
        }
        if (PenpotSharedFile.HoverAreas in sharedFiles) {
            files += PenpotHoverAreas.designFile(themePrefix, config.packageName)
        }
        if (PenpotSharedFile.BaseText in sharedFiles) {
            files += PenpotBaseText.file(themePrefix, config.packageName)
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
            sharedFiles = sharedFiles,
            generated = generated,
            excluded = excluded.map { it.name },
            skipped = drawn.skipped,
            custom = custom,
            systemBars = systemBars.map { it.name },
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
    internal val weekendStrokes: MutableSet<String> = mutableSetOf()

    /** The composable that draws the icons, as `SampleIcon`. */
    internal val iconFunction: String = "${config.themeName.toPascalName()}Icon"

    /** What the names of the functions of the calendars start with, as `Sample`. */
    internal val calendarPrefix: String = config.themeName.toPascalName()

    /** What the names of the functions of the clicks start with, as `Sample`. */
    internal val themePrefix: String = config.themeName.toPascalName()

    /** Something in the design is clicked, so the file of the effects exists. */
    internal val isAnythingClicked: Boolean by lazy {
        screensHaveClicks || components.any(::hasClicks)
    }

    /** The folders of the color tokens, with the types of their tokens. */
    internal val colorFolders: List<PenpotTokenFolder<String>> by lazy {
        val colors: Map<String, String> =
            tokensByName.values
                .filter { it.name.startsWith("color.") }
                .associate { PenpotTokenFolder.path(it.name.substringAfter(".")) to it.type }
        PenpotTokenFolder.of(themePrefix, "color", colors).all()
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
