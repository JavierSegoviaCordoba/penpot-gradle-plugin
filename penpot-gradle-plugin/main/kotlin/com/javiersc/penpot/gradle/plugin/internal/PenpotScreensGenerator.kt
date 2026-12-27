package com.javiersc.penpot.gradle.plugin.internal

import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The rules a Penpot screen must follow to be generated. */
internal enum class PenpotScreenRule(val description: String) {
    Boards("a screen has one board for each width, with its name and its title"),
    Layout("layers are in a layout, or pinned at an edge or at the center"),
    Sizes("fixed sizes must be fill, hug or a sizing token"),
    Tokens("values must be bound to tokens of the design system"),
    Copies("copies are of a component of the library, with its last changes"),
    Overrides("copies can't override the style of their component"),
    Marks("the marks of a name are valid, and what they say can be generated"),
    Links("the links of the prototype go to a screen, the same in every width"),
    Navigation("every click goes to a screen or says why not, and every screen can be opened"),
    Texts("a text is fixed or data, and the same one in every place of its key"),
    Names("the names that the parameters come from tell the layers apart"),
    Calendars("a calendar draws the days of a month or of a year, in order"),
    Components("what a screen paints is a component, and its own boards only place them"),
    Unsupported("not supported in a screen"),
}

/** A Penpot screen that can't be generated as it is: [message] says where and how to fix it. */
internal data class PenpotScreenViolation(
    val screen: String,
    val rule: PenpotScreenRule,
    val message: String,
    /** The names of the layers down to the one that breaks the rule, empty for the board. */
    val layer: List<String> = emptyList(),
    /** The component whose own violations are the cause of this one, null for a real one. */
    val cause: String? = null,
) {
    override fun toString(): String = "$screen: $message"
}

internal class PenpotGeneratedScreens(
    val files: Map<String, String>,
    /** The generated screens, by Penpot name, with the widths they have. */
    val generated: Map<String, List<String>>,
    val violations: List<PenpotScreenViolation>,
    val warnings: List<String>,
    /** The values that the design doesn't give, so their screens have no sample. */
    val lacks: List<String>,
    /** The links of the prototype of the design, as `Log in: `submit` → Home`. */
    val links: List<String> = emptyList(),
    /** The clicks of the screens that the prototype doesn't link anywhere, which stay callbacks. */
    val unlinked: List<String> = emptyList(),
    /** The generated boards marked with `@under-construction`, as `Home [wide]`. */
    val underConstruction: List<String> = emptyList(),
    /** The strings of the screens, null if their texts are parameters. */
    val strings: PenpotGeneratedStrings? = null,
    /**
     * What the code of the screens doesn't have as the design although it is generated, as the
     * style that a copy changes or a link that goes nowhere: only the check of the design fails.
     */
    val mismatches: List<PenpotScreenViolation> = emptyList(),
    /** The boards with a box in the place of a layer with a fault, as `Home [wide]`. */
    val faulty: List<String> = emptyList(),
    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    val notes: Map<String, List<String>> = emptyMap(),
    /** What the copies change by hand of their components: see [PenpotHandChanges]. */
    val changedByHand: List<PenpotHandChanges.Group> = emptyList(),
    /**
     * The screens that the clicks say are not drawn yet, each one once: see [PenpotMissingScreen].
     */
    val missing: List<PenpotMissingScreen> = emptyList(),
    /** The clicks that leave the app and do not come back, which only inform. */
    val leaving: List<String> = emptyList(),
    /** The groups of tabs without a link nor mark in any of them, taken as options. */
    val tabChoices: List<String> = emptyList(),
    /** The states that no click opens, which only inform. */
    val closedStates: List<String> = emptyList(),
    /**
     * What the screens draw by hand and has to be a component. It is generated, so it can be used
     * and compared with its design, and it fails as the [violations] do.
     */
    val loose: List<PenpotScreenViolation> = emptyList(),
) {
    /** Everything that `strict` fails with. */
    val faults: List<PenpotScreenViolation>
        get() = violations + loose

    companion object {
        /** The end of the [lacks] of a copy of a component that the project writes. */
        const val HandWritten: String = "which is written by hand"
    }
}

/**
 * A screen that clicks ask for and the design does not have yet, from `@missing: Account ·
 * Language`: the [name], or null for the clicks that do not say it, and the [clicks] that ask for
 * it, as `Home: `settings › language``.
 */
internal data class PenpotMissingScreen(val name: String?, val clicks: List<String>)

/** The sides of the padding of a board, by their keys in Penpot. */
private val PaddingSides: Map<String, String> =
    mapOf("p1" to "top", "p2" to "end", "p3" to "bottom", "p4" to "start")

/**
 * Generates one composable per screen of the Penpot files, a dumb one as the components: its texts,
 * data and callbacks are parameters. The boards of a screen are named as it with the suffix
 * `[narrow]` or `[wide]`, in any of the files, and the composable draws the one for the width of
 * the window, wide from the token `breakpoint.wide`. The size of a board is only the one of its
 * preview: the screen fills the window, and it scrolls if the height of its board hugs its layers.
 *
 * The copies of the components are calls to their generated composables, and the layers that the
 * component marks with `@status-bar` or `@navigation-bar` are the insets of the system bars. Every
 * spacing and size comes from a token or a property of the layout: a board that doesn't say it is a
 * violation, and its screen is not generated with that width.
 */
internal class PenpotScreensGenerator(
    screensJson: String,
    tokensJson: String,
    private val apis: Map<String, PenpotComponentApi>,
    private val packageName: String,
    themeName: String,
    /** The scales of the references of the boards by width, which their samples are drawn at. */
    private val referenceScales: Map<String, Double> = PenpotScreenReferences.DefaultScales,
    /**
     * The components written by hand, skipped or with a mark of the project, whose copies are
     * parameters of the screens, as `routeMap: @Composable () -> Unit`.
     */
    private val handWritten: Set<String> = emptySet(),
    /** The marks that the build declares, which a copy can have in its name too. */
    private val customMarks: Set<String> = emptySet(),
    /** The resources that the fixed texts are taken from, null if they are parameters. */
    stringResources: PenpotResources? = null,
    /** The components that aren't generated for their own violations, which their copies follow. */
    private val failed: Set<String> = emptySet(),
    /**
     * The boards marked with `@under-construction` are read whole, as the finished ones, to check
     * them: without it they are the ones of [PenpotUnderConstruction.reduced].
     */
    private val readsUnfinished: Boolean = false,
    /**
     * A component has a picture with `@glow`, and so the file of [PenpotPictureGlow.designFile].
     */
    private val componentsGlow: Boolean = false,
    /** The colors that the theme paints the images that are masks with, by their component. */
    private val masks: Map<String, PenpotMask> = emptyMap(),
    /** The fonts of the project, which say where the letters rest. */
    private val fonts: PenpotFonts = PenpotFonts(),
    /**
     * A click marked `@missing` is only reported, and not a fault: the screens that the design
     * still has to draw are listed in the report.
     */
    private val allowsMissing: Boolean = false,
) {
    private val strings: PenpotStrings? = stringResources?.let(::PenpotStrings)

    private val theme: String = "${themeName.toPascalName()}Theme"

    private val root: JsonObject =
        PenpotItemStyles.inScreens(
            PenpotStyledValues.inScreens(
                PenpotScreenLinks.resolved(Json.parseToJsonElement(screensJson) as JsonObject)
            )
        )

    /** The boards of the screens, by screen and width, as their references are drawn. */
    private val referenceBoards: Map<Pair<String, String>, PenpotScreenBoard> =
        PenpotScreenReferences.boards(screensJson).associateBy { it.screen to it.width }

    private val designedMains: Map<String, List<JsonObject>> =
        root.child("components").orEmpty().mapValues {
            (it.value as JsonArray).map { v -> v as JsonObject }
        }

    /** What is equal in several screens, which stays still when one changes to another one. */
    private val screenParts: PenpotScreenParts = PenpotScreenParts(root.objects("screens"))

    /** The components have the file of the effects of the clicks, as something is clicked. */
    private val hasClickEffects: Boolean =
        PenpotClickEffects.isInScreens(screensJson) || apis.values.any { it.hasClicks }

    /** What each text is, data or a string, null if all of them are parameters. */
    private val stringRules: PenpotStringRules? = strings?.let {
        PenpotStringRules(designedMains, customMarks)
    }

    private val mains: Map<String, List<JsonObject>> =
        if (stringRules == null) designedMains
        else
            designedMains.mapValues { (_, variants) ->
                // Their marks are checked in the copies of the screens
                variants.map { stringRules.marked(it, isMain = true, problem = {}) }
            }

    /** The photos of the screens, by Penpot media id, with their name and their bytes in Base64. */
    private val images: JsonObject = root.child("images").orEmpty()

    /** The ids of the photos that the samples show. */
    private val usedImages: MutableSet<String> = sortedSetOf()

    /** The name of each photo in `PenpotScreenImages`, as `logoAcme`, unique. */
    private val imageNames: Map<String, String> by lazy {
        val names: MutableMap<String, String> = mutableMapOf()
        images.keys.sorted().forEach { id ->
            val base: String =
                images.child(id)?.string("name").orEmpty().ifBlank { "image" }.toCamelName()
            var name: String = base
            var index = 2
            while (name in names.values) name = "$base${index++}"
            names[id] = name
        }
        names
    }

    private fun imageName(id: String): String = imageNames.getValue(id)

    private val hints = PenpotTokenHints(PenpotTokens.parse(tokensJson))

    private val themes = PenpotThemes(PenpotTokens.parse(tokensJson))

    private val tokenNames: Set<String> =
        tokenNames(Json.parseToJsonElement(tokensJson) as JsonObject)

    /** The number of layers of each shadow token, by name. */
    private val shadowLayers: Map<String, Int> =
        shadowLayers(Json.parseToJsonElement(tokensJson) as JsonObject)

    private val violations: MutableList<PenpotScreenViolation> = mutableListOf()

    /** The boards with a box in the place of a layer with a fault. */
    private val faulty: MutableSet<String> = linkedSetOf()

    private val warnings: MutableList<String> = mutableListOf()

    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    private val notes: MutableMap<String, MutableSet<String>> = linkedMapOf()

    private val mismatches: MutableList<PenpotScreenViolation> = mutableListOf()

    /** What the main of a component gives to its items and the code can't have, said once. */
    private val itemMismatches: MutableSet<String> = mutableSetOf()

    private val handChanges: PenpotHandChanges by lazy {
        PenpotHandChanges(
            mains = mains,
            takesItemWidths = { component, list ->
                apis[component]?.parameters.orEmpty().any {
                    it.content == PenpotComponentParameter.Content.ItemModifier && it.layer == list
                }
            },
            scrolls = { component ->
                apis[component]?.parameters.orEmpty().any {
                    it.content == PenpotComponentParameter.Content.Scroll
                }
            },
        )
    }

    /** What each copy changes by hand of its component, with the board of the copy. */
    private val changedByHand: MutableList<Pair<String, List<PenpotHandChanges.Change>>> =
        mutableListOf()

    private val lacks: MutableList<String> = mutableListOf()

    private val sampleImports: MutableSet<String> = sortedSetOf()

    private val links: MutableList<String> = mutableListOf()

    private val unlinked: MutableList<String> = mutableListOf()

    /** The clicks that leave the app and don't come back, which only inform. */
    private val leaving: MutableList<String> = mutableListOf()
    private val tabChoices: MutableList<String> = mutableListOf()

    /** The screens that clicks say aren't drawn, or null, with the click that says it. */
    private val missingClicks: MutableList<Pair<String?, String>> = mutableListOf()

    private val underConstruction: MutableList<String> = mutableListOf()

    /** The routes of the screens with a sample, by Penpot name. */
    private val routes: MutableMap<String, String> = mutableMapOf()

    fun generate(): PenpotGeneratedScreens {
        // The boards of an overlay, as `Share (dialog)` and `Share (sheet)`, are one screen
        val boards: Map<String, List<JsonObject>> =
            root.objects("screens").groupBy {
                PenpotOverlayKind.screen(it.string("screen").orEmpty())
            }
        val files: MutableMap<String, String> = sortedMapOf()
        val generated: MutableMap<String, List<String>> = sortedMapOf()
        val samples: MutableList<Sample> = mutableListOf()
        val built: MutableList<Pair<Screen, List<String>>> = mutableListOf()
        val checked: MutableList<Screen> = mutableListOf()
        if (BreakpointToken !in tokenNames) {
            violations +=
                PenpotScreenViolation(
                    "Screens",
                    PenpotScreenRule.Tokens,
                    "the token `$BreakpointToken` doesn't exist: add it to the design system, as the width from which the screens are wide",
                )
        }
        checkFiles()
        val hasNotice: Boolean = checkNotice(boards.values.flatten().any(::isUnderConstruction))
        for ((name: String, variants: List<JsonObject>) in boards) {
            val kinds: Map<String, PenpotOverlayKind> =
                variants
                    .mapNotNull { variant ->
                        val kind: PenpotOverlayKind =
                            PenpotOverlayKind.of(variant.string("screen").orEmpty())?.second
                                ?: return@mapNotNull null
                        variant.string("width").orEmpty() to kind
                    }
                    .toMap()
            val boardNames: Map<String, String> = variants.associate {
                it.string("width").orEmpty() to it.string("screen").orEmpty()
            }
            val reported: String = variants.first().string("screen").orEmpty()
            val misplaced: List<JsonObject> = variants.filter { variant ->
                val kind: PenpotOverlayKind? =
                    PenpotOverlayKind.of(variant.string("screen").orEmpty())?.second
                kind != null && variant.string("width") !in kind.widths
            }
            misplaced.forEach { variant ->
                val board: String = variant.string("screen").orEmpty()
                val kind: PenpotOverlayKind = PenpotOverlayKind.of(board)!!.second
                violations +=
                    PenpotScreenViolation(
                        board,
                        PenpotScreenRule.Boards,
                        "a ${kind.suffix} is a `[${kind.widths.single()}]` board: rename `$board [${variant.string("width")}]`",
                    )
            }
            val duplicated: List<String> =
                variants
                    .groupBy { it.string("width") }
                    .filterValues { it.size > 1 }
                    .keys
                    .filterNotNull()
            duplicated.forEach { width ->
                violations +=
                    PenpotScreenViolation(
                        reported,
                        PenpotScreenRule.Boards,
                        "there are several boards ${variants.filter { it.string("width") == width }.joinToString(" and ") { "`${it.string("screen")} [$width]`" }}: rename one",
                    )
            }
            val designed: Set<String> = variants.mapNotNull { it.string("width") }.toSet()
            // An overlay of kinds that all open at one width is only used at that width: a drawer
            // or a sheet alone is narrow (the wide screens have it inline), a dialog alone is wide,
            // and a panel opens at both
            val overlayWidths: Set<String> =
                variants
                    .flatMap {
                        PenpotOverlayKind.of(it.string("screen").orEmpty())
                            ?.second
                            ?.widths
                            .orEmpty()
                    }
                    .toSet()
            // A menu with one board is the same at every width
            val expected: List<String> =
                when {
                    kinds.isNotEmpty() && kinds.values.all { it == PenpotOverlayKind.Menu } ->
                        emptyList()
                    overlayWidths.size == 1 -> listOf(overlayWidths.single())
                    else -> Widths
                }
            variants
                .filter { it.flag(PenpotMenus.UnnamedKey) == true }
                .forEach { variant ->
                    notes.getOrPut(PenpotScreenNotes.UnnamedMenus, ::linkedSetOf) +=
                        "${PenpotOverlayKind.withoutKind(reported)} [${variant.string("width")}]"
                }
            (expected - designed).forEach { width ->
                val board: String = PenpotOverlayKind.boardName(name, width, kinds.values.toSet())
                notes.getOrPut(PenpotScreenNotes.OneSize, ::linkedSetOf) +=
                    "$reported: there is no board `$board [$width]`"
            }
            fun check(variant: JsonObject) {
                // It isn't drawn, so it isn't a board of its screen, but its layers are checked
                val width: String = variant.string("width").orEmpty()
                Screen(
                        name,
                        mapOf(width to variant.string("screen").orEmpty()),
                        kinds,
                        unfinished = emptySet(),
                        isUnfinished = false,
                    )
                    .variant(width, variant.child("root")!!)
            }
            if (misplaced.isNotEmpty()) {
                if (readsUnfinished) variants.forEach(::check)
                continue
            }
            variants.forEach { variant ->
                PenpotMarks.ofScreen(variant.strings("marks")).errors.forEach {
                    violations +=
                        PenpotScreenViolation(
                            "${variant.string("screen")} [${variant.string("width")}]",
                            PenpotScreenRule.Marks,
                            it,
                        )
                }
            }
            val titles: Map<String, List<JsonObject>> =
                variants
                    .groupBy { PenpotMarks.ofScreen(it.strings("marks")).title.orEmpty() }
                    .filterKeys(String::isNotEmpty)
            if (titles.size > 1) {
                val written: String =
                    titles.entries.joinToString(" and ") { (title, boards) ->
                        val board: JsonObject = boards.first()
                        "`${PenpotMarks.mark(PenpotMarks.Title, title)}` in `[${board.string("width")}]`"
                    }
                violations +=
                    PenpotScreenViolation(
                        reported,
                        PenpotScreenRule.Boards,
                        "it has $written, and a screen has one title: write the same one, or keep one",
                    )
            }
            val unfinished: Set<String> =
                if (readsUnfinished) emptySet()
                else
                    variants.filter(::isUnderConstruction).mapNotNull { it.string("width") }.toSet()
            // Without its notice a screen under construction can't be drawn, which is said once
            if (unfinished.isNotEmpty() && !hasNotice) continue
            val partial: Set<String> =
                variants.filter(::isUnderConstruction).mapNotNull { it.string("width") }.toSet()
            val screen =
                Screen(
                    name,
                    boardNames,
                    kinds,
                    unfinished,
                    unchecked = if (readsUnfinished) partial else emptySet(),
                    isUnfinished = unfinished == designed,
                )
            val (drawable: List<JsonObject>, broken: List<JsonObject>) =
                variants.partition { variant ->
                    variant.string("width") !in duplicated &&
                        PenpotMarks.ofScreen(variant.strings("marks")).errors.isEmpty()
                }
            if (readsUnfinished) broken.forEach(::check)
            val drawn: List<Pair<String, String>> =
                drawable
                    .sortedBy { Widths.indexOf(it.string("width")) }
                    .mapNotNull { variant ->
                        val width: String = variant.string("width").orEmpty()
                        screen.variant(width, variant.child("root")!!)?.let { width to it }
                    }
            checked += screen
            drawable.filterNot(::isUnderConstruction).mapNotNullTo(warnings) {
                PenpotOverlayExits.missing(it.string("screen").orEmpty(), it)
            }
            drawable.filterNot(::isUnderConstruction).flatMapTo(warnings) { variant ->
                PenpotLinksOverClicks.of(variant.string("screen").orEmpty(), variant) {
                    apis[it.child("copy")?.string("component")]?.hasClicks == true
                }
            }
            if (drawn.isEmpty() || BreakpointToken !in tokenNames) continue
            val missing: List<String> = designed.toList() - drawn.map { it.first }.toSet()
            missing.forEach { width ->
                warnings +=
                    "${boardNames.getValue(width)}: it has no `[$width]` board generated, so it draws the other one at every width"
            }
            files["${screen.function}.kt"] = screen.file(drawn)
            if (screen.faulty.isNotEmpty()) files[FaultFile] = faultFile()
            faulty += screen.faulty
            if (screen.usesBars) files[BarsFile] = barsFile()
            if (screen.usesSideBorder) files[SideBorderFile] = sideBorderFile()
            if (screen.usesMinimumGap) files[MinimumGapFile] = minimumGapFile()
            generated[name] = drawn.map { it.first }
            variants
                .filter {
                    it.string("width") in unfinished &&
                        drawn.any { d -> d.first == it.string("width") }
                }
                .forEach { variant ->
                    val board = "${variant.string("screen")} [${variant.string("width")}]"
                    underConstruction += board
                    if (variant.flag(PenpotUnderConstruction.OmitsBackKey) == true) {
                        warnings +=
                            "$board: it is under construction, and only what it omits goes back: mark the layer that does as `${PenpotMarks.mark(PenpotMarks.Navigation)}`"
                    }
                }
            built += screen to drawn.map { it.first }
            if (screen.hasSample()) routes[name] = screen.function
            lacks += screen.lacks
        }
        checked.forEach { it.checkLinks(boards.keys) }
        val changes: Map<PenpotHandChanges.Change, List<String>> =
            changedByHand
                .flatMap { (board, changes) -> changes.map { it to board } }
                .groupBy({ it.first }, { it.second })
        for ((change: PenpotHandChanges.Change, copies: List<String>) in changes) {
            if (change.isDrawn) continue
            mismatches +=
                PenpotScreenViolation(
                    copies.first(),
                    PenpotScreenRule.Overrides,
                    "${change.sentence(copies.size)}, which the code doesn't have: put it in the component, or make a variant",
                )
        }
        val graph: MutableList<GraphLink> = mutableListOf()
        for ((screen: Screen, widths: List<String>) in built) {
            screen.resolveLinks(boards.keys)
            screen.resolveItemLinks(boards.keys)
            screen.resolveItemClicks()
            if (!screen.hasSample()) continue
            // The image of a board under construction has all that the screen omits, so it isn't
            // its reference
            val boards: Map<String, PenpotScreenBoard> =
                (widths - screen.unfinished).associateWith { width ->
                    referenceBoards.getValue(screen.boardNames.getValue(width) to width)
                }
            val links: List<GraphLink> = screen.graph()
            samples +=
                Sample(
                    screen.function,
                    widths,
                    screen.sample(),
                    screen.actions(),
                    boards,
                    screen.kinds,
                    // The items of the lists of the samples are drawn as in the screen
                    screen.imports.toSet(),
                    hasLinks = links.isNotEmpty(),
                    details =
                        screenParts.details(screen.name).map(PenpotOverlayKind::function).toSet(),
                )
            graph += links
        }
        if (samples.isNotEmpty()) {
            val hasGlow: Boolean =
                componentsGlow || files.values.any { ".${PenpotPictureGlow.Function}(" in it }
            files["PenpotScreenSamples.kt"] = samplesFile(samples, hasGlow)
        }
        if (
            samples.isNotEmpty() ||
                files.values.any { ".${PenpotScreenNavigationCode.PartFunction}(" in it }
        ) {
            files[PenpotScreenNavigationCode.FileName] =
                PenpotScreenNavigationCode.file(
                    packageName = packageName,
                    theme = theme,
                    hasOverlays = samples.any { it.isOverlay },
                    clicks = theme.removeSuffix("Theme").takeIf { hasClickEffects },
                )
        }
        samples.forEach { sample ->
            files["${sample.function}Sample.kt"] =
                sampleFile(sample, graph.filter { it.from == sample.function })
        }
        if (files.values.any { ".${PenpotTextBaseline.ScreensFunction}(" in it }) {
            files[PenpotTextBaseline.ScreensFile] = PenpotTextBaseline.screensFile(packageName)
        }
        if (files.values.any { "${PenpotTextDecoration.ScreensFunction}(" in it }) {
            files[PenpotTextDecoration.ScreensFile] = PenpotTextDecoration.screensFile(packageName)
        }
        if (files.values.any { ".${PenpotTextWidth.ScreensFunction}(" in it }) {
            files[PenpotTextWidth.ScreensFile] = PenpotTextWidth.screensFile(packageName)
        }
        if (files.values.any { ".${PenpotPictureGlow.Function}(" in it }) {
            val prefix: String = theme.removeSuffix("Theme")
            files[PenpotPictureGlow.ScreensFile] =
                PenpotPictureGlow.screensFile(packageName, prefix)
            if (!componentsGlow) {
                val design: PenpotGeneratedFile = PenpotPictureGlow.designFile(prefix, packageName)
                files[design.fileName] = design.content
            }
        }
        val navigation: PenpotNavigationRules.Result = PenpotNavigationRules.check(root)
        violations += navigation.violations
        val texts: PenpotGeneratedStrings? = strings?.generated { violations += it }
        if (texts != null && strings != null) {
            files.replaceAll { _, code -> strings.resolved(code) }
            if (files.isNotEmpty()) {
                files[PenpotStrings.File] = PenpotStrings.helpers(packageName)
            }
        }
        return PenpotGeneratedScreens(
            files,
            generated,
            violations.toList(),
            warnings.toList(),
            lacks.toList(),
            links.toList(),
            unlinked.toList(),
            underConstruction.toList(),
            texts,
            mismatches.toList(),
            faulty.toList(),
            notes.mapValues { it.value.toList() },
            PenpotHandChanges.groups(
                changedByHand.map { it.second } +
                    mains.values.flatten().flatMap(handChanges::changes)
            ),
            missing =
                missingClicks
                    .filter { it.first != null }
                    .groupBy({ it.first }, { it.second })
                    .map { (screen, clicks) ->
                        PenpotMissingScreen(screen, clicks.distinct())
                    } +
                    missingClicks
                        .filter { it.first == null }
                        .map { PenpotMissingScreen(null, listOf(it.second)) },
            leaving = leaving.distinct(),
            tabChoices = tabChoices.distinct(),
            closedStates = navigation.closedStates,
            loose = PenpotLoosePieces.check(root.objects("screens"), designedMains),
        )
    }

    private fun isUnderConstruction(screen: JsonObject): Boolean =
        PenpotUnderConstruction.isMarked(screen.strings("marks"))

    /** Each board is in the Penpot file of its width, and has a file of its own in the project. */
    private fun checkFiles() {
        val boards: List<JsonObject> = root.objects("screens")
        fun JsonObject.board(): String = "${string("screen")} [${string("width")}]"
        fun report(board: JsonObject, message: String) {
            violations += PenpotScreenViolation(board.board(), PenpotScreenRule.Boards, message)
        }
        boards.forEach { board ->
            val width: String = board.string(PenpotScreensExtractor.FileWidthKey) ?: return@forEach
            report(
                board,
                "it is in `${board.string("file")}`, the Penpot file of the `[$width]` boards: rename it, or move it to the file of its width",
            )
        }
        boards
            .groupBy(PenpotScreenFiles::path)
            .filterValues { same -> same.distinctBy { it.string("screen") }.size > 1 }
            .forEach { (path, same) ->
                report(
                    same.first(),
                    "${same.map { it.board() }.distinct().joinToString(" and ") { "`$it`" }} have the same file, `$path`: rename one",
                )
            }
    }

    /**
     * If the notice of the screens under construction can be drawn: the only component marked with
     * `@under-construction`, with a list of buttons, `destinations[]`. If there are several, or if
     * it [isUsed] and there is none or it isn't as it has to be, it is a violation, said once and
     * not in each screen.
     */
    private fun checkNotice(isUsed: Boolean): Boolean {
        val notices: List<String> = root.strings(PenpotUnderConstruction.NoticesKey)
        val mark: String = PenpotMarks.mark(PenpotMarks.UnderConstruction)
        val list: String = PenpotUnderConstruction.DestinationsList
        val button: String = PenpotMarks.mark(PenpotMarks.Clickable, PenpotClickable.Button.value)
        fun wrong(message: String, cause: String? = null): Boolean {
            violations +=
                PenpotScreenViolation("Screens", PenpotScreenRule.Marks, message, cause = cause)
            return false
        }
        val notice: String =
            when {
                notices.size > 1 ->
                    return wrong(
                        "${notices.joinToString(" and ") { "`$it`" }} are marked as `$mark`, and the notice of the screens under construction is one component: keep the mark in one"
                    )
                !isUsed -> return true
                else ->
                    notices.singleOrNull()
                        ?: return wrong(
                            "there are screens marked as `$mark`, and no component is their notice: write `$mark` in the annotation of the main of one, with the board `$list` for its buttons, and run `updatePenpotScreens` and `updatePenpotComponents`"
                        )
            }
        val api: PenpotComponentApi =
            apis[notice]
                ?: return wrong(
                    "`$notice` is the notice of the screens under construction, and it isn't generated: fix its violations, or include it",
                    cause = notice.takeIf { it in failed },
                )
        if (api.parameters.none { it.layer == list }) {
            return wrong(
                "`$notice` is the notice of the screens under construction, and it has no board `$list`: add it, with a copy of a component marked as `$button`, which is the button of each screen that they go to"
            )
        }
        val isClicked: Boolean =
            mains[notice].orEmpty().all { main ->
                val item: JsonObject? =
                    find(main, list)?.objects("children")?.firstOrNull { it.child("copy") != null }
                item == null || apis[item.child("copy")?.string("component")]?.hasClick == true
            }
        if (!isClicked) {
            return wrong(
                "the copy in `$list` of `$notice` isn't clicked: make it a copy of a component marked as `$button`"
            )
        }
        return true
    }

    private val PenpotComponentApi.hasClick: Boolean
        get() = parameters.any { it.name == ClickCallback }

    /**
     * The sample of the screen [function], drawn with [widths]: [body] calls it, and [actions] is
     * the class of the clicks that its links run, null if none goes anywhere.
     */
    private class Sample(
        val function: String,
        val widths: List<String>,
        val body: String,
        val actions: String?,
        /** The boards of its widths, as their references are drawn. */
        val boards: Map<String, PenpotScreenBoard>,
        /** The kind of each board of an overlay, by width, empty for a screen. */
        val kinds: Map<String, PenpotOverlayKind>,
        /** The imports of the screen, which the items of the lists of [body] need too. */
        val imports: Set<String>,
        /** If a click of it goes to another screen, or back. */
        val hasLinks: Boolean,
        /** The screens that it opens at a level under its own one: see [PenpotScreenParts]. */
        val details: Set<String>,
    ) {
        val isOverlay: Boolean = kinds.isNotEmpty()

        /** What its declarations start with, as `homeScreen`. */
        val variable: String = function.replaceFirstChar(Char::lowercaseChar)

        /** If the board of [width] is only a part of its window: a dialog, a menu or a panel. */
        fun isPartOfWindow(width: String): Boolean {
            val kind: PenpotOverlayKind = kinds[width] ?: return false
            return kind == PenpotOverlayKind.Dialog ||
                kind == PenpotOverlayKind.Menu ||
                kind.isAtSide(width)
        }
    }

    /** A link of the sample of the screen [from], in the boards of [widths]. */
    private data class GraphLink(
        val from: String,
        val text: String?,
        val to: String?,
        val widths: List<String>,
    )

    /**
     * Where a click goes in the prototype of the design: to the screen [screen], or back to the
     * previous one if it is null. [text] is the first text of the layer that is clicked.
     */
    private data class Link(val screen: String?, val text: String?) {
        override fun toString(): String = screen?.let { "`$it`" } ?: "back"
    }

    /** What a click is instead of a link, from its mark. */
    private enum class MarkKind(val mark: String) {
        External(PenpotMarks.External),
        Missing(PenpotMarks.Missing),
        Action(PenpotMarks.Action),
    }

    /** A click that leaves the app, or goes to a screen not drawn yet, or is the app's own. */
    private data class ClickMark(val kind: MarkKind, val text: String?) {

        /** As it is written, as `@external: Google`. */
        override fun toString(): String = "`${PenpotMarks.mark(kind.mark, text)}`"

        /** What it says as the documentation of the callback of the click. */
        fun doc(): String =
            when (kind) {
                MarkKind.Action ->
                    text?.trim()?.takeIf(String::isNotEmpty)?.let {
                        if (it.last() in ".!?") it else "$it."
                    } ?: "an action of the app, and not a navigation."
                MarkKind.External -> "leaves the app to `$text`."
                MarkKind.Missing ->
                    text?.let { "goes to `$it`, which isn't drawn yet." }
                        ?: "goes to a screen that isn't drawn yet."
            }

        companion object {
            fun of(interaction: JsonObject): ClickMark? =
                when (interaction.string("action")) {
                    PenpotScreenLinks.External ->
                        ClickMark(MarkKind.External, interaction.string("name"))
                    PenpotScreenLinks.Missing ->
                        ClickMark(MarkKind.Missing, interaction.string("name"))
                    PenpotScreenLinks.App -> ClickMark(MarkKind.Action, interaction.string("text"))
                    else -> null
                }
        }
    }

    /** What [Screen.link] read of a click: if it has any mark or link, and the one that it is. */
    private class ClickInfo(val marked: Boolean, val marker: ClickMark?)

    /** A click of an item of a list: the items are of the caller, but each one has its answer. */
    private data class ItemClick(
        /** The layers down to what is clicked, as `list › row`. */
        val layers: List<String>,
        /** What the item says, to tell it from the other ones. */
        val text: String?,
        val hasLink: Boolean,
        val marked: Boolean,
        val marker: ClickMark?,
        /** It is a tab, which goes to a screen or only changes the one where it is. */
        val isTab: Boolean,
    ) {
        val isAnswered: Boolean
            get() = hasLink || marked || marker != null
    }

    // region screen

    /** A parameter of a screen: a text, a value or a callback of a layer of a board. */
    private class Leaf(
        /** The names of the copies down to the layer, as `auth-log-in`, `passkey`. */
        val path: List<String>,
        /** The name of the parameter in its component, as `label` or `onClick`, or of the text. */
        val local: String,
        val type: String,
        /** The value of the design, for the samples, null if the design doesn't give it. */
        val sample: String?,
        /** The imports of [type]. */
        val imports: Set<String> = emptySet(),
        /** What it is, for the documentation of the screen, if it isn't a text nor a value. */
        val doc: String? = null,
        /** Its name says its layer always, as `monthState`, and not only between other ones. */
        val saysLayer: Boolean = false,
        /** The layer of the component that is clicked, as `back`, null for the whole copy. */
        val clicked: String? = null,
        /** The app doesn't have to give it: null is what the design draws. */
        val isOptional: Boolean = false,
    ) {
        val key: String = (path + local).joinToString("/")

        /** The names of the copies down to the layer that is clicked, as `top-bar › back`. */
        val layers: List<String> = path + listOfNotNull(clicked)

        fun withSample(sample: String): Leaf =
            Leaf(path, local, type, sample, imports, doc, saysLayer, clicked)

        fun withDoc(doc: String): Leaf =
            Leaf(path, local, type, sample, imports, doc, saysLayer, clicked)

        val isCallback: Boolean =
            local.startsWith("on") && local.getOrNull(2)?.isUpperCase() == true

        /** The name with the last [count] names of the path. */
        fun name(count: Int): String {
            val names: List<String> = path.takeLast(count)
            return if (isCallback) {
                "on" + names.joinToString("") { it.toPascalName() } + local.removePrefix("on")
            } else {
                (names + local).filter(String::isNotEmpty).joinToString(" ").toParameterName()
            }
        }
    }

    /** What a click of a copy does, as its design says. */
    private class ClickAction(
        /** The names of the layers from the board down to the copy of the board clicked. */
        val layers: List<String>,
        /** The texts and the icons of what is clicked, by parameter, and where it links. */
        val texts: Map<String, String>,
        val icons: Map<String, String>,
        val link: Link?,
    ) {
        override fun toString(): String {
            val does: List<String> =
                texts.values.map { "says `$it`" } +
                    icons.values.map { "draws `${it.substringAfterLast(".")}`" } +
                    listOfNotNull(link?.let { "goes ${if (it.screen == null) "" else "to "}$it" })
            return "`${layers.takeLast(2).joinToString(" › ")}` ${does.joinToString(", ")}"
        }
    }

    /** Where a link is written, from the one that wins to the last one. */
    private enum class Origin {
        Prototype,
        Name,
        Main;

        companion object {
            fun of(link: JsonObject): Origin =
                when {
                    link.string(PenpotScreenLinks.MarkKey) == null -> Prototype
                    link.flag(PenpotScreenLinks.OfMainKey) == true -> Main
                    else -> Name
                }
        }
    }

    private inner class Screen(
        val name: String,
        /** The Penpot names of its boards, by width, as `Share (sheet)` for an overlay. */
        val boardNames: Map<String, String>,
        /** The kind of each board of an overlay, by width, empty for a screen. */
        val kinds: Map<String, PenpotOverlayKind>,
        /** The widths whose boards are under construction. */
        val unfinished: Set<String>,
        /**
         * The widths whose boards are under construction and are read whole, to check them: only
         * the clicks that the screen under construction draws answer for what they do.
         */
        val unchecked: Set<String> = emptySet(),
        /** All of its boards are under construction. */
        val isUnfinished: Boolean,
    ) {

        val function: String = PenpotOverlayKind.function(name)

        val isOverlay: Boolean = kinds.isNotEmpty()

        /** If a board of the screen has bars pinned over it, drawn by `PenpotScreenBars`. */
        var usesBars: Boolean = false

        /** If a board has a stroke only at some sides, drawn by `penpotScreenSideBorder`. */
        var usesSideBorder: Boolean = false

        /** If a layer spreads its layers with a gap, drawn by `PenpotScreenMinimumGap`. */
        var usesMinimumGap: Boolean = false

        val leaves: MutableMap<String, Leaf> = linkedMapOf()

        /** The items of the lists of the wide board that aren't the ones of the narrow one. */
        private val wideItems: MutableMap<String, String> = mutableMapOf()

        val imports: MutableSet<String> =
            sortedSetOf("androidx.compose.runtime.Composable", "androidx.compose.ui.Modifier")

        private var problems: MutableList<PenpotScreenViolation> = mutableListOf()

        /** The layers of the board down to the one that is drawing, by name. */
        private val layerNames: MutableList<String> = mutableListOf()

        /** The values that the design doesn't give, so the screen has no sample. */
        val lacks: MutableSet<String> = linkedSetOf()

        private var label: String = name

        /** The board that is drawing, which the paths of its layers start from. */
        private var currentBoard: JsonObject? = null

        /** The board that is drawing is under construction. */
        private var isBoardUnfinished: Boolean = false

        /** The kind of the board that is drawing, null in a screen. */
        private var boardKind: PenpotOverlayKind? = null

        /** The width of the board that is drawing, if what changes in it with a screen fades. */
        private var partsWidth: String? = null

        /** The layer that is drawing is inside a part, or is one. */
        private var isInPart: Boolean = false

        /** The modifier of the part that is starting, which its first modifiers take. */
        private var partModifier: String? = null

        /** The board that is drawing is a panel at a side of the window. */
        private var isAtSide: Boolean = false

        /** The body of the board of [width], or null if it breaks a rule. */
        fun variant(width: String, board: JsonObject): String? {
            label = "${boardNames[width] ?: name} [$width]"
            problems = mutableListOf()
            overridden(board)
            changedByHand += handChanges.changes(board).map { label to it }
            outdated(board)
            val marked: JsonObject? =
                stringRules?.marked(board, isMain = false) { problem(PenpotScreenRule.Marks, it) }
            return draw(width, marked ?: board)
        }

        private fun draw(width: String, board: JsonObject): String? {
            currentBoard = board
            isBoardUnfinished = width in unfinished
            boardKind = kinds[width]
            isAtSide = boardKind?.isAtSide(width) == true
            partsWidth = width.takeIf { !isOverlay && screenParts.hasShared(it) }
            isInPart = false
            consumed.clear()
            variantLinks.clear()
            variantClicks.clear()
            variantItemLinks.clear()
            variantMarks.clear()
            variantItems.clear()
            kept = PenpotUnderConstruction.kept(board).takeIf { width in unchecked }
            variantSamples.clear()
            submitButtons.clear()
            submitFields.clear()
            startFocus.clear()
            usesFocusManager = false
            variantActions.clear()
            placedNames = screenNames.of(board)
            placedLists = screenNames.lists(board)
            boxed.clear()
            val state = DrawnState()
            val drawn: String = keys(rootCode(board))
            sharedClicks()
            checkParameters()
            screenNames.numbered(board).forEach { (name, count) ->
                warnings +=
                    "$label: $count layers are named `$name`, so their parameters are numbered in their order, as `$name` and `$name 2`: name each layer after what it is to choose their names"
            }
            // A fault of the board itself, as of its layout, leaves only its name and its links
            val code: String =
                if (!state.hasFaults()) drawn
                else {
                    state.restore()
                    imports += "androidx.compose.foundation.layout.fillMaxSize"
                    faultCode(board, listOf("fillMaxSize()"), indent = 1, modifier = "modifier")
                }
            // The links of a board that isn't generated are checked too
            checkedLeaves += leaves
            variantLinks.forEach { (key, link) ->
                checkedLinks.getOrPut(key, ::linkedMapOf)[width] = link
            }
            variantClicks.forEach { checkedClicks.getOrPut(it, ::linkedSetOf) += width }
            unconsumed(board)
            violations += problems.distinct()
            if (width == Widths.last()) {
                variantSamples.forEach { (key, items) ->
                    val leaf: Leaf = leaves[key] ?: return@forEach
                    if (leaf.type.startsWith("List<") && items != null && items != leaf.sample) {
                        wideItems[key] = items
                    }
                }
            }
            variantLinks.forEach { (key, link) ->
                linksByWidth.getOrPut(key, ::linkedMapOf)[width] = link
            }
            variantItemLinks
                .filterValues { it.isNotEmpty() }
                .forEach { (key, links) ->
                    itemLinksByWidth.getOrPut(key, ::linkedMapOf)[width] = links
                }
            variantClicks.forEach { key -> clicksByWidth.getOrPut(key, ::linkedSetOf) += width }
            variantMarks.forEach { (key, marker) ->
                marksByWidth.getOrPut(key, ::linkedMapOf)[width] = marker
                // What the callback does, as the design says it
                val leaf: Leaf? = leaves[key]
                if (marker != null && leaf != null) leaves[key] = leaf.withDoc(marker.doc())
            }
            itemClicks += variantItems
            return code
        }

        // region links

        /** The layers whose links are callbacks of the screen, to report the other ones. */
        private val consumed: MutableSet<JsonObject> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        private val variantLinks: MutableMap<String, Link> = linkedMapOf()

        /** The links of the items of the lists of the board that is drawing, by leaf. */
        private val variantItemLinks: MutableMap<String, List<Link>> = linkedMapOf()

        private val variantClicks: MutableSet<String> = linkedSetOf()

        /** The links of the clicks of the screen, by leaf and width. */
        private val linksByWidth: MutableMap<String, MutableMap<String, Link>> = linkedMapOf()

        /** The clicks of the screen, by leaf, with the widths whose boards have them. */
        private val clicksByWidth: MutableMap<String, MutableSet<String>> = linkedMapOf()

        /** The values, the links and the clicks of all the boards, also the ones that fail. */
        private val checkedLeaves: MutableMap<String, Leaf> = linkedMapOf()

        private val checkedLinks: MutableMap<String, MutableMap<String, Link>> = linkedMapOf()

        private val checkedClicks: MutableMap<String, MutableSet<String>> = linkedMapOf()

        /** The link of each click of the screen, the one of any of its boards. */
        private val resolved: MutableMap<String, Link> = linkedMapOf()

        /**
         * The links of the items of each list, by the leaf of its items and by width. The items are
         * of the caller, which gives them their clicks, so only the sample has these links.
         */
        private val itemLinksByWidth: MutableMap<String, MutableMap<String, List<Link>>> =
            linkedMapOf()

        /** The links of the items of the list that is drawing. */
        private var itemLinks: MutableList<Link> = mutableListOf()

        /** The items of each list by the leaf of what draws one, whose documentation has them. */
        private val itemsOf: MutableMap<String, String> = mutableMapOf()

        /**
         * The click of an item in the sample of its list: [linkCall], once the routes are known.
         */
        private fun itemClick(
            node: JsonObject,
            leaf: Leaf,
            others: Collection<JsonObject> = emptyList(),
            isChoice: Boolean = false,
            isTab: Boolean = false,
        ): Leaf {
            val link: Link? = link(node, leaf, others)
            val click: ClickInfo = lastClick
            // A click of a screen under construction that its code doesn't have has no answer
            val isExempt: Boolean = kept?.let { node !in it } == true
            // A radio, a checkbox or a switch only changes the screen where it is
            val isAnswered: Boolean = isChoice && link == null && !click.marked
            if (!isExempt && !isAnswered) {
                variantItems +=
                    ItemClick(
                        layers = leaf.layers,
                        text = text(node),
                        hasLink = link != null,
                        marked = click.marked,
                        marker = click.marker,
                        isTab = isTab,
                    )
            }
            link ?: return leaf
            itemLinks += link
            return leaf.withSample(itemMark(link.screen))
        }

        private fun itemMark(screen: String?): String = "\u0003${screen.orEmpty()}\u0003"

        /**
         * The links of the items of a list in the sample, which are the ones of its first board.
         */
        private fun sampleItemLinks(key: String): List<Link> =
            itemLinksByWidth[key]?.values?.first().orEmpty()

        /**
         * Where the clicks of the items of a list go in the design, as "`Home` goes to `Start`".
         */
        private fun describeItems(key: String): String? {
            val links: List<Link> = sampleItemLinks(itemsOf[key] ?: return null)
            if (links.isEmpty()) return null
            return "draws an item, which has its own click. In the design, " +
                links.distinct().joinToString(", ", postfix = ".") { link ->
                    val item: String = link.text?.let { "`$it`" } ?: "the one without a text"
                    "$item goes ${link.screen?.let { "to `$it`" } ?: "back"}"
                }
        }

        /** The widths of the boards that have each resolved link, as `narrow`. */
        private val resolvedWidths: MutableMap<String, List<String>> = linkedMapOf()

        /**
         * The click interactions of a copy that are its `onClick`: the ones of the copy and of its
         * layers, out of the copies inside it that are not icons or images, which are other calls,
         * and out of its [others] clicked, as `back`, which have a callback of their own.
         */
        private fun clicks(
            node: JsonObject,
            others: Collection<JsonObject> = emptyList(),
        ): List<Pair<JsonObject, JsonObject>> {
            val found: MutableList<Pair<JsonObject, JsonObject>> = mutableListOf()
            fun visit(layer: JsonObject, isRoot: Boolean) {
                if (others.any { it === layer }) return
                val copy: JsonObject? = layer.child("copy")
                if (
                    !isRoot &&
                        copy != null &&
                        copy.string("group") !in setOf(IconsGroup, ImagesGroup)
                )
                    return
                layer
                    .objects("interactions")
                    .filter { it.string("event") == null }
                    .forEach { found += layer to it }
                layer.objects("children").forEach { visit(it, isRoot = false) }
            }
            visit(node, isRoot = true)
            return found
        }

        /** The parameters of a component, with the ones that only some of its variants have. */
        private fun allParameters(api: PenpotComponentApi): List<PenpotComponentParameter> =
            api.parameters +
                api.sealed.values.flatMap { sealed ->
                    sealed.values.values.flatMap(PenpotComponentSealedValue::parameters)
                }

        /**
         * The layers of a copy that its component calls a callback of their own for, by callback,
         * as `back` for `onBackClick`, also the ones that only its variant has.
         */
        private fun clickedLayers(
            node: JsonObject,
            api: PenpotComponentApi,
        ): Map<String, JsonObject> {
            return allParameters(api)
                .mapNotNull { parameter ->
                    val layer: String? = LayerClick.find(parameter.doc)?.groupValues?.get(1)
                    layer?.let { find(node, it) }?.let { parameter.name to it }
                }
                .toMap()
        }

        /**
         * The click of the copy in a slot, [slot], that a component [node] doesn't call, as the one
         * of a button of a row that its component draws without a click: a link in the screen is a
         * click of the screen, which draws what is in the slot.
         */
        private fun ownClickOf(
            slot: JsonObject,
            node: JsonObject,
            api: PenpotComponentApi,
        ): Set<String> {
            val isOfComponent: Boolean = clickedLayers(node, api).values.any { it === slot }
            return if (isOfComponent || clicks(slot).isEmpty()) emptySet() else setOf(ClickCallback)
        }

        /**
         * The link of a click, the `onClick` of the copy [node] or the one of a layer of it: the
         * one of the prototype of the design, or else the one of a `@navigate` in the name of a
         * layer, or else the one of the annotation of its main.
         */
        private fun link(
            node: JsonObject,
            leaf: Leaf,
            others: Collection<JsonObject> = emptyList(),
        ): Link? {
            val clicks: List<Pair<JsonObject, JsonObject>> = clicks(node, others)
            clicks.forEach { consumed += it.first }
            record(node, leaf, clicks)
            val links: Map<Origin, List<Link>> =
                clicks
                    .filter { (_, interaction) ->
                        PenpotScreenLinks.ProblemKey !in interaction &&
                            interaction.string("action") !in PenpotScreenLinks.Markers
                    }
                    .groupBy({ Origin.of(it.second) }) { (_, interaction) ->
                        when (interaction.string("action")) {
                            // An overlay opens over the screen, as a dialog, a sheet or a drawer
                            "navigate",
                            "open-overlay",
                            "toggle-overlay" ->
                                Link(
                                    PenpotOverlayKind.screen(
                                        interaction.string("screen").orEmpty()
                                    ),
                                    text(node),
                                )
                            // An overlay closes as the screens go back, to the one under it
                            "back",
                            "close-overlay" -> Link(null, text(node))
                            else -> {
                                problem(
                                    PenpotScreenRule.Links,
                                    "`${leaf.layers.joinToString(" › ")}` has a `${interaction.string("action")}` interaction: only `navigate to`, `previous screen`, `open overlay` and `close overlay` are links of the screens",
                                )
                                return null
                            }
                        }
                    }
                    .mapValues { (_, links) -> links.distinctBy { it.screen } }
            val used: List<Link> = Origin.entries.firstNotNullOfOrNull(links::get).orEmpty()
            if (used.size > 1) {
                problem(
                    PenpotScreenRule.Links,
                    "`${leaf.layers.joinToString(" › ")}` links to ${used.joinToString(" and ")}: leave one",
                )
                return null
            }
            val link: Link = used.firstOrNull() ?: return null
            val other: Link? =
                links[Origin.Name].orEmpty().firstOrNull {
                    Origin.Prototype in links && it.screen != link.screen
                }
            if (other != null) {
                mismatches +=
                    PenpotScreenViolation(
                        label,
                        PenpotScreenRule.Links,
                        "`${leaf.layers.joinToString(" › ")}` links to $link in the prototype and to $other with `${PenpotMarks.mark(PenpotMarks.Navigate)}`, and the code goes to the first one: leave one",
                        layer = leaf.layers,
                    )
            }
            return link
        }

        /**
         * What a click on [node] is, from its marks, to report it: [marked] if it has any mark or
         * link, even a wrong one, and the one [marker] that says what it is instead of a link. The
         * clicks of a screen under construction that its code doesn't have are marked.
         */
        private fun record(
            node: JsonObject,
            leaf: Leaf,
            clicks: List<Pair<JsonObject, JsonObject>>,
        ) {
            val markers: List<ClickMark> =
                clicks
                    .map { it.second }
                    .filter {
                        PenpotScreenLinks.ProblemKey !in it &&
                            it.string("action") in PenpotScreenLinks.Markers
                    }
                    .mapNotNull(ClickMark::of)
                    .distinct()
            if (markers.size > 1) {
                problem(
                    PenpotScreenRule.Navigation,
                    "`${leaf.layers.joinToString(" › ")}` has ${markers.joinToString(" and ")}: leave one",
                )
            }
            val isExempt: Boolean = kept?.let { node !in it } == true
            val info =
                ClickInfo(
                    isExempt || clicks.isNotEmpty(),
                    markers.firstOrNull().takeIf { !isExempt },
                )
            lastClick = info
            if (
                literal == 0 &&
                    info.marked &&
                    (leaf.key !in variantMarks || variantMarks[leaf.key] == null)
            ) {
                variantMarks[leaf.key] = info.marker
            }
        }

        /** What the last click that [link] read is. */
        private var lastClick: ClickInfo = ClickInfo(marked = false, marker = null)

        /** The layers that a screen under construction draws, if only these are checked. */
        private var kept: Set<JsonObject>? = null

        /** The marks of each click of the board that is drawing, by leaf; null if it has none. */
        private val variantMarks: MutableMap<String, ClickMark?> = linkedMapOf()

        /** The clicks of the items of the lists of the board that is drawing. */
        private val variantItems: MutableSet<ItemClick> = linkedSetOf()

        /** The marks of the clicks of the screen, by leaf and width. */
        private val marksByWidth: MutableMap<String, MutableMap<String, ClickMark?>> = linkedMapOf()

        /** The clicks of the items of the lists of all the boards, each one once. */
        private val itemClicks: MutableSet<ItemClick> = linkedSetOf()

        /** The clicks of radios, checkboxes and switches, which need no destination. */
        private val choiceClicks: MutableSet<String> = linkedSetOf()

        /** Reports the links of the layers that aren't clicks of copies, which go nowhere. */
        private fun unconsumed(node: JsonObject, path: List<String> = emptyList()) {
            val here: List<String> = path + node.string("name").orEmpty()
            val told: MutableSet<String> = mutableSetOf()
            node.objects("interactions").forEach { interaction ->
                val problem: String? = interaction.string(PenpotScreenLinks.ProblemKey)
                if (problem != null) {
                    // The marks that contradict each other have the same words, and are said once
                    if (!told.add(problem)) return@forEach
                    violations +=
                        PenpotScreenViolation(
                            label,
                            PenpotScreenRule.Links,
                            "`${here.drop(1).joinToString(" › ")}` has `${interaction.string(PenpotScreenLinks.MarkKey)}`, which $problem",
                            layer = here.drop(1),
                        )
                } else if (node !in consumed) {
                    val what: String =
                        when {
                            interaction.string("event") != null ->
                                "a `${interaction.string("event")}` interaction"
                            interaction.string(PenpotScreenLinks.MarkKey) != null &&
                                interaction.string("action") in PenpotScreenLinks.Markers ->
                                "`${interaction.string(PenpotScreenLinks.MarkKey)}`"
                            else ->
                                "a link to ${interaction.string("screen")?.let { "`$it`" } ?: "back"}"
                        }
                    mismatches +=
                        PenpotScreenViolation(
                            label,
                            PenpotScreenRule.Links,
                            "`${here.drop(1).joinToString(" › ")}` has $what, but it isn't a click of a copy, so it goes nowhere: mark the layer with `@${PenpotMarks.Clickable}` in its component, or remove the link",
                            layer = here.drop(1),
                        )
                }
            }
            node.objects("children").forEach { unconsumed(it, here) }
        }

        /** The link of a click is the same in every board with the click, and goes to a screen. */
        fun checkLinks(screens: Set<String>) {
            for ((key: String, byWidth: Map<String, Link>) in checkedLinks) {
                linkProblem(byWidth, checkedClicks[key].orEmpty(), screens)?.let { message ->
                    val path: List<String> = checkedLeaves[key]?.layers.orEmpty()
                    violations +=
                        PenpotScreenViolation(
                            name,
                            PenpotScreenRule.Links,
                            "`${path.joinToString(" › ")}` $message",
                            layer = path,
                        )
                }
            }
        }

        private fun linkProblem(
            byWidth: Map<String, Link>,
            clickWidths: Set<String>,
            screens: Set<String>,
        ): String? {
            val link: Link = byWidth.values.first()
            // Each board has its own links: a click linked in one board only is a mismatch
            val missing: List<String> = clickWidths.filter { it !in byWidth }
            return when {
                byWidth.values.distinctBy { it.screen }.size > 1 ->
                    "links to ${byWidth.entries.joinToString(" and ") { "${it.value} in `[${it.key}]`" }}: link both boards to the same screen"
                missing.isNotEmpty() ->
                    "links to $link only in ${byWidth.keys.joinToString(" ") { "`[$it]`" }}: link it in ${missing.joinToString(" ") { "`[$it]`" }} too, or remove the link"
                link.screen != null && link.screen !in screens ->
                    "links to ${PenpotOverlayKind.unnamed(link.screen)}"
                else -> null
            }
        }

        /**
         * The link of each click of the boards that are generated: see [checkLinks]. A click that
         * has neither a link nor a mark is a fault, and one with a mark says what it is instead.
         */
        fun resolveLinks(screens: Set<String>) {
            for ((key: String, clickWidths: Set<String>) in clicksByWidth) {
                val byWidth: Map<String, Link> = linksByWidth[key].orEmpty()
                val marks: Map<String, ClickMark?> = marksByWidth[key].orEmpty()
                val leaf: Leaf = leaves[key] ?: continue
                val where: String = "`${leaf.layers.joinToString(" › ")}`"
                val local: String = names.getValue(key)
                val markers: Map<String, ClickMark> =
                    marks.mapNotNull { (width, marker) -> marker?.let { width to it } }.toMap()
                if (markers.isNotEmpty()) {
                    if (!checkMarkers(leaf, clickWidths, byWidth, markers)) continue
                } else if (byWidth.isEmpty()) {
                    if (key in choiceClicks) continue
                    if (kinds.isNotEmpty() && PenpotOverlayExits.isCloseName(leaf.layers)) {
                        warnings +=
                            "$name: $where looks like what closes the overlay, and it has no link, so a click on it does nothing: give it the interaction `Close overlay` in ${clickWidths.joinToString(" and ") { "`[$it]`" }}"
                    }
                    // A click with a mark that is wrong has already been told
                    if (marks.isNotEmpty()) continue
                    unlinked +=
                        "$name: $where `$local` (${clickWidths.joinToString(" ") { "[$it]" }})"
                    violations +=
                        PenpotScreenViolation(
                            name,
                            PenpotScreenRule.Navigation,
                            "$where has no link nor mark in ${clickWidths.joinToString(" and ") { "`[$it]`" }}: link it in the prototype, or write in its name `${PenpotMarks.mark(PenpotMarks.Navigate, "<screen>")}`, `${PenpotMarks.mark(PenpotMarks.External, "<where>")}`, `${PenpotMarks.mark(PenpotMarks.Missing)}` or `${PenpotMarks.mark(PenpotMarks.Action)}`",
                            layer = leaf.layers,
                        )
                    continue
                }
                if (byWidth.isEmpty()) continue
                if (linkProblem(byWidth, clickWidths, screens) != null) continue
                val link: Link = byWidth.values.first()
                if (link.screen != null && link.screen !in routes) {
                    warnings +=
                        "$name: $where links to `${link.screen}`, which has no sample, so its sample goes nowhere"
                }
                links += "$name: $where → $link (${byWidth.keys.joinToString(" ") { "[$it]" }})"
                resolved[key] = link
                resolvedWidths[key] = byWidth.keys.toList()
            }
        }

        /**
         * Checks the [markers] of a click, by width, with its links: they say the same in every
         * width, and only the one that leaves the app has a link, the one back. It reports the
         * screens that aren't drawn and the clicks that leave without coming back. False if the
         * click has no link to follow.
         */
        private fun checkMarkers(
            leaf: Leaf,
            clickWidths: Set<String>,
            byWidth: Map<String, Link>,
            markers: Map<String, ClickMark>,
        ): Boolean {
            val where: String = "`${leaf.layers.joinToString(" › ")}`"
            val marker: ClickMark = markers.values.first()
            fun widths(of: Collection<String>): String = of.joinToString(" and ") { "`[$it]`" }
            fun fault(message: String): Boolean {
                violations +=
                    PenpotScreenViolation(
                        name,
                        PenpotScreenRule.Navigation,
                        "$where $message",
                        layer = leaf.layers,
                    )
                return false
            }
            val other: List<String> = markers.filterValues { it != marker }.keys.toList()
            val bare: List<String> = clickWidths.filter { it !in markers && it !in byWidth }
            val links: List<String> = byWidth.keys.toList()
            when {
                other.isNotEmpty() ->
                    return fault(
                        "has $marker in ${widths(markers.filterValues { it == marker }.keys)} and another mark in ${widths(other)}: write the same in every width"
                    )
                bare.isNotEmpty() ->
                    return fault(
                        "has $marker only in ${widths(markers.keys)}: write it in ${widths(bare)} too, or remove it"
                    )
                marker.kind != MarkKind.External && links.isNotEmpty() ->
                    return fault(
                        "has $marker in ${widths(markers.keys)} and a link in ${widths(links)}: a click does one thing, so keep one"
                    )
            }
            val place = "$name: $where"
            when (marker.kind) {
                MarkKind.Missing -> {
                    reportMissing(marker.text, place)
                    if (!allowsMissing) fault(missingFault(marker))
                    return false
                }
                MarkKind.External -> {
                    if (byWidth.isNotEmpty()) return true
                    leaving += "$place → `${marker.text}`"
                    return false
                }
                MarkKind.Action -> return false
            }
        }

        private fun missingFault(marker: ClickMark): String =
            "has $marker: ${marker.text?.let { "the screen `$it`" } ?: "the screen"} isn't drawn yet. Draw it and link the click, or let the build go on without it with `allowsMissing` in `screens {}` or `-Ppenpot.allowMissing=true`"

        /** Keeps a click that asks for a screen that isn't drawn, to say it in the report. */
        private fun reportMissing(screen: String?, click: String) {
            if (screen == null) missingClicks += null to click else missingClicks += screen to click
        }

        /**
         * The clicks of the items of the lists, whose callbacks are the ones of the caller: each
         * one has a link or a mark of its own, and nothing is taken from the items next to it. Tabs
         * where none has one are the options of a choice, as the two of a segmented control, and
         * they are told in the report.
         */
        fun resolveItemClicks() {
            val choices: Set<List<String>> =
                itemClicks
                    .groupBy { it.layers }
                    .filterValues { items -> items.all { it.isTab && !it.isAnswered } }
                    .keys
            choices.forEach { layers -> tabChoices += "$name: `${layers.joinToString(" › ")}`" }
            for (click: ItemClick in itemClicks) {
                if (click.layers in choices) continue
                val where = "`${click.layers.joinToString(" › ")}`"
                val item: String = click.text?.let { " `$it`" }.orEmpty()
                val place = "$name: $where$item"
                fun fault(message: String) {
                    violations +=
                        PenpotScreenViolation(
                            name,
                            PenpotScreenRule.Navigation,
                            "$where, the item$item, $message",
                            layer = click.layers,
                        )
                }
                val marker: ClickMark? = click.marker
                when {
                    marker == null && !click.marked && !click.hasLink -> {
                        unlinked += "$name: the item$item of $where"
                        fault(
                            "has no link nor mark: each item has its own, so link it in the prototype, or write in its name `${PenpotMarks.mark(PenpotMarks.Navigate, "<screen>")}`, `${PenpotMarks.mark(PenpotMarks.External, "<where>")}`, `${PenpotMarks.mark(PenpotMarks.Missing)}` or `${PenpotMarks.mark(PenpotMarks.Action)}`"
                        )
                    }
                    marker == null -> Unit
                    marker.kind != MarkKind.External && click.hasLink ->
                        fault("has $marker and a link: a click does one thing, so keep one")
                    marker.kind == MarkKind.Missing -> {
                        reportMissing(marker.text, place)
                        if (!allowsMissing) fault(missingFault(marker))
                    }
                    marker.kind == MarkKind.External && !click.hasLink ->
                        leaving += "$place → `${marker.text}`"
                    else -> Unit
                }
            }
        }

        /** Reports the links of the items, and the ones that their sample doesn't have. */
        fun resolveItemLinks(screens: Set<String>) {
            for ((key: String, byWidth: Map<String, List<Link>>) in itemLinksByWidth) {
                val list: String = leaves[key]?.path.orEmpty().joinToString(" › ")
                byWidth.values.flatten().distinct().forEach { link ->
                    val item: String = link.text?.let { " `$it`" }.orEmpty()
                    val widths: String =
                        byWidth.filterValues { link in it }.keys.joinToString(" ") { "[$it]" }
                    links += "$name: the item$item of `$list` → $link ($widths)"
                }
                val where = "$name: the items of `$list`"
                val sample: List<Link> = sampleItemLinks(key)
                val other: List<String> = byWidth.filterValues { it != sample }.keys.toList()
                if (other.isNotEmpty()) {
                    warnings +=
                        "$where have other links in `[${other.first()}]` than in " +
                            "`[${byWidth.keys.first()}]`, and their sample has the ones of the last one"
                }
                sample
                    .mapNotNull { it.screen }
                    .distinct()
                    .forEach { screen ->
                        when (screen) {
                            !in screens ->
                                warnings += "$where link to ${PenpotOverlayKind.unnamed(screen)}"
                            !in routes ->
                                warnings +=
                                    "$where link to `$screen`, which has no sample, so their sample goes nowhere"
                            else -> Unit
                        }
                    }
            }
        }

        /** The links of the sample of the screen: from its route, by text, to a route or back. */
        fun graph(): List<GraphLink> {
            fun of(link: Link, widths: List<String>): GraphLink? =
                if (link.screen == null) GraphLink(function, link.text, null, widths)
                else routes[link.screen]?.let { GraphLink(function, link.text, it, widths) }
            val clicks: List<GraphLink> = resolved.mapNotNull { (key, link) ->
                of(link, resolvedWidths[key].orEmpty())
            }
            val items: List<GraphLink> = itemLinksByWidth.flatMap { (key, byWidth) ->
                val sample: List<Link> = sampleItemLinks(key)
                val widths: List<String> = byWidth.filterValues { it == sample }.keys.toList()
                sample.distinct().mapNotNull { of(it, widths) }
            }
            return clicks + items
        }

        /**
         * The call of the sample for a click that goes to [screen], or back; null without a sample.
         */
        private fun linkCall(screen: String?): String? =
            if (screen == null) "back()"
            else routes[screen]?.let { "navigate(PenpotScreenRoutes.$it)" }

        /**
         * The calls of the sample for the clicks that go somewhere, by leaf: `back()` or
         * `navigate(PenpotScreenRoutes.HomeScreen)`, out of the links to screens without sample.
         */
        private val linkCalls: Map<String, String> by lazy {
            leaves.values
                .mapNotNull { leaf ->
                    val link: Link = resolved[leaf.key] ?: return@mapNotNull null
                    leaf.key to (linkCall(link.screen) ?: return@mapNotNull null)
                }
                .toMap()
        }

        /**
         * The class of the actions of the clicks that go somewhere, `HomeScreenActions`, which
         * `PenpotScreensNavigation` takes, or null if no click goes anywhere. Each one is a
         * `suspend () -> Boolean` that is true by default: the click goes where the design links
         * when it returns true, and stays when it returns false.
         */
        fun actions(): String? {
            if (linkCalls.isEmpty()) return null
            return buildString {
                append(
                    "/**\n * The actions of the clicks of [$function] that the prototype of the design links, for\n" +
                        " * [PenpotScreensNavigation]: a click runs its action, ignoring the other clicks until it\n" +
                        " * ends, and goes where the design links if it returns true, or stays if it returns false.\n" +
                        " * By default they return true, so the clicks go there at once.\n */\n"
                )
                append("internal class ${function}Actions(\n")
                linkCalls.keys.forEach { key ->
                    val leaf: Leaf = leaves.getValue(key)
                    val link: Link = resolved.getValue(key)
                    val where: String =
                        link.screen?.let { "it goes to the screen `$it`" } ?: "it goes back"
                    append("    /** ${describe(leaf).removeSuffix(".")}: $where. */\n")
                    append("    val ${names.getValue(key)}: suspend () -> Boolean = { true },\n")
                }
                append(")\n")
            }
        }

        // endregion

        fun problem(rule: PenpotScreenRule, message: String, cause: String? = null) {
            problems += PenpotScreenViolation(label, rule, message, layerNames.toList(), cause)
        }

        /**
         * A problem of what the layers of a board do together, as the button that Enter clicks:
         * they are drawn, as none of them is wrong by itself.
         */
        private fun boardProblem(rule: PenpotScreenRule, message: String) {
            boxed += problems.size
            problem(rule, message)
        }

        /** What [draw] draws of the layer [name]. */
        private inline fun <T> inLayer(name: String, draw: () -> T): T {
            layerNames += name
            return draw().also { layerNames.removeAt(layerNames.lastIndex) }
        }

        /**
         * Finds the problems of [layer], which has no place in its board: its size there isn't one
         * of them, as it is of the place that it lacks.
         */
        private fun checkUnplaced(layer: JsonObject) {
            if (layer.child("copy") != null && BarInsetMark in marks(layer)) return
            val fill = JsonPrimitive("fill")
            val placed: Map<String, JsonElement> =
                layer.filterKeys { it !in PlaceKeys } +
                    mapOf("layoutItemHSizing" to fill, "layoutItemVSizing" to fill)
            child(JsonObject(placed), Parent.Box, indent = 0)
        }

        /**
         * What a [layer] of a copy changes, the [groups] of its style, of the one of its component.
         */
        private fun changes(layer: JsonObject, groups: List<String>): String {
            fun size(shape: JsonObject): String =
                listOf("width", "height").joinToString(" × ") {
                    (shape.double(it) ?: 0.0).format()
                }
            val main: JsonObject? = layer.child(PenpotScreensExtractor.MainSizeKey)
            val styles: List<String> = groups.filter {
                it != PenpotComponents.SizeGroup || main == null
            }
            return listOfNotNull(
                    main?.let { "is ${size(layer)}, and not ${size(it)}," },
                    styles
                        .joinToString { PenpotLayerStyles.GroupNames[it] ?: "`$it`" }
                        .takeIf(String::isNotEmpty)
                        ?.let { "changes the $it" },
                )
                .joinToString(" and ") + if (styles.isEmpty()) " as in" else " of"
        }

        /**
         * Reports once in the [board] each component whose copies don't have its last changes,
         * which the code has.
         */
        private fun outdated(board: JsonObject) {
            fun isOutdated(layer: JsonObject): Boolean =
                layer.flag(PenpotScreensExtractor.OutdatedKey) == true ||
                    layer.objects("children").any(::isOutdated)
            fun components(layer: JsonObject): List<String> {
                val component: String? = layer.child("copy")?.string("component")
                return if (component == null) layer.objects("children").flatMap(::components)
                else listOfNotNull(component.takeIf { isOutdated(layer) })
            }
            components(board).distinct().sorted().forEach { component ->
                mismatches +=
                    PenpotScreenViolation(
                        label,
                        PenpotScreenRule.Copies,
                        "the copies of `$component` don't have its last changes: update the library in the Penpot file of the screen",
                    )
            }
        }

        /**
         * If the screen passes the style [group] of a [copy] of [own] to its composable, as its
         * padding: a copy in a board, and an item of a list or a slot of the [component] of [node],
         * which the screen draws, unless that slot gives it.
         */
        private fun isParameter(
            copy: JsonObject,
            own: String?,
            node: JsonObject,
            component: String?,
            group: String,
        ): Boolean {
            val (style: PenpotLayerStyle, parameter: String) =
                RootParameters.entries.firstOrNull { it.key.group == group } ?: return false
            val main: JsonObject? = mains[own].orEmpty().firstOrNull()
            if (PenpotLayerStyles.changes(copy, main)[style] != true) return false
            val takes: Boolean =
                apis[own]?.parameters.orEmpty().any {
                    it.name == parameter && it.hasDefault
                }
            if (!takes) return false
            if (component == null) return true
            return apis[component]?.let(::allParameters).orEmpty().any {
                when (it.content) {
                    PenpotComponentParameter.Content.List -> it.layer == node.string("name")
                    PenpotComponentParameter.Content.Slot ->
                        it.layer == copy.string("name") && parameter !in it.lambdaParameters
                    else -> false
                }
            }
        }

        /**
         * Reports the styles of the layers of the copies inside [node], one of [component], that
         * aren't the ones of the component: the code of the screen doesn't have them.
         */
        private fun overridden(node: JsonObject, component: String? = null) {
            // The component takes the widths of these items, as the cells of a row of a table
            val hasSizedItems: Boolean =
                apis[component]?.parameters.orEmpty().any {
                    it.content == PenpotComponentParameter.Content.ItemModifier &&
                        it.layer == node.string("name")
                } && PenpotItemSizes.Fixed !in PenpotItemSizes.widths(node)
            // The colors of a month are the ones of its date
            fun isMonth(component: String?): Boolean =
                apis[component]?.calendar?.view == PenpotCalendarView.Month
            val isMonth: Boolean = isMonth(component)
            fun isColorOfMonth(layer: JsonObject, group: String): Boolean {
                val style: PenpotLayerStyle =
                    PenpotLayerStyle.entries.firstOrNull { it.group == group } ?: return false
                // The card of a month inside another component, as the one of a date picker
                val card: String? = layer.child("copy")?.string("component")?.takeIf(::isMonth)
                val main: JsonObject? =
                    if (card != null) mains[card].orEmpty().firstOrNull()
                    else
                        apis[component]?.let {
                            mainLayer(it, layer.string("name").orEmpty().trim())
                        }
                return (isMonth || card != null) &&
                    PenpotLayerStyles.followsMonth(layer, main, style)
            }
            // The component takes the styles that a copy changes with a token
            fun isStyleParameter(layer: JsonObject, group: String): Boolean {
                val api: PenpotComponentApi = apis[component] ?: return false
                val name: String = layer.string("name").orEmpty().trim()
                val changes: Map<PenpotLayerStyle, Boolean> =
                    PenpotLayerStyles.changes(layer, mainLayer(api, name), isMonth).filterKeys {
                        it.group == group
                    }
                return changes.isNotEmpty() &&
                    changes.all { (style, hasToken) ->
                        hasToken &&
                            api.parameters.any { it.layer == name && it.layerStyle == style }
                    }
            }
            for (child: JsonObject in node.objects("children")) {
                if (child.flag("hidden") == true) continue
                val own: String? = child.child("copy")?.string("component")
                // A copy inside another one has the styles that its component gives it
                val owner: String? = component ?: own
                inLayer(child.string("name").orEmpty()) {
                    val changed: List<String> =
                        child.strings(PenpotScreensExtractor.ChangedKey).filterNot { group ->
                            isParameter(child, own, node, component, group) ||
                                isColorOfMonth(child, group) ||
                                isStyleParameter(child, group) ||
                                (hasSizedItems &&
                                    group == PenpotComponents.SizeGroup &&
                                    child.string("layoutItemVSizing") != "fix")
                        }
                    // A value without a token is one that no code can have
                    val main: JsonObject? =
                        mains[owner].orEmpty().firstNotNullOfOrNull {
                            if (own != null) it
                            else PenpotLayerStyles.find(it, child.string("name").orEmpty().trim())
                        }
                    val raw: Map<String, List<String>> =
                        PenpotLayerStyles.changes(child, main)
                            .filter { (style, hasToken) -> !hasToken && style.group in changed }
                            .keys
                            .mapNotNull { style ->
                                PenpotLayerStyles.withoutToken(child, style, hints)?.let {
                                    style.group to it
                                }
                            }
                            .groupBy({ it.first }, { it.second })
                    raw.values.flatten().forEach { value ->
                        mismatches +=
                            PenpotScreenViolation(
                                label,
                                PenpotScreenRule.Tokens,
                                "`${layerNames.joinToString(" › ")}` changes `$owner`, and $value, or reset it",
                                layerNames.toList(),
                            )
                    }
                    val others: List<String> = changed - raw.keys
                    val giver: String? =
                        child
                            .strings(PenpotItemStyles.GivenByKey)
                            .takeIf(List<String>::isNotEmpty)
                            ?.joinToString("` or of `")
                    if (others.isNotEmpty() && giver != null) {
                        val message: String =
                            "the main of `$giver` gives an item of its list another style: `${layerNames.drop(1).joinToString(" › ")}` ${changes(child, others)} `$owner`. Reset it in that main, or use there a component, or a variant, with that style"
                        if (itemMismatches.add(message)) {
                            mismatches +=
                                PenpotScreenViolation(
                                    label,
                                    PenpotScreenRule.Overrides,
                                    message,
                                    layerNames.toList(),
                                    cause = owner.takeIf { it in failed },
                                )
                        }
                    } else if (others.isNotEmpty()) {
                        mismatches +=
                            PenpotScreenViolation(
                                label,
                                PenpotScreenRule.Overrides,
                                "`${layerNames.joinToString(" › ")}` ${changes(child, others)} `$owner`: reset it, or add a variant to the component",
                                layerNames.toList(),
                                // One that isn't generated takes nothing of its copies
                                cause = owner.takeIf { it in failed },
                            )
                    }
                    if (own != null) {
                        shown(child, own)
                        cut(child, own)
                        sameNames(child, own)
                    }
                    // The screen paints its icons, and the ones of its lists, with their colors
                    val isPaintedIcon: Boolean =
                        child.child("copy")?.string("group") ==
                            PenpotComponents.DefaultIconsGroup &&
                            (component == null || node.string("name").orEmpty().endsWith("[]")) &&
                            PenpotScreenDrawings.colors(child).singleOrNull() != null
                    if (!isPaintedIcon) overridden(child, own ?: component)
                }
            }
        }

        /**
         * Reports the layers with one name that a [copy] of [component] changes in other ways, as
         * the width of only one of two `line`: they are one parameter of the component.
         */
        private fun sameNames(copy: JsonObject, component: String) {
            val api: PenpotComponentApi = apis[component] ?: return
            fun layers(node: JsonObject): List<JsonObject> =
                node
                    .objects("children")
                    .filter { it.child("copy") == null }
                    .flatMap {
                        if (it.flag("hidden") == true) emptyList() else listOf(it) + layers(it)
                    }
            val repeated: Map<String, List<JsonObject>> =
                layers(copy)
                    .groupBy { it.string("name").orEmpty().trim() }
                    .filterValues { it.size > 1 }
            for (parameter: PenpotComponentParameter in api.parameters) {
                val style: PenpotLayerStyle = parameter.layerStyle ?: continue
                val name: String = parameter.layer?.trim() ?: continue
                val same: List<JsonObject> = repeated[name] ?: continue
                // The ones of the component can differ: only what the copy changes counts
                val values: List<String?> = same.map { layer ->
                    layerStyle(layer, api, parameter).takeIf {
                        style.group in layer.strings(PenpotScreensExtractor.ChangedKey)
                    }
                }
                if (values.distinct().size == 1) continue
                mismatches +=
                    PenpotScreenViolation(
                        label,
                        PenpotScreenRule.Names,
                        PenpotLayerStyles.differ(component, name, style),
                        layerNames.toList(),
                    )
            }
        }

        /**
         * Reports the layers that a [copy] of [component] shows, its variant hides and the
         * composable doesn't take, as the detail of a row whose variant is the one without it: the
         * code doesn't draw them.
         */
        private fun shown(copy: JsonObject, component: String) {
            fun JsonObject.layer(name: String): JsonObject? =
                objects("children").firstOrNull { it.string("name") == name }
            val api: PenpotComponentApi = apis[component] ?: return
            val properties: JsonObject = copy.child("copy")?.child("properties").orEmpty()
            val variants: List<JsonObject> = mains[component].orEmpty()
            val main: JsonObject =
                variants.firstOrNull {
                    it.child("copy")?.child("properties").orEmpty() == properties
                } ?: return
            val layers: Set<String> =
                api.sealed
                    .flatMap { (property, sealed) ->
                        sealed.values[properties.string(property)]?.parameters.orEmpty()
                    }
                    .plus(api.parameters)
                    .mapNotNull { it.layer?.substringAfterLast(PathSeparator) }
                    .toSet()
            fun visit(layer: JsonObject, designed: JsonObject, path: List<String>) {
                // The copies of a list have the items that they need
                if (layer.string("name").orEmpty().trim().endsWith("[]")) return
                for (child: JsonObject in layer.objects("children")) {
                    if (child.flag("hidden") == true) continue
                    val name: String = child.string("name").orEmpty()
                    val own: JsonObject = designed.layer(name) ?: continue
                    val names: List<String> = path + name
                    if (own.flag("hidden") != true) {
                        if (child.child("copy") == null) visit(child, own, names)
                        continue
                    }
                    if (name.substringBefore(" @").trim() in layers) continue
                    val variant: String? =
                        variants
                            .firstOrNull { variant ->
                                names
                                    .fold<String, JsonObject?>(variant) { at, it -> at?.layer(it) }
                                    ?.let { it.flag("hidden") != true } == true
                            }
                            ?.child("copy")
                            ?.child("properties")
                            ?.let { other ->
                                other.keys
                                    .filter { other[it] != properties[it] }
                                    .joinToString { "$it=${other.string(it)}" }
                            }
                    mismatches +=
                        PenpotScreenViolation(
                            label,
                            PenpotScreenRule.Overrides,
                            "`${(layerNames + names).joinToString(" › ")}` is hidden in its variant of `$component`, so the code doesn't draw it: " +
                                if (variant == null) "hide it, or add a variant with it"
                                else "use the variant `$variant`, which has it",
                            layerNames + names,
                        )
                }
            }
            visit(copy, main, emptyList())
        }

        /**
         * Reports the texts that a [copy] of [component] draws on more lines than the most that the
         * component, or the copy, says with `@lines`: the code cuts them with an ellipsis.
         */
        private fun cut(copy: JsonObject, component: String) {
            fun List<PenpotLines>.of(layer: String): Int? =
                (firstOrNull { it.layer == layer } ?: firstOrNull { it.layer == null })?.count
            val ofCopy: List<PenpotLines> = PenpotMarks.ofCopy(copy.strings("marks")).maxLines
            val api: PenpotComponentApi = apis[component] ?: return
            fun visit(layer: JsonObject, path: List<String>) {
                for (child: JsonObject in layer.objects("children")) {
                    if (child.flag("hidden") == true || child.child("copy") != null) continue
                    val name: String = child.string("name").orEmpty().trim()
                    val names: List<String> = path + name
                    visit(child, names)
                    val lines: Int = child.double(PenpotTextLines.Key)?.toInt() ?: continue
                    val most: Int =
                        ofCopy.of(name)
                            ?: PenpotMarks.ofText(child.strings("marks")).maxLines.of(name)
                            ?: api.lines[name]
                            ?: api.marks.maxLines.of(name)
                            ?: continue
                    if (lines <= most) continue
                    mismatches +=
                        PenpotScreenViolation(
                            label,
                            PenpotScreenRule.Overrides,
                            "`${(layerNames + names).joinToString(" › ")}` is drawn on $lines lines, and it has $most at most in `$component`, so the code cuts it: write less, or give the copy its lines, as `@${PenpotMarks.Lines}: $name = $lines`",
                            layerNames + names,
                        )
                }
            }
            visit(copy, emptyList())
        }

        // region names

        private val names: Map<String, String> by lazy {
            // A value of a copy inside another one says which, as `passkeyLabel`
            val counts: MutableMap<String, Int> =
                leaves.values
                    .associate { leaf ->
                        // The clicks of a screen under construction have the names that they will
                        // have with the ones of the rest of its layers
                        val saysLayer: Boolean =
                            leaf.path.size >= 2 ||
                                leaf.saysLayer ||
                                (isUnfinished && leaf.local == ClickCallback)
                        leaf.key to if (saysLayer) 1 else 0
                    }
                    .toMutableMap()
            while (true) {
                val byName: Map<String, List<Leaf>> =
                    leaves.values.groupBy { it.name(counts.getValue(it.key)) }
                val clashes: List<Leaf> =
                    byName.filter { it.value.size > 1 || it.key == "modifier" }.values.flatten()
                val growing: List<Leaf> = clashes.filter { counts.getValue(it.key) < it.path.size }
                if (growing.isEmpty()) break
                growing.forEach { counts[it.key] = counts.getValue(it.key) + 1 }
            }
            leaves.values.associate { it.key to it.name(counts.getValue(it.key)) }
        }

        /** Inside the items of a list, whose values are the ones of the design. */
        private var literal: Int = 0

        /** The type parameters of the lists, as `TRules` for `List<TRules>`. */
        val typeParameters: MutableSet<String> = linkedSetOf()

        /** The names of the copies and the texts of the boards: see [PenpotScreenNames]. */
        private val screenNames: PenpotScreenNames by lazy {
            val boards: List<JsonObject> =
                root
                    .objects("screens")
                    .filter { PenpotOverlayKind.screen(it.string("screen").orEmpty()) == name }
                    .mapNotNull { it.child("root") }
            PenpotScreenNames(boards, ::copyName)
        }

        /** The names of the copies and the texts of the board that is drawing, by layer. */
        private var placedNames: Map<JsonObject, String> = emptyMap()

        /** The names of the lists of the board that is drawing: see [PenpotScreenNames.lists]. */
        private var placedLists: Map<JsonObject, List<String>> = emptyMap()

        private fun placedName(copy: JsonObject): String = placedNames[copy] ?: copyName(copy)

        /** The values of the design of the leaves of the board that is drawing, by key. */
        private val variantSamples: MutableMap<String, String?> = mutableMapOf()

        private fun placeholder(leaf: Leaf): String {
            if (literal > 0) return leaf.sample ?: NoSample
            // Copies with the same name are the same values: a board that gives them others has
            // to name them apart
            val isOther: Boolean =
                leaf.key in variantSamples && variantSamples[leaf.key] != leaf.sample
            if (isOther) {
                problem(
                    PenpotScreenRule.Names,
                    if (leaf.path.isEmpty())
                        "the texts named `${leaf.local}` have other texts: they are one parameter of the screen, so name each text apart"
                    else
                        "the copies named `${leaf.path.first()}` have other values of `${(leaf.path.drop(1) + leaf.local).joinToString(" › ")}`: they are one parameter of the screen, so name each copy apart",
                )
            }
            variantSamples[leaf.key] = leaf.sample
            val existing: Leaf? = leaves[leaf.key]
            if (existing != null && existing.type != leaf.type) {
                problem(
                    PenpotScreenRule.Names,
                    "`${leaf.key}` is a ${leaf.type} here and a ${existing.type} in another board",
                )
            }
            if (existing == null) leaves[leaf.key] = leaf
            imports += leaf.imports
            return "\u0001${leaf.key}\u0001"
        }

        // region strings

        /**
         * The code of a [text] of the design, whose parameter would be [leaf]: a string of the
         * resources if it is fixed, with its data as parameters, or the parameter if it is data.
         * [node] is the layer with the text, of [component].
         */
        private fun textCode(
            leaf: Leaf,
            text: String,
            node: JsonObject?,
            component: String? = null,
            role: PenpotTextRole = PenpotTextRole.Text,
        ): String {
            if (strings == null || stringRules == null) return placeholder(leaf)
            val rule: PenpotTextRule = stringRules.rule(node)
            val layer: String =
                (if (component == null && leaf.path.isEmpty()) leaf.local else node?.string("name"))
                    ?: leaf.local
            val where: String =
                "`${(leaf.path + layer).filter(String::isNotEmpty).joinToString(" › ")}`"
            val values: Map<String, String>? = rule.form?.values(text)
            if (rule.form != null && values == null) {
                // The text of a copy can be another one than the one that its main says
                if (rule.markedMain != null) {
                    return textCode(leaf, text, layer, where, rule.withoutMark(), component, role)
                }
                problem(
                    PenpotScreenRule.Texts,
                    "$where says `$text`, which isn't as the text of its mark, `${listOfNotNull(rule.form.one, rule.form.other).joinToString(" | ")}`: write the same one in both",
                )
                return placeholder(leaf)
            }
            return textCode(leaf, text, layer, where, rule, component, role, values.orEmpty())
        }

        private fun textCode(
            leaf: Leaf,
            text: String,
            layer: String,
            where: String,
            rule: PenpotTextRule,
            component: String?,
            role: PenpotTextRole,
            values: Map<String, String> = emptyMap(),
        ): String {
            if (strings == null) return placeholder(leaf)
            val source: PenpotTextSource =
                // The buttons of the notice of a screen under construction are fixed, as the rest
                if (drawsNotice && text.any(Char::isLetter)) PenpotTextSource.Fixed
                else rule.source(text, role)
            when (source) {
                PenpotTextSource.Data -> {
                    if (rule.isUnmarkedOfList(text, role)) {
                        strings.listed(component ?: name, layer, text)
                    }
                    return placeholder(leaf)
                }
                PenpotTextSource.Undecided -> {
                    strings.undecided(label, where, text)
                    mismatches +=
                        PenpotScreenViolation(
                            label,
                            PenpotScreenRule.Texts,
                            "$where says `${text.replace("\n", " ")}`, and nothing says if it is fixed or data: mark it with `${PenpotMarks.mark(PenpotMarks.Data)}`, or with `${PenpotMarks.mark(PenpotMarks.Text)}`",
                            leaf.path + layer,
                        )
                    return placeholder(leaf)
                }
                PenpotTextSource.Fixed,
                PenpotTextSource.Option -> Unit
            }
            if (!rule.isMarked && role == PenpotTextRole.Text && !drawsNotice) {
                strings.unmarked(component, layer, label, where, text)
            }
            val form: PenpotStringForm? = rule.form
            // The items of a list repeat their layers, so only their texts tell them apart
            val isShared: Boolean =
                literal > 0 || rule.inList || (component != null && PenpotStringKeys.isShared(text))
            val use =
                PenpotStrings.Use(
                    screen = name,
                    path = leaf.path,
                    layer = layer,
                    component = component,
                    text = text,
                    form = form,
                    key = rule.key,
                    naming =
                        when {
                            form != null && rule.markedMain != null ->
                                PenpotStrings.Naming.Component
                            form != null -> PenpotStrings.Naming.Layer
                            drawsNotice && !rule.inList && !PenpotStringKeys.isShared(text) ->
                                PenpotStrings.Naming.Component
                            isShared && PenpotStringKeys.ofText(text).isNotEmpty() ->
                                PenpotStrings.Naming.Shared
                            else -> PenpotStrings.Naming.Layer
                        },
                )
            val isOption: Boolean = source == PenpotTextSource.Option
            val data: Map<String, String> =
                form?.names.orEmpty().associateWith { part ->
                    val value: String = values.getValue(part)
                    val isNumber: Boolean = PenpotStrings.isNumber(value)
                    val sample: String = if (isNumber) value.toInt().toString() else literal(value)
                    if (part == form?.quantity && !isNumber) {
                        problem(
                            PenpotScreenRule.Texts,
                            "$where says `$text`, whose quantity `$part` is `$value`: write a whole number",
                        )
                    }
                    if (isOption) sample
                    else
                        placeholder(
                            Leaf(
                                path = leaf.path,
                                local = "${leaf.local} $part".toCamelName(),
                                type = if (isNumber) "Int" else "String",
                                sample = sample,
                                doc = "the `$part` of $where, as `$value` in `$text`.",
                            )
                        )
                }
            val quantity: String? = form?.quantity?.let(data::get)
            val code: String = strings.code(use, values, listOfNotNull(quantity) + data.values)
            // The app chooses the string, so the one of the design is only of the sample
            return if (isOption) placeholder(leaf.withSample(code)) else code
        }

        // endregion

        private fun String.named(): String =
            replace(Regex("\u0001([^\u0001]*)\u0001")) { names.getValue(it.groupValues[1]) }

        // endregion

        fun file(variants: List<Pair<String, String>>): String {
            // The keys of the `@key` marks run with the helper `onKey`
            val usesKeys: Boolean = variants.any { (_, code) -> "onKey(" in code }
            if (usesKeys) imports += PenpotKeyboard.OnKeyImports
            val parameters: String =
                leaves.values.joinToString("") { "    ${names.getValue(it.key)}: ${typeOf(it)},\n" }
            val publicParameters: String =
                leaves.values.joinToString("") {
                    val default: String = if (it.isOptional) " = null" else ""
                    "    ${names.getValue(it.key)}: ${typeOf(it)}$default,\n"
                }
            fun call(width: String, indent: Int, modifier: String): String {
                val pad: String = "    ".repeat(indent)
                return buildString {
                    append("$pad$function${width.toPascalName()}(\n")
                    leaves.values.forEach {
                        append("$pad    ${names.getValue(it.key)} = ${names.getValue(it.key)},\n")
                    }
                    append("$pad    modifier = $modifier,\n")
                    append("$pad)\n")
                }
            }
            val body: String =
                if (variants.size == 1)
                    call(variants.single().first, indent = 1, modifier = "modifier")
                else {
                    imports += "androidx.compose.foundation.layout.BoxWithConstraints"
                    buildString {
                        if (isOverlay) {
                            append(
                                "    // The overlay opens over the window, so its width is the one of the window\n"
                            )
                            append("    BoxWithConstraints(modifier = modifier) {\n")
                        } else {
                            imports += "androidx.compose.foundation.layout.fillMaxSize"
                            append(
                                "    // The screen fills the window, so its width is the one of the window\n"
                            )
                            append("    BoxWithConstraints(modifier = modifier.fillMaxSize()) {\n")
                        }
                        append("        if (maxWidth < $theme.breakpoint.wide) {\n")
                        append(call("narrow", indent = 3, modifier = "Modifier"))
                        append("        } else {\n")
                        append(call("wide", indent = 3, modifier = "Modifier"))
                        append("        }\n")
                        append("    }\n")
                    }
                }
            val docs: String =
                leaves.values.joinToString("") {
                    " * @param ${names.getValue(it.key)} ${describe(it)}\n"
                }
            val privates: String =
                variants.joinToString("\n") { (width, code) ->
                    "/** The board `${boardNames[width]} [$width]`. */\n@Composable\nprivate fun ${generics()}$function${width.toPascalName()}(\n" +
                        "$parameters    modifier: Modifier,\n) {\n${code.named()}}\n"
                }
            return buildString {
                append(
                    "// Generated from the Penpot ${if (isOverlay) "overlay" else "screen"} `${boardNames.values.distinct().joinToString("` and `")}`. Do not edit it.\n\n"
                )
                append("package $packageName\n\n")
                imports.forEach { append("import $it\n") }
                val boards: String =
                    variants.joinToString(" and ") { "`${boardNames[it.first]} [${it.first}]`" }
                if (isOverlay) {
                    val opens: String =
                        variants.joinToString(" and ") { (width, _) ->
                            val kind: PenpotOverlayKind = kinds.getValue(width)
                            val opened: String =
                                when {
                                    kind == PenpotOverlayKind.Menu -> "a menu next to what opens it"
                                    kind == PenpotOverlayKind.Panel && !kind.isAtSide(width) ->
                                        "a page as big as the window"
                                    else -> "a ${kind.suffix}"
                                }
                            "$opened where the screens are $width"
                        }
                    append("\n/**\n * The Penpot overlay $boards: it opens as $opens.\n *\n")
                } else {
                    append("\n/**\n * The Penpot screen $boards.\n *\n")
                }
                val unfinishedBoards: List<String> =
                    variants.map { it.first }.filter { it in unfinished }.map { "`[$it]`" }
                if (unfinishedBoards.isNotEmpty()) {
                    append(
                        " * Under construction in ${unfinishedBoards.joinToString(" and ")}: only its navigation is drawn, with a notice.\n *\n"
                    )
                }
                append(docs)
                append(
                    if (isOverlay) " * @param modifier the modifier of the overlay.\n */\n"
                    else
                        " * @param modifier the modifier of the screen, which fills the window.\n */\n"
                )
                append(
                    "@Composable\npublic fun ${generics()}$function(\n$publicParameters    modifier: Modifier = Modifier,\n) {\n"
                )
                append(body)
                append("}\n\n")
                append(privates)
                if (usesKeys) append("\n${PenpotKeyboard.OnKey}\n")
                if (usesSpin) append("\n${PenpotSpin.helper(function)}")
            }
        }

        /**
         * The type parameters of the lists whose items have one name, by the leaf of each one: the
         * `rows` of two lists are `TTripsRows` and `TNotesRows`, as the caller has other data in
         * each one.
         */
        private val ownTypes: Map<String, Pair<String, String>> by lazy {
            leaves.values
                .mapNotNull { leaf ->
                    ListType.matchEntire(leaf.type)?.let { leaf.key to it.groupValues[1] }
                }
                .groupBy({ it.second }, { it.first })
                .filterValues { it.size > 1 }
                .flatMap { (type, keys) ->
                    keys.map { it to (type to "T" + names.getValue(it).toPascalName()) }
                }
                .toMap()
        }

        private fun typeOf(leaf: Leaf): String {
            val (type: String, own: String) =
                ownTypes[itemsOf[leaf.key] ?: leaf.key] ?: return leaf.type
            return leaf.type.replace(Regex("\\b$type\\b"), own)
        }

        private fun generics(): String {
            val shared: Set<String> = ownTypes.values.map { it.first }.toSet()
            val types: List<String> =
                typeParameters.filter { it !in shared } + ownTypes.values.map { it.second }
            return if (types.isEmpty()) "" else "<${types.distinct().joinToString()}> "
        }

        private fun describe(leaf: Leaf): String {
            val where: String = leaf.path.joinToString(" › ") { "`$it`" }
            (leaf.doc ?: describeItems(leaf.key))?.let {
                return it
            }
            return when {
                leaf.isCallback -> "`${leaf.local}` of $where."
                leaf.path.isEmpty() -> "the text of `${leaf.local}`."
                else -> "`${leaf.local}` of $where."
            }
        }

        /**
         * The call of the screen with the values of the design, for previews and screenshots, null
         * if the design lacks some of them.
         */
        fun hasSample(): Boolean =
            lacks.isEmpty() &&
                leaves.values.none { it.sample == null || NoSample in it.sample } &&
                wideItems.values.none { NoSample in it }

        /**
         * The call of the screen with the values of the design, its links as calls of `navigate`
         * and `back`, for previews, screenshots and the navigation of the samples.
         */
        fun sample(): String {
            // A click that goes somewhere runs its action first, one at a time
            val links: String =
                linkCalls.entries.joinToString("") { (key, call) ->
                    val name: String = names.getValue(key)
                    "    val $name: () -> Unit = rememberPenpotLink(action = actions.$name) { $call }\n"
                }
            val arguments: String =
                leaves.values.filterNot(Leaf::isOptional).joinToString("") {
                    val name: String = names.getValue(it.key)
                    val value: String =
                        if (it.key in linkCalls) {
                            val arity: Int = arity(it.type)
                            if (arity == 0) name
                            else "{ ${List(arity) { "_" }.joinToString()} -> $name() }"
                        } else {
                            val items: String = it.sample!!.withItemClicks()
                            wideItems[it.key]?.withItemClicks()?.let { wide ->
                                "if (isNarrow) $items else $wide"
                            } ?: items
                        }
                    "        $name = $value,\n"
                }
            if (wideItems.isEmpty()) {
                return "$links    $function(\n$arguments        modifier = modifier,\n    )\n"
            }
            // The rows of the design are other ones in each width, as with their button at the end
            val call: String =
                "    $function(\n$arguments        modifier = Modifier,\n    )\n"
                    .prependIndent("    ")
            return "$links    BoxWithConstraints(modifier = modifier) {\n" +
                "        val isNarrow: Boolean = maxWidth < $theme.breakpoint.wide\n$call\n    }\n"
        }

        /** The clicks of the items of the lists of a sample, which go where the design links. */
        private fun String.withItemClicks(): String =
            replace(Regex("\u0003([^\u0003]*)\u0003")) { mark ->
                linkCall(mark.groupValues[1].ifEmpty { null })?.let { "{ $it }" } ?: "{}"
            }

        // region layout

        private fun rootCode(board: JsonObject): String {
            imports += "androidx.compose.foundation.layout.Column"
            if (isMenuRow(board)) return menuRowCode(board)
            if (
                board.string("layout") != "flex" ||
                    board.string("layoutFlexDir") !in listOf("column", "column-reverse")
            ) {
                problem(
                    PenpotScreenRule.Layout,
                    "the board isn't a vertical flex layout: give it one, so its layers are placed by the layout, or a row with a `@${PenpotMarks.Navigation}` menu first and a column with the rest that fills the width",
                )
                board.objects("children").forEach(::checkUnplaced)
                return ""
            }
            if (board.string("layoutFlexDir") == "column-reverse")
                problem(PenpotScreenRule.Layout, "the board is a reversed column: use a column")
            if (isOverlay && hasYears(board)) {
                problem(
                    PenpotScreenRule.Marks,
                    "an overlay has a board marked as `${written(PenpotMarks.Calendar, PenpotCalendarView.Year.value)}`, whose years scroll in a whole screen: draw one month in the overlay",
                )
                return ""
            }
            // A panel is as high as the window, so its layers are placed as the ones of a screen
            if (isOverlay && boardKind != PenpotOverlayKind.Panel) return overlayCode(board)
            imports += "androidx.compose.foundation.layout.fillMaxSize"
            val bars: Bars? = bars(board)
            if (bars != null) {
                return barsCode(board, bars, "modifier", windowSize(board) + style(board))
            }
            return columnCode(board, modifier = "modifier", style = style(board), bars = null)
        }

        /**
         * If the [board] of a screen is a row of a menu, marked with `@navigation`, and a column
         * with the rest of the screen, which fills the width that the menu leaves.
         */
        private fun isMenuRow(board: JsonObject): Boolean {
            if (isOverlay || board.string("layout") != "flex") return false
            if (board.string("layoutFlexDir") != "row") return false
            if (board.string("layoutWrapType") == "wrap") return false
            val layers: List<JsonObject> =
                board.objects("children").filter { it.flag("absolute") != true }
            val content: JsonObject = layers.takeIf { it.size == 2 }?.last() ?: return false
            return PenpotMarks.Navigation in
                PenpotMarks.keysOf(layers.first().strings("marks")) + marks(layers.first()) &&
                layers.first().string("layoutItemHSizing") != "fill" &&
                content.child("copy") == null &&
                content.string("layout") == "flex" &&
                content.string("layoutFlexDir") == "column" &&
                content.string("layoutItemHSizing") == "fill"
        }

        /**
         * A screen with its menu at its side, as high as the window, and its content, which scrolls
         * apart from it as the column of a screen: see [columnCode]. The menu scrolls only in a
         * window lower than it.
         */
        private fun menuRowCode(board: JsonObject): String {
            val (pinned: List<JsonObject>, layers: List<JsonObject>) =
                board.objects("children").partition { it.flag("absolute") == true }
            val inFlow = JsonObject(board + ("children" to JsonArray(layers)))
            val (menu: JsonObject, column: JsonObject) = children(inFlow)
            val content: JsonObject = withPinned(column, pinned, menu.double("width") ?: 0.0)
            imports += "androidx.compose.foundation.layout.Row"
            imports += "androidx.compose.foundation.layout.fillMaxHeight"
            imports += "androidx.compose.foundation.layout.fillMaxSize"
            val modifiers: List<String> = windowSize(board) + style(board) + padding(board)
            val code = StringBuilder("    Row(\n        modifier = modifier${chain(modifiers)},\n")
            // Both are as high as the window, so nothing aligns them
            val row = JsonObject(board - "layoutAlignItems")
            arrangement(row, vertical = false).forEach { code.append("        $it,\n") }
            code.append(
                "    ) {\n        Column(\n            modifier =\n                Modifier"
            )
            code.append(chain(listOf("fillMaxHeight()") + scrollIfTaller(listOf(menu)), indent = 4))
            code.append(",\n        ) {\n")
            code.append(child(menu, Parent.Column, indent = 3))
            code.append("        }\n")
            code.append(
                inLayer(content.string("name").orEmpty()) {
                        val size: List<String> = listOf("weight(1f)", "fillMaxHeight()")
                        val style: List<String> = margins(content) + style(content)
                        bars(content)?.let { barsCode(content, it, "Modifier", size + style) }
                            ?: columnCode(content, "Modifier", style, bars = null, size = size)
                    }
                    .removeSuffix("\n")
                    .prependIndent("    ")
            )
            code.append("\n    }\n")
            return code.toString()
        }

        /**
         * The [content] beside a menu of [menuWidth] with the layers [pinned] over it, whose
         * distances are the ones to its edges: the board of the screen has them, as its layers.
         */
        private fun withPinned(
            content: JsonObject,
            pinned: List<JsonObject>,
            menuWidth: Double,
        ): JsonObject {
            if (pinned.isEmpty()) return content
            val moved: List<JsonObject> = pinned.mapNotNull { layer ->
                val offsets: JsonObject = layer.child("offsets").orEmpty()
                val start: Double = (offsets.double("left") ?: 0.0) - menuWidth
                if (start < -SizeTolerance) {
                    problem(
                        PenpotScreenRule.Layout,
                        "`${layer.string("name")}` is pinned over the menu of the screen too: make it as wide as `${content.string("name")}`, over it",
                    )
                    checkUnplaced(layer)
                    return@mapNotNull null
                }
                JsonObject(
                    layer + ("offsets" to JsonObject(offsets + ("left" to JsonPrimitive(start))))
                )
            }
            return JsonObject(
                content + ("children" to JsonArray(content.objects("children") + moved))
            )
        }

        /**
         * The size of the board of a screen: the one of the window, or for a panel at its side the
         * height of the window and the width of its sizing token.
         */
        private fun windowSize(board: JsonObject): List<String> {
            if (!isAtSide) return listOf("fillMaxSize()")
            val written: String? = board.child("appliedTokens")?.string("width")
            if (written == null) {
                problem(
                    PenpotScreenRule.Sizes,
                    "a panel at the side has no sizing token in its width, so it would be as wide as the window: apply one",
                )
                return emptyList()
            }
            val width: String = token(written, "the width of the board") ?: return emptyList()
            imports += "androidx.compose.foundation.layout.fillMaxHeight"
            imports += "androidx.compose.foundation.layout.width"
            return listOf("width($width)", "fillMaxHeight()")
        }

        /** The layers pinned over a screen, at its top and at its bottom. */
        private inner class Bars(
            val top: List<Pair<JsonObject, String>>,
            val bottom: List<Pair<JsonObject, String>>,
            /** If the top ones are pinned under the status bar, and not to the top of the board. */
            val belowStatusBar: Boolean,
            /** If the bottom ones are pinned over the navigation bar. */
            val aboveNavigationBar: Boolean,
        )

        /**
         * The layers of the board with an absolute position, which are pinned over the screen as
         * its constraints say: to its top or to its bottom, at the edge of the board or of its
         * system bar there, and to its start, its end, its center or both sides. Each one is drawn
         * with its alignment, as `TopStart`, and the content scrolls under them, with their heights
         * as its padding. Null without them, or with a problem if one isn't at an edge.
         */
        private fun bars(board: JsonObject): Bars? {
            val pinned: List<JsonObject> =
                board.objects("children").filter { it.flag("absolute") == true }
            if (pinned.isEmpty()) return null
            val statusBar: Double = systemBar(board, StatusBarMark)
            val navigationBar: Double = systemBar(board, NavigationBarMark)
            val top: MutableList<Pair<JsonObject, String>> = mutableListOf()
            val bottom: MutableList<Pair<JsonObject, String>> = mutableListOf()
            val topEdges: MutableSet<Boolean> = mutableSetOf()
            val bottomEdges: MutableSet<Boolean> = mutableSetOf()
            for (layer: JsonObject in pinned) {
                val name: String = layer.string("name").orEmpty()
                val offsets: JsonObject = layer.child("offsets").orEmpty()
                fun offset(side: String): Double = offsets.double(side) ?: 0.0
                fun flush(value: Double): Boolean = abs(value) <= SizeTolerance
                val vertical: String = layer.string("constraintsV") ?: "top"
                val (edge: String, distance: Double, bar: Double) =
                    when (vertical) {
                        "top" -> Triple("Top", offset("top"), statusBar)
                        "bottom" -> Triple("Bottom", offset("bottom"), navigationBar)
                        else -> {
                            problem(
                                PenpotScreenRule.Layout,
                                "`$name` has an absolute position pinned to the `$vertical` of the board: pin it to the top or to the bottom, or place it with the layout",
                            )
                            checkUnplaced(layer)
                            continue
                        }
                    }
                val besideBar: Boolean = bar > 0.0 && flush(distance - bar)
                val isAway: Boolean = !flush(distance) && !besideBar
                if (isAway) {
                    val where: String =
                        if (bar > 0.0)
                            "at the ${edge.lowercase()} of the board or of its system bar"
                        else "at the ${edge.lowercase()} of the board"
                    boardProblem(
                        PenpotScreenRule.Layout,
                        "`$name` has an absolute position ${distance.format()} from the ${edge.lowercase()} of the board, without a token: pin it $where, in a board with padding tokens for its layers, or place it with the layout",
                    )
                }
                val horizontal: String = layer.string("constraintsH") ?: "left"
                val fills: Boolean =
                    horizontal == "leftright" ||
                        layer.string("layoutItemHSizing") == "fill" ||
                        (flush(offset("left")) && flush(offset("right")))
                val side: String? =
                    when {
                        fills -> "Center"
                        horizontal == "center" -> "Center"
                        horizontal == "left" && flush(offset("left")) -> "Start"
                        horizontal == "right" && flush(offset("right")) -> "End"
                        else -> null
                    }
                if (side == null) {
                    val distanceH: Double =
                        if (horizontal == "right") offset("right") else offset("left")
                    problem(
                        PenpotScreenRule.Layout,
                        "`$name` has an absolute position ${distanceH.format()} from the ${if (horizontal == "right") "end" else "start"} of the board, without a token: pin it to a side, to both or to the center, in a board with padding tokens for its layers, or place it with the layout",
                    )
                    checkUnplaced(layer)
                    continue
                }
                // A layer pinned to both sides stretches with the screen, so it fills its width
                val placed: JsonObject =
                    if (fills) JsonObject(layer + ("layoutItemHSizing" to JsonPrimitive("fill")))
                    else layer
                // Only it is a box, at the edge where it is pinned
                if (isAway) awayBars += placed
                if (edge == "Top") {
                    if (!isAway) topEdges += besideBar
                    top += placed to "$edge$side"
                } else {
                    if (!isAway) bottomEdges += besideBar
                    bottom += placed to "$edge$side"
                }
            }
            if (topEdges.size > 1)
                problem(
                    PenpotScreenRule.Layout,
                    "the layers pinned to the top are some at the top of the board and some under its status bar: pin them all to the same one",
                )
            if (bottomEdges.size > 1)
                problem(
                    PenpotScreenRule.Layout,
                    "the layers pinned to the bottom are some at the bottom of the board and some over its navigation bar: pin them all to the same one",
                )
            return Bars(
                top = top,
                bottom = bottom,
                belowStatusBar = topEdges.singleOrNull() == true,
                aboveNavigationBar = bottomEdges.singleOrNull() == true,
            )
        }

        /** The copies marked with `@bar-inset` at the start and at the end of the content. */
        private val insets: MutableMap<JsonObject, Boolean> =
            java.util.IdentityHashMap<JsonObject, Boolean>()

        /** The sides of the content that start or end with a bar inset, as `top`. */
        private val insetSides: MutableSet<String> = mutableSetOf()

        /**
         * Finds the copies marked with `@bar-inset` at the start of the content of a screen with
         * [bars], as high as its top ones, and at its end, as high as its bottom ones, so the board
         * shows its content out from under its bars, as the app: they are the padding of the bars.
         * A side with bars and without an inset is a problem, and has their height as its padding.
         */
        private fun insets(board: JsonObject, bars: Bars) {
            insets.clear()
            insetSides.clear()
            // Its insets are in the content that it omits: the notice is between its bars
            if (isBoardUnfinished) return
            val content: List<JsonObject> =
                board.objects("children").filter { child ->
                    child.flag("absolute") != true &&
                        child.flag("fixedScroll") != true &&
                        marks(child).none { it == StatusBarMark || it == NavigationBarMark }
                }
            fun chain(first: Boolean): List<JsonObject> {
                val found: MutableList<JsonObject> = mutableListOf()
                var layer: JsonObject? = if (first) content.firstOrNull() else content.lastOrNull()
                while (layer != null) {
                    found += layer
                    if (layer.child("copy") != null) break
                    val children: List<JsonObject> = layer.objects("children")
                    layer = if (first) children.firstOrNull() else children.lastOrNull()
                }
                return found
            }
            fun insetsIn(layer: JsonObject): List<JsonObject> =
                if (layer.child("copy") == null) layer.objects("children").flatMap(::insetsIn)
                else listOf(layer).filter { BarInsetMark in marks(it) }
            fun side(first: Boolean, pinned: List<Pair<JsonObject, String>>, edge: String) {
                if (pinned.isEmpty()) return
                val inset: JsonObject? =
                    chain(first).lastOrNull()?.takeIf { layer ->
                        BarInsetMark in marks(layer)
                    }
                val names: String = pinned.joinToString(" and ") { "`${it.first.string("name")}`" }
                if (inset == null) {
                    // A bar away from its edge isn't in its place yet
                    if (pinned.all { it.first in awayBars }) return
                    // One in the middle of the content is reported there
                    if (content.flatMap(::insetsIn).any { it !== chain(!first).last() }) return
                    // Without it the content has the space of the bar as its padding
                    boardProblem(
                        PenpotScreenRule.Layout,
                        "$names ${if (pinned.size > 1) "are" else "is"} pinned over the $edge of the content, which doesn't ${if (first) "start" else "end"} with a copy of a component marked with `@$BarInsetMark`: put one there, as high as the bar, so the board shows the content as the app",
                    )
                    return
                }
                val bar: Double = pinned.maxOf { it.first.double("height") ?: 0.0 }
                val height: Double = inset.double("height") ?: 0.0
                if (abs(height - bar) > SizeTolerance) {
                    notes.getOrPut(PenpotScreenNotes.Insets, ::linkedSetOf) +=
                        "$label: `${inset.string("name")}` is ${height.format()} high, and $names ${bar.format()}"
                }
                insets[inset] = first
                insetSides += edge
            }
            side(first = true, pinned = bars.top, edge = "top")
            side(first = false, pinned = bars.bottom, edge = "bottom")
        }

        /** The padding of the [bars] on the sides of the content without an inset, if any. */
        private fun barsPadding(bars: String): String? {
            val sides: List<String> = listOf("top", "bottom") - insetSides
            if (sides.isEmpty()) return null
            imports += "androidx.compose.foundation.layout.padding"
            if (sides.size == 2) return "padding(paddingValues = $bars)"
            val side: String = sides.single()
            return "padding($side = $bars.calculate${side.replaceFirstChar(Char::uppercaseChar)}Padding())"
        }

        /** The height of the copy of the board marked with [mark], a system bar, 0 without it. */
        private fun systemBar(board: JsonObject, mark: String): Double =
            board
                .objects("children")
                .firstOrNull { child -> mark in marks(child) }
                ?.double("height") ?: 0.0

        /** A screen with [bars] pinned over its content, which scrolls under them. */
        private fun barsCode(
            board: JsonObject,
            bars: Bars,
            modifier: String,
            modifiers: List<String>,
        ): String {
            usesBars = true
            insets(board, bars)
            imports += "androidx.compose.foundation.layout.Box"
            imports += "androidx.compose.foundation.layout.fillMaxWidth"
            imports += "androidx.compose.ui.Alignment"
            fun slot(layers: List<Pair<JsonObject, String>>): String {
                if (layers.isEmpty()) return "{}"
                return buildString {
                    append("{\n")
                    append("            Box(modifier = Modifier.fillMaxWidth()) {\n")
                    layers.forEach { (layer, alignment) ->
                        val fills: Boolean = layer.string("layoutItemHSizing") == "fill"
                        val width: String = if (fills) ".fillMaxWidth()" else ""
                        append(
                            "                Box(modifier = Modifier.align(Alignment.$alignment)$width) {\n"
                        )
                        append(child(layer, Parent.Box, indent = 5))
                        append("                }\n")
                    }
                    append("            }\n")
                    append("        }")
                }
            }
            val content: String =
                columnCode(board, modifier = "Modifier", style = emptyList(), bars = "bars")
                    .prependIndent("    ")
            return buildString {
                append("    PenpotScreenBars(\n")
                append("        modifier = $modifier${chain(modifiers, indent = 2)},\n")
                append("        topBar = ${slot(bars.top)},\n")
                append("        bottomBar = ${slot(bars.bottom)},\n")
                append("        belowStatusBar = ${bars.belowStatusBar},\n")
                append("        aboveNavigationBar = ${bars.aboveNavigationBar},\n")
                append("    ) { bars ->\n")
                append(content)
                append("    }\n")
            }
        }

        /**
         * The column of the layers of a screen, out of the pinned ones, which scrolls if the height
         * of the board hugs its layers. One of a fixed height is as high as the window, and scrolls
         * only if its layers don't fit: see [scrollIfTaller]. With [bars], the padding of the bars
         * pinned over it, its layers start under the top ones and end over the bottom ones.
         */
        private fun columnCode(
            board: JsonObject,
            modifier: String,
            style: List<String>,
            bars: String?,
            /** Its size, the one of the window without it. */
            size: List<String>? = null,
        ): String {
            val withYears: JsonObject? = yearScroll(board, bars)
            if (withYears != null) {
                return yearsColumnCode(withYears, modifier, style, bars, size)
            }
            val scrolls: Boolean = board.string("layoutItemVSizing") == "auto"
            val children: List<JsonObject> =
                if (bars == null) children(board)
                else board.objects("children").filter { it.flag("absolute") != true }
            // With bars, their board has the size, and its content fills it
            val modifiers: MutableList<String> =
                (size ?: if (bars == null) windowSize(board) else listOf("fillMaxSize()"))
                    .toMutableList()
            modifiers += style
            if (!scrolls && board.flag(PenpotTestStates.StateKey) != true) {
                modifiers += scrollIfTaller(children)
            }
            if (!scrolls) {
                modifiers += padding(board)
                if (bars != null) barsPadding(bars)?.let { modifiers += it }
                return frame(
                    "Column",
                    modifier,
                    modifiers,
                    arrangement(board, vertical = true),
                    children,
                    Parent.Column,
                    indent = 1,
                )
            }
            return scrolledCode(board, modifier, modifiers, children, bars)
        }

        /**
         * The column of the [children] of a [board] that scrolls. An [isWrapped] one is as high as
         * them up to the window, as a dialog, whose buttons stay in sight if they are fixed.
         */
        private fun scrolledCode(
            board: JsonObject,
            modifier: String,
            modifiers: MutableList<String>,
            children: List<JsonObject>,
            bars: String? = null,
            isWrapped: Boolean = false,
        ): String {
            val arrangement: List<String> = arrangement(board, vertical = true)
            // The layers that are fixed when scrolling stay out of the scroll, the first ones on
            // top and the last ones at the bottom
            val marked: List<Boolean> = children.map { it.flag("fixedScroll") == true }
            // The handle of a sheet stays with its header, also if only the header is fixed
            val isHandleFixed: Boolean =
                isWrapped && marked.getOrNull(1) == true && marked.drop(1).any { !it }
            val fixed: List<Boolean> = marked.mapIndexed { index, isFixed ->
                isFixed || index == 0 && isHandleFixed
            }
            val firstScrolled: Int = fixed.indexOfFirst { !it }
            val lastScrolled: Int = fixed.indexOfLast { !it }
            if (firstScrolled >= 0 && (firstScrolled..lastScrolled).any { fixed[it] }) {
                problem(
                    PenpotScreenRule.Layout,
                    "the layers fixed when scrolling are between layers that scroll: move them to the top or to the bottom of the board",
                )
                children.forEach { child(it, Parent.Column, indent = 2) }
                return ""
            }
            imports += "androidx.compose.foundation.rememberScrollState"
            imports += "androidx.compose.foundation.verticalScroll"
            val top: List<JsonObject> =
                if (firstScrolled < 0) children else children.take(firstScrolled)
            val scrolled: List<JsonObject> =
                if (firstScrolled < 0) emptyList()
                else children.subList(firstScrolled, lastScrolled + 1)
            val bottom: List<JsonObject> =
                if (lastScrolled < 0) emptyList() else children.drop(lastScrolled + 1)
            // The padding over the first layer that scrolls and under the last one scrolls with
            // them, so the scroll doesn't cut the effects of their clicks
            val scrolledPadding: List<String> =
                listOfNotNull("p1".takeIf { top.isEmpty() }, "p3".takeIf { bottom.isEmpty() })
                    .takeIf { scrolled.isNotEmpty() }
                    .orEmpty()
            modifiers += padding(board, PaddingSides.keys - scrolledPadding.toSet())
            // The gap of the board is between the layers that scroll and around the scroll too
            val code = StringBuilder()
            code.append("    Column(\n        modifier = $modifier${chain(modifiers)},\n")
            arrangement.forEach { code.append("        $it,\n") }
            code.append("    ) {\n")
            top.forEach { code.append(child(it, Parent.Column, indent = 2)) }
            if (scrolled.isNotEmpty()) {
                val fillsScroll: Boolean =
                    isBoardUnfinished && scrolled.any { it.string("layoutItemVSizing") == "fill" }
                scrolled.forEach { child ->
                    if (child.string("layoutItemVSizing") == "fill" && !isBoardUnfinished) {
                        problem(
                            PenpotScreenRule.Layout,
                            "`${child.string("name")}` fills the height of a board that scrolls: make it hug its layers",
                        )
                    }
                }
                // The layers scroll under the pinned bars, from under the top ones to over the
                // bottom ones. The notice of a board under construction fills what they leave
                val barsPadding: String =
                    ((if (fillsScroll) listOf(contentHeight(scrolled)) else emptyList()) +
                            padding(board, scrolledPadding.toSet()) +
                            listOfNotNull(bars?.let(::barsPadding)))
                        .joinToString("") { "\n                .$it" }
                val weight: String = if (isWrapped) "weight(1f, fill = false)" else "weight(1f)"
                code.append(
                    "        Column(\n            modifier = Modifier\n                .$weight\n                .verticalScroll(rememberScrollState())$barsPadding,\n"
                )
                arrangement.forEach { code.append("            $it,\n") }
                code.append("        ) {\n")
                scrolled.forEach { code.append(child(it, Parent.Column, indent = 3)) }
                code.append("        }\n")
            }
            bottom.forEach { code.append(child(it, Parent.Column, indent = 2)) }
            code.append("    }\n")
            return code.toString()
        }

        /**
         * The board of an overlay: its width is the one of its sizing token, or the one that the
         * window gives it, as the one of a dialog, and it scrolls if its height hugs its layers.
         * Its fill, corners and shadow are the ones of the board. A menu is as big as its layers,
         * and what opens it scrolls it, as the shadow of the menu can go out of its board.
         */
        private fun overlayCode(board: JsonObject): String {
            val isMenu: Boolean = boardKind == PenpotOverlayKind.Menu
            val hugs: Boolean = isMenu && board.string("layoutItemHSizing") == "auto"
            val modifiers: MutableList<String> = mutableListOf()
            val width: String? =
                board.child("appliedTokens")?.string("width")?.let {
                    token(it, "the width of the board")
                }
            if (width != null) {
                imports += "androidx.compose.foundation.layout.width"
                modifiers += "width($width)"
            } else if (!hugs) {
                imports += "androidx.compose.foundation.layout.fillMaxWidth"
                modifiers += "fillMaxWidth()"
            }
            val scrolls: Boolean = board.string("layoutItemVSizing") == "auto"
            if (isMenu && !scrolls) {
                problem(
                    PenpotScreenRule.Layout,
                    "the menu has a fixed height: make it hug its content, as it is as high as its options",
                )
            }
            if (!scrolls) {
                imports += "androidx.compose.foundation.layout.fillMaxHeight"
                modifiers += "fillMaxHeight()"
            }
            modifiers += style(board)
            if (!scrolls) {
                modifiers += scrollIfTaller(children(board))
            } else if (
                !isMenu && board.objects("children").any { it.flag("fixedScroll") == true }
            ) {
                return scrolledCode(board, "modifier", modifiers, children(board), isWrapped = true)
            } else if (!isMenu) {
                imports += "androidx.compose.foundation.rememberScrollState"
                imports += "androidx.compose.foundation.verticalScroll"
                modifiers += "verticalScroll(rememberScrollState())"
            }
            modifiers += padding(board)
            return frame(
                "Column",
                "modifier",
                modifiers,
                arrangement(board, vertical = true),
                children(board),
                Parent.Column,
                indent = 1,
            )
        }

        /**
         * The scroll of a board as high as its window, which its layers need in a lower window or
         * with a larger font: its height is the one of the window, or the one of its layers if they
         * are taller. Only a layer that fills what the other ones leave needs that height known
         * before they are drawn, which the ones of a calendar don't have.
         */
        private fun scrollIfTaller(layers: List<JsonObject>): List<String> {
            imports += "androidx.compose.foundation.rememberScrollState"
            imports += "androidx.compose.foundation.verticalScroll"
            val fills: Boolean = layers.any {
                it.flag("absolute") != true &&
                    it.flag("hidden") != true &&
                    it.string("layoutItemVSizing") == "fill"
            }
            return listOfNotNull(
                "verticalScroll(rememberScrollState())",
                if (fills) contentHeight(layers) else null,
            )
        }

        private fun children(frame: JsonObject): List<JsonObject> =
            frame
                .objects("children")
                .filter { child ->
                    if (child.flag("absolute") == true) {
                        problem(
                            PenpotScreenRule.Layout,
                            "`${child.string("name")}` has an absolute position in `${frame.string("name")}`: place it with the layout",
                        )
                        checkUnplaced(child)
                        false
                    } else true
                }
                .also { markClickSpaces(frame, it) }

        /** A [board] shows a background or a border. */
        private fun isSeen(board: JsonObject): Boolean =
            (board.double("fills") ?: 0.0) > 0 || (board.double("strokes") ?: 0.0) > 0

        /** The space around the clicked copies whose neighbors are near, as a modifier. */
        private val clickSpaces: MutableMap<JsonObject, String> = java.util.IdentityHashMap()

        /** [node] has a click, in a copy inside it too. */
        private fun hasClicks(node: JsonObject): Boolean {
            val component: String? = node.child("copy")?.string("component")
            return if (component != null) apis[component]?.hasClicks == true
            else node.objects("children").any(::hasClicks)
        }

        /** The variant of the [copy] of [api] isn't clicked, as it has no `@clickable`. */
        private fun isUnclicked(api: PenpotComponentApi, copy: JsonObject): Boolean {
            val properties: JsonObject = copy.child("properties").orEmpty()
            return api.unclicked.any { variant ->
                variant.keys == properties.keys &&
                    variant.all { (name, value) -> properties.string(name) == value }
            }
        }

        /** What the effects of a click on the variant of the [copy] of [api] cover. */
        private fun clickLook(api: PenpotComponentApi, copy: JsonObject): PenpotClickEffects.Look? {
            val properties: JsonObject = copy.child("properties").orEmpty()
            return api.clickLooks.entries
                .firstOrNull { (variant) ->
                    variant.keys == properties.keys &&
                        variant.all { (name, value) -> properties.string(name) == value }
                }
                ?.value ?: api.clickLooks.values.firstOrNull()
        }

        /** The [clickLook] of the copy [node], if its component is clicked whole. */
        private fun clickedLook(node: JsonObject): PenpotClickEffects.Look? {
            val copy: JsonObject = node.child("copy") ?: return null
            val api: PenpotComponentApi =
                apis[copy.string("component")]?.takeIf { it.isClicked } ?: return null
            return clickLook(api, copy).takeIf { !isUnclicked(api, copy) }
        }

        /** The clicked copies of [board] that are only an icon. */
        private fun circles(board: JsonObject): List<PenpotClickEffects.Clicked> =
            board.objects("children").mapNotNull { copy ->
                val kind: PenpotClickEffects.Kind? = clickedLook(copy)?.kind
                val width: Double? = copy.double("width")
                val height: Double? = copy.double("height")
                if (kind != PenpotClickEffects.Kind.Circle || width == null || height == null) null
                else PenpotClickEffects.Clicked(kind, width, height)
            }

        /**
         * Finds the space of the clicked [copies] of a [board], up to their neighbors and to the
         * edges of a board with a background.
         */
        private fun markClickSpaces(board: JsonObject, copies: List<JsonObject>) {
            val isVertical: Boolean = board.string("layoutFlexDir")?.startsWith("column") == true
            val gaps: JsonObject? = board.child("layoutGap")
            val padding: JsonObject? = board.child("layoutPadding")
            fun distance(key: String, value: Double?): PenpotClickEffects.Distance =
                PenpotClickEffects.Distance(value ?: 0.0) {
                    spacing(board, key, value, "its distance `$key`")
                }
            fun margin(node: JsonObject): List<PenpotClickEffects.Distance> {
                val margin: JsonObject? = node.child("layoutItemMargin")
                return listOf("m1", "m2", "m3", "m4").map { key ->
                    val value: Double? = margin?.double(key)
                    PenpotClickEffects.Distance(value ?: 0.0) {
                        spacing(node, key, value, "its margin `$key`")
                    }
                }
            }
            val (gapKey: String, linesKey: String) =
                if (isVertical) "rowGap" to "columnGap" else "columnGap" to "rowGap"
            // What is left between the layers isn't known, unless one of them takes it all
            val isFilled: Boolean = copies.any {
                it.string(if (isVertical) "layoutItemVSizing" else "layoutItemHSizing") == "fill"
            }
            val gap: PenpotClickEffects.Distance? =
                distance(gapKey, gaps?.double(gapKey)).takeIf {
                    it.value > 0.0 ||
                        isFilled ||
                        board.string("layoutJustifyContent")?.startsWith("space-") != true
                }
            copies.forEachIndexed { index, copy ->
                // The circle of an icon in a row can be over the next layer, which would cut it
                val isOver: Boolean =
                    copy.child("copy") == null &&
                        index < copies.lastIndex &&
                        gap != null &&
                        circles(copy).any { circle ->
                            val size: Double? = copy.double(if (isVertical) "height" else "width")
                            val own: Double =
                                if (isVertical) circle.height + circle.y * 2
                                else circle.width + circle.x * 2
                            size != null && (own - size) / 2 > gap.value
                        }
                if (isOver) {
                    imports += "androidx.compose.ui.zIndex"
                    clickSpaces[copy] = "zIndex(1f)"
                }
                val kind: PenpotClickEffects.Kind = clickedLook(copy)?.kind ?: return@forEachIndexed
                fun neighbor(at: Int, side: Int): PenpotClickEffects.Neighbor? =
                    copies.getOrNull(at)?.let {
                        PenpotClickEffects.Neighbor(hasClicks(it), margin(it)[side])
                    }
                val spaces: List<Pair<String, String>> =
                    PenpotClickEffects.spaces(
                        PenpotClickEffects.Clicked(
                            kind = kind,
                            width = copy.double("width") ?: return@forEachIndexed,
                            height = copy.double("height") ?: return@forEachIndexed,
                        ),
                        PenpotClickEffects.Place(
                            isVertical = isVertical,
                            before = neighbor(index - 1, if (isVertical) 2 else 1),
                            after = neighbor(index + 1, if (isVertical) 0 else 3),
                            gap = gap,
                            lines =
                                distance(linesKey, gaps?.double(linesKey)).takeIf {
                                    board.string("layoutWrapType") == "wrap"
                                },
                            padding =
                                listOf("p1", "p2", "p3", "p4")
                                    .map { distance(it, padding?.double(it)) }
                                    .takeIf { isSeen(board) },
                            margin = margin(copy),
                        ),
                    )
                if (spaces.isEmpty()) return@forEachIndexed
                if (spaces.any { it.second == "0.dp" }) imports += "androidx.compose.ui.unit.dp"
                val prefix: String = theme.removeSuffix("Theme")
                clickSpaces[copy] =
                    PenpotClickEffects.space(prefix) +
                        spaces.joinToString(prefix = "(", postfix = ")") { (side, code) ->
                            "$side = $code"
                        }
            }
        }

        private fun frame(
            composable: String,
            modifier: String,
            modifiers: List<String>,
            arguments: List<String>,
            children: List<JsonObject>,
            parent: Parent,
            indent: Int,
            list: JsonObject? = null,
        ): String {
            imports += "androidx.compose.foundation.layout.$composable"
            val pad: String = "    ".repeat(indent)
            val code = StringBuilder()
            code.append("$pad$composable(\n")
            val chained: String = chain(modifiers, indent + 1)
            if (modifier != "Modifier" || chained.isNotEmpty()) {
                code.append("$pad    modifier = $modifier$chained,\n")
            }
            arguments.forEach { code.append("$pad    $it,\n") }
            code.append("$pad) {\n")
            if (list != null) code.append(itemsCode(list, children, parent, indent + 1))
            else children.forEach { code.append(child(it, parent, indent + 1)) }
            code.append("$pad}\n")
            return code.toString()
        }

        /**
         * If a [board] of the screen is a list of the caller, as `rows[]`: see [PenpotScreenNames].
         * The ones inside the items of another list are a sample of those items.
         */
        private fun isList(board: JsonObject): Boolean =
            literal == 0 && !isBoardUnfinished && !drawsNotice && PenpotScreenNames.isList(board)

        /** An item whose place asks for the row or the column that it is in: see [alignSelf]. */
        private fun isPlacedInScope(item: JsonObject, parent: Parent): Boolean =
            item.string(if (parent.isRow) "layoutItemHSizing" else "layoutItemVSizing") == "fill" ||
                item.string("layoutItemAlignSelf") != null

        /**
         * The items of a [list] of the screen, as the ones of a component: a parameter with them
         * and another one that draws each one, whose samples are the [layers] of the design. An
         * item is drawn in the row or the column of its list, so it can fill what the other ones
         * leave.
         */
        private fun itemsCode(
            list: JsonObject,
            layers: List<JsonObject>,
            parent: Parent,
            indent: Int,
        ): String {
            val names: List<String> = placedLists[list] ?: listOf(PenpotScreenNames.listName(list))
            val name: String = names.last()
            val type: String = "T" + PenpotScreenNames.listName(list).toPascalName()
            val outerLinks: MutableList<Link> = itemLinks
            itemLinks = mutableListOf()
            literal++
            val items: List<String> = layers.map { "{\n${child(it, parent, 4)}            }" }
            literal--
            val drawn: List<Link> = itemLinks
            itemLinks = outerLinks
            // Only the items that fill what the other ones leave, or go to a side, need their place
            val scope: String? =
                if (layers.none { isPlacedInScope(it, parent) }) null
                else if (parent.isRow) "RowScope" else "ColumnScope"
            val receiver: String = scope?.let { "$it." }.orEmpty()
            val itemsLeaf =
                Leaf(
                    path = names.dropLast(1),
                    local = name,
                    type = "List<$type>",
                    sample =
                        "listOf<@Composable $receiver() -> Unit>(\n" +
                            items.joinToString("") { "            $it,\n" } +
                            "        )",
                    doc = "the items of the list `$name`.",
                )
            val itemLeaf =
                Leaf(
                    path = names.dropLast(1),
                    local = singular(name),
                    type = "@Composable $receiver($type) -> Unit",
                    sample = "{ item -> item() }",
                    imports = setOfNotNull(scope?.let { "androidx.compose.foundation.layout.$it" }),
                )
            typeParameters += type
            variantItemLinks[itemsLeaf.key] = drawn
            itemsOf[itemLeaf.key] = itemsLeaf.key
            val itemsCode: String = placeholder(itemsLeaf)
            return "${"    ".repeat(indent)}$itemsCode.forEach { ${placeholder(itemLeaf)}(it) }\n"
        }

        private fun chain(modifiers: List<String>, indent: Int = 2): String =
            if (modifiers.isEmpty()) ""
            else modifiers.joinToString("") { "\n${"    ".repeat(indent + 1)}.$it" }

        private fun child(node: JsonObject, parent: Parent, indent: Int): String =
            inLayer(node.string("name").orEmpty()) {
                val state = DrawnState()
                val part: String? = partOf(node)
                val wasInPart: Boolean = isInPart
                if (part != null) isInPart = true
                partModifier = part
                val code: String = layer(node, parent, indent)
                partModifier = null
                isInPart = wasInPart
                if (!state.hasFaults() && node !in awayBars) code
                else {
                    state.restore()
                    faultCode(node, listOfNotNull(part) + faultModifiers(node, parent), indent)
                }
            }

        /** The modifier of [node] if it is a part of its screen: see [PenpotScreenParts]. */
        private fun partOf(node: JsonObject): String? {
            val width: String = partsWidth?.takeIf { !isInPart } ?: return null
            if (screenParts.isOnlyPlace(node, width)) return null
            val still: String = screenParts.shared(node, width)?.let { literal(it) }.orEmpty()
            return "${PenpotScreenNavigationCode.PartFunction}($still)"
        }

        // region faults

        /** The problems, by their place in [problems], whose layer is drawn as a box. */
        private val boxed: MutableSet<Int> = mutableSetOf()

        /** The bars pinned to an edge of the board that they don't touch, drawn as boxes. */
        private val awayBars: MutableSet<JsonObject> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** The boards with a box in the place of a layer with a fault. */
        val faulty: MutableSet<String> = linkedSetOf()

        /** What the board that is drawing takes from its caller before one of its layers. */
        private inner class DrawnState {
            private val first: Int = problems.size
            private val leavesBefore: Map<String, Leaf> = LinkedHashMap(leaves)
            private val importsBefore: Set<String> = imports.toSet()
            private val typesBefore: Set<String> = typeParameters.toSet()
            private val samplesBefore: Map<String, String?> = LinkedHashMap(variantSamples)
            private val linksBefore: Map<String, Link> = LinkedHashMap(variantLinks)
            private val clicksBefore: Set<String> = LinkedHashSet(variantClicks)
            private val itemLinksBefore: Map<String, List<Link>> = LinkedHashMap(variantItemLinks)
            private val marksBefore: Map<String, ClickMark?> = LinkedHashMap(variantMarks)
            private val itemsBefore: Set<ItemClick> = LinkedHashSet(variantItems)
            private val submitButtonsBefore: Int = submitButtons.size
            private val submitFieldsBefore: Int = submitFields.size
            private val startFocusBefore: Int = startFocus.size

            /** If the layer has a problem of its own, and not only of the boxes in it. */
            fun hasFaults(): Boolean = (first until problems.size).any { it !in boxed }

            /** Forgets what the layer takes: a box takes its place, whatever is wrong in it. */
            fun restore() {
                boxed += first until problems.size
                leaves.clear()
                leaves.putAll(leavesBefore)
                imports.retainAll(importsBefore)
                typeParameters.retainAll(typesBefore)
                variantSamples.clear()
                variantSamples.putAll(samplesBefore)
                variantLinks.clear()
                variantLinks.putAll(linksBefore)
                variantClicks.clear()
                variantClicks.addAll(clicksBefore)
                variantItemLinks.clear()
                variantItemLinks.putAll(itemLinksBefore)
                variantMarks.clear()
                variantMarks.putAll(marksBefore)
                variantItems.clear()
                variantItems.addAll(itemsBefore)
                // A button in the box is still the one that Enter clicks, which does nothing
                val buttons: List<SubmitButton> = submitButtons.drop(submitButtonsBefore)
                submitButtons.dropLast(buttons.size, buttons.map(SubmitButton::inBox))
                submitFields.dropLast(submitFields.size - submitFieldsBefore)
                startFocus.dropLast(startFocus.size - startFocusBefore)
            }

            private fun <T> MutableList<T>.dropLast(count: Int, others: List<T> = emptyList()) {
                subList(size - count, size).clear()
                addAll(others)
            }
        }

        /** The size of the box of a layer, about the one of the design. */
        private fun faultModifiers(node: JsonObject, parent: Parent): List<String> {
            fun size(key: String): Int = kotlin.math.round(node.double(key) ?: 0.0).toInt()
            val fills: Boolean = node.string("layoutItemHSizing") == "fill"
            imports += "androidx.compose.ui.unit.dp"
            imports += "androidx.compose.foundation.layout.heightIn"
            val width: String? =
                when {
                    fills && parent == Parent.Row -> "weight(1f)"
                    fills || size("width") == 0 -> {
                        imports += "androidx.compose.foundation.layout.fillMaxWidth"
                        "fillMaxWidth()"
                    }
                    else -> {
                        imports += "androidx.compose.foundation.layout.widthIn"
                        "widthIn(max = ${size("width")}.dp)"
                    }
                }
            return listOfNotNull(width, "heightIn(min = ${size("height")}.dp)")
        }

        /**
         * The box that takes the place of a [node] with a fault, with its name and the links of its
         * layers, so the rest of the screen is drawn and the other screens are reached from it.
         */
        private fun faultCode(
            node: JsonObject,
            modifiers: List<String>,
            indent: Int,
            modifier: String = "Modifier",
        ): String {
            faulty += label
            val pad: String = "    ".repeat(indent)
            val name: String =
                node.child("copy")?.string("component") ?: node.string("name").orEmpty()
            val screens: MutableSet<String?> = linkedSetOf()
            fun visit(layer: JsonObject) {
                layer
                    .objects("interactions")
                    .filter { it.string("event") == null && PenpotScreenLinks.ProblemKey !in it }
                    .forEach { interaction ->
                        consumed += layer
                        val screen: String? =
                            interaction.string("screen")?.let(PenpotOverlayKind::screen)
                        val isBack: Boolean =
                            interaction.string("action") in setOf("back", "close-overlay")
                        if (isBack || screen != null) screens += screen.takeIf { !isBack }
                    }
                layer.objects("children").forEach(::visit)
            }
            visit(node)
            return buildString {
                append("$pad$FaultFunction(\n")
                append("$pad    name = ${literal(name)},\n")
                append("$pad    modifier = $modifier${chain(modifiers, indent + 1)},\n")
                if (screens.isNotEmpty()) {
                    append("$pad    links = listOf(\n")
                    screens.forEach { screen ->
                        append(
                            "$pad        ${literal(screen ?: "back")} to ${faultClick(screen)},\n"
                        )
                    }
                    append("$pad    ),\n")
                }
                append("$pad)\n")
            }
        }

        /** The click of a link of a box, which goes to [screen], or back if it is null. */
        private fun faultClick(screen: String?): String {
            val link = Link(screen, null)
            if (literal > 0) {
                itemLinks += link
                return itemMark(screen)
            }
            val leaf =
                Leaf(
                    path = layerNames + (screen ?: "back"),
                    local = ClickCallback,
                    type = "() -> Unit",
                    sample = "{}",
                    doc = "the click that goes to ${screen?.let { "`$it`" } ?: "the last screen"}.",
                )
            variantClicks += leaf.key
            variantLinks[leaf.key] = link
            return placeholder(leaf)
        }

        // endregion

        private fun layer(node: JsonObject, parent: Parent, indent: Int): String {
            val pad: String = "    ".repeat(indent)
            val copy: JsonObject? = node.child("copy")
            val name: String = node.string("name").orEmpty()
            if (copy != null) return copyCode(node, copy, parent, indent)
            return when (node.string("type")) {
                "text" -> text(node, parent, indent)
                "frame" -> {
                    if (isYears(node)) return yearsCode(node, parent, indent)
                    if (node.string("layout") != "flex") {
                        if (overlaps(node)) return stackCode(node, parent, indent)
                        problem(
                            PenpotScreenRule.Layout,
                            "`$name` has no flex layout: give it one, so its layers are placed by the layout",
                        )
                        node.objects("children").forEach(::checkUnplaced)
                        return ""
                    }
                    val vertical: Boolean =
                        node.string("layoutFlexDir")?.startsWith("column") == true
                    if (node.string("layoutFlexDir")?.endsWith("reverse") == true)
                        problem(
                            PenpotScreenRule.Layout,
                            "`$name` is reversed: use a row or a column",
                        )
                    val wraps: Boolean = node.string("layoutWrapType") == "wrap"
                    val scrolls: Boolean = scrollsHorizontally(node, vertical, wraps)
                    val givesWay: Boolean =
                        !vertical && !wraps && !scrolls && markYieldingLayer(node)
                    val isCollapseRow: Boolean = !vertical && !scrolls && markCollapseRow(node)
                    val modifiers: List<String> =
                        margins(node) +
                            size(node, parent) +
                            listOfNotNull(
                                clickSpaces[node],
                                if (givesWay && node.string("layoutItemHSizing") == "auto") {
                                    ownWidth()
                                } else {
                                    null
                                },
                                if (wraps) unboundedLines(node, vertical) else null,
                                if (!wraps && !vertical && hugsFilledHeight(node))
                                    contentHeight(listOf(node))
                                else null,
                            ) +
                            style(node) +
                            listOfNotNull(boardClick(node)) +
                            // Its padding scrolls with its layers, as the design shows them
                            listOfNotNull(
                                if (scrolls) horizontalScroll(PenpotScrolledRow.isAtEnd(node))
                                else null
                            ) +
                            padding(node) +
                            listOfNotNull(
                                if (isCollapseRow) "${PenpotCollapse.row(collapsePrefix)}()"
                                else null
                            )
                    val outerScroll: String? = scrollingRow
                    if (scrolls) scrollingRow = "`$name`"
                    val code: String =
                        frame(
                            composable =
                                when {
                                    wraps && vertical -> "FlowColumn"
                                    wraps -> "FlowRow"
                                    vertical -> "Column"
                                    else -> "Row"
                                },
                            modifier = "Modifier",
                            modifiers = modifiers,
                            arguments = arrangement(node, vertical, wraps),
                            children = children(node),
                            parent =
                                when {
                                    wraps && vertical -> Parent.FlowColumn
                                    wraps -> Parent.FlowRow
                                    vertical -> Parent.Column
                                    else -> Parent.Row
                                },
                            indent = indent,
                            list = node.takeIf(::isList),
                        )
                    scrollingRow = outerScroll
                    code
                }
                else -> {
                    problem(
                        PenpotScreenRule.Unsupported,
                        "`$name` is a ${node.string("type")}: a screen has boards, texts and copies of components",
                    )
                    "$pad// `$name`\n"
                }
            }
        }

        /**
         * The row or the copy that scrolls horizontally around the layers drawn now, as `` `chips`
         * ``, which gives them no width: one inside it can't scroll too.
         */
        private var scrollingRow: String? = null

        /**
         * The scroll of a row whose layers don't fit in its width, as a row of chips, which starts
         * at its end if the design shows it so.
         */
        private fun horizontalScroll(isAtEnd: Boolean = false): String {
            imports += "androidx.compose.foundation.horizontalScroll"
            return "horizontalScroll(${scrollState(isAtEnd)})"
        }

        private fun scrollState(isAtEnd: Boolean): String {
            imports += "androidx.compose.foundation.rememberScrollState"
            return PenpotScrolledRow.state(isAtEnd)
        }

        /** The start of the names of what is generated with the theme, as `Sample`. */
        private val collapsePrefix: String = theme.removeSuffix("Theme")

        /** The layers of the rows that hide the texts of their buttons: see [markCollapseRow]. */
        private val collapseLayers: MutableSet<JsonObject> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /**
         * If a [row] hides the text of a button of it marked with `@collapse`, or of a row in it,
         * where its layers don't fit. A row in another one has no width of its own, so the outer
         * one, which has the title that is beside the button, is the one that knows it.
         */
        private fun markCollapseRow(row: JsonObject): Boolean {
            if (row in collapseLayers) return false
            fun isRow(node: JsonObject): Boolean =
                node.child("copy") == null &&
                    node.string("layout") == "flex" &&
                    node.string("layoutFlexDir")?.startsWith("column") != true
            fun collapses(node: JsonObject): Boolean =
                node.objects("children").any { layer ->
                    val component: String? = layer.child("copy")?.string("component")
                    if (component == null) isRow(layer) && collapses(layer)
                    else collapses(layer, component)
                }
            if (!collapses(row)) return false
            fun mark(node: JsonObject) {
                node.objects("children").forEach { layer ->
                    collapseLayers += layer
                    if (isRow(layer)) mark(layer)
                }
            }
            mark(row)
            return true
        }

        /** The copy [node] hides its text, by its name or by the annotation of its [component]. */
        private fun collapses(node: JsonObject, component: String): Boolean =
            PenpotCollapse.of(component, node.strings("marks")) != null ||
                node.child("copy")?.string("annotation")?.let {
                    PenpotMarks(it, customMarks).collapse
                } != null

        /** The layers that give way in their rows: see [markYieldingLayer]. */
        private val yieldingLayers: MutableSet<JsonObject> =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /**
         * Finds the layer of a [row] of one line that gives way when they don't fit, as the
         * components do, so none of them is cut: it takes the width that the others leave, up to
         * its own, with `weight(1f, fill = false)`. It is the first one with a text that isn't a
         * value, as an amount, else the first one with a text. The last one already takes what the
         * ones before it leave. No layer gives way in a row with one that fills it, which does, nor
         * in a row of equals: see [PenpotTextLines.areEquals].
         */
        private fun markYieldingLayer(row: JsonObject): Boolean {
            val flow: List<JsonObject> =
                row.objects("children").filter { it.flag("absolute") != true }
            if (flow.any { it.string("layoutItemHSizing") == "fill" }) return false
            val texts: List<JsonObject> = flow.filter { layer ->
                val hugs: Boolean =
                    if (layer.string("type") == "text") layer.string("growType") == "auto-width"
                    else layer.string("layoutItemHSizing") == "auto"
                hugs && drawsText(layer) { true }
            }
            val components: List<String?> = texts.map { it.child("copy")?.string("component") }
            if (PenpotTextLines.areEquals(components)) return false
            val yielding: JsonObject =
                texts.firstOrNull { !drawsText(it, PenpotTextLines::isValue) }
                    ?: texts.firstOrNull()
                    ?: return false
            if (yielding === flow.last()) return false
            yieldingLayers += yielding
            return true
        }

        /** [layer] is a text that passes the [test], or has one inside that is drawn. */
        private fun drawsText(layer: JsonObject, test: (String) -> Boolean): Boolean =
            layer.flag("hidden") != true &&
                (layer.string("text")?.let(test) == true ||
                    layer.objects("children").any { drawsText(it, test) })

        /**
         * [node] is a copy that hugs its layers, of a component with a layer that fills its width,
         * as the figures of a card in a row: its composable would take all the width that it gets,
         * and the layers after it would have none, or another line.
         */
        private fun hugsFillingLayers(node: JsonObject): Boolean =
            apis[node.child("copy")?.string("component")]?.fillsWidth == true

        /**
         * The own width of a board that hugs its layers when one of them fills it, or gives way,
         * whose `weight` is a part of the width of the row, which has none in a parent that
         * scrolls.
         */
        private fun ownWidth(): String {
            imports += "androidx.compose.foundation.layout.IntrinsicSize"
            imports += "androidx.compose.foundation.layout.width"
            return "width(IntrinsicSize.Max)"
        }

        /**
         * If a board scrolls its layers horizontally: a row of one line marked with `@scroll:
         * horizontal` in its name, as `filters @scroll: horizontal`, or one whose layers are wider
         * than it in the design, where Penpot cuts them, as it clips its content. Only a row that
         * fills its parent or has a fixed width scrolls: one that hugs its layers is as wide as
         * them, and in a row that scrolls too it would have no width, so both are violations, as
         * the mark on a column or a board that wraps its layers. The layers of a row that scrolls
         * can't fill its width, which they have no end of.
         */
        private fun scrollsHorizontally(
            node: JsonObject,
            vertical: Boolean,
            wraps: Boolean,
        ): Boolean {
            val name: String = node.string("name").orEmpty()
            val marks: PenpotMarks = PenpotMarks.ofBoard(node.strings("marks"))
            marks.errors.forEach { problem(PenpotScreenRule.Marks, "`$name`: $it") }
            val marked: Boolean = marks.errors.isEmpty() && marks.scroll == PenpotScroll.Horizontal
            val mark: String = written(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)
            if (!marked && (vertical || wraps || !cutsItsLayers(node))) return false
            val outer: String? = scrollingRow
            when {
                vertical -> {
                    problem(
                        PenpotScreenRule.Marks,
                        "`$name` is `$mark`, but it is a column: make it a row, or remove the mark",
                    )
                    return false
                }
                wraps -> {
                    problem(
                        PenpotScreenRule.Marks,
                        "`$name` is `$mark`, but it wraps its layers, which never go out of it: make it a row of one line, or remove the mark",
                    )
                    return false
                }
                node.string("layoutItemHSizing") == "auto" -> {
                    problem(
                        PenpotScreenRule.Marks,
                        "`$name` is `$mark`, but its width hugs its layers, so they always fit: make it fill its parent or give it a sizing token",
                    )
                    return false
                }
                // A row that only cuts its layers is as wide as them in one that scrolls
                outer != null -> {
                    if (marked) {
                        problem(
                            PenpotScreenRule.Marks,
                            "`$name` is `$mark` inside $outer, which scrolls horizontally too and gives it no width: scroll only one of them",
                        )
                    }
                    return false
                }
            }
            node
                .objects("children")
                .filter { it.flag("absolute") != true && it.string("layoutItemHSizing") == "fill" }
                .forEach { layer ->
                    problem(
                        PenpotScreenRule.Layout,
                        "`${layer.string("name")}` fills the width of `$name`, which scrolls horizontally: make it hug its layers or give it a sizing token",
                    )
                }
            return true
        }

        /**
         * If the layers of a row of one line are wider than it in the design, where Penpot cuts
         * them as it clips its content: a row that fills its parent or has a fixed width, whose
         * layers hug their content or have a fixed width. A row that shows its content out of it,
         * or whose layers fill it, says nothing of a scroll.
         */
        private fun cutsItsLayers(node: JsonObject): Boolean {
            if (node.flag("showContent") == true) return false
            if (node.string("layoutItemHSizing") == "auto") return false
            val width: Double = node.double("width") ?: return false
            val layers: List<JsonObject> =
                node.objects("children").filter { it.flag("absolute") != true }
            if (layers.isEmpty() || layers.any { it.string("layoutItemHSizing") == "fill" }) {
                return false
            }
            val gap: Double = node.child("layoutGap")?.double("columnGap") ?: 0.0
            val padding: JsonObject? = node.child("layoutPadding")
            val content: Double =
                layers.sumOf { it.double("width") ?: 0.0 } +
                    gap * (layers.size - 1) +
                    (padding?.double("p2") ?: 0.0) +
                    (padding?.double("p4") ?: 0.0)
            return content - width > SizeTolerance
        }

        /**
         * A board that wraps its layers and hugs them across its lines, as a `FlowRow` whose height
         * hugs its lines: it measures them without the limit of its parent, as Penpot, which draws
         * every line of a hugging board even past the end of a board of a fixed height. A flow row
         * or column doesn't place the lines that pass that limit, so a line a few pixels taller
         * than in Penpot, by the texts, would be gone. Null for one that doesn't hug them.
         */
        private fun unboundedLines(node: JsonObject, vertical: Boolean): String? {
            val sizing: String? =
                node.string(if (vertical) "layoutItemHSizing" else "layoutItemVSizing")
            if (sizing != "auto") return null
            imports += "androidx.compose.ui.Alignment"
            return if (vertical) {
                imports += "androidx.compose.foundation.layout.wrapContentWidth"
                "wrapContentWidth(align = Alignment.Start, unbounded = true)"
            } else {
                imports += "androidx.compose.foundation.layout.wrapContentHeight"
                "wrapContentHeight(align = Alignment.Top, unbounded = true)"
            }
        }

        /**
         * If two layers of a board without a flex layout overlap, as a label over a picture, which
         * a row or a column can't draw: by their [offsets] in the board.
         */
        private fun overlaps(board: JsonObject): Boolean {
            val boxes: List<List<Double>> =
                board.objects("children").mapNotNull { layer ->
                    val offsets: JsonObject = layer.child("offsets") ?: return@mapNotNull null
                    val left: Double = offsets.double("left") ?: return@mapNotNull null
                    val top: Double = offsets.double("top") ?: return@mapNotNull null
                    val width: Double = layer.double("width") ?: 0.0
                    val height: Double = layer.double("height") ?: 0.0
                    listOf(left, top, left + width, top + height)
                }
            fun overlap(a: List<Double>, b: List<Double>): Boolean =
                a[0] < b[2] - SizeTolerance &&
                    b[0] < a[2] - SizeTolerance &&
                    a[1] < b[3] - SizeTolerance &&
                    b[1] < a[3] - SizeTolerance
            return boxes.indices.any { i ->
                (i + 1 until boxes.size).any { j -> overlap(boxes[i], boxes[j]) }
            }
        }

        /**
         * A board without a flex layout whose layers overlap, as a `Box` that stacks them, the
         * bottom one first. Each layer is placed as its constraints say: at an edge of the board,
         * at its center, or stretched between both edges. A layer away from that place, which only
         * a token could say, is a violation.
         */
        private fun stackCode(board: JsonObject, parent: Parent, indent: Int): String {
            imports += "androidx.compose.foundation.layout.Box"
            imports += "androidx.compose.ui.Alignment"
            val pad: String = "    ".repeat(indent)
            val modifiers: List<String> =
                margins(board) +
                    size(board, parent) +
                    style(board) +
                    listOfNotNull(boardClick(board))
            val chained: String = chain(modifiers, indent + 1)
            return buildString {
                append("${pad}Box(\n")
                if (chained.isNotEmpty()) append("$pad    modifier = Modifier$chained,\n")
                append("$pad) {\n")
                // Penpot lists the top layer first, a Box draws the last one over the others
                for (layer: JsonObject in board.objects("children").reversed()) {
                    val placed: StackPlacement? = stackPlacement(board, layer)
                    if (placed == null) {
                        checkUnplaced(layer)
                        continue
                    }
                    val fills: String = buildString {
                        if (placed.fillsWidth) {
                            imports += "androidx.compose.foundation.layout.fillMaxWidth"
                            append(".fillMaxWidth()")
                        }
                        if (placed.fillsHeight) {
                            imports += "androidx.compose.foundation.layout.fillMaxHeight"
                            append(".fillMaxHeight()")
                        }
                    }
                    append(
                        "$pad    Box(modifier = Modifier.align(Alignment.${placed.alignment})$fills) {\n"
                    )
                    append(child(placed.layer, Parent.Box, indent + 2))
                    append("$pad    }\n")
                }
                append("$pad}\n")
            }
        }

        /** Where a layer of a stacked board is: its alignment, and if it fills an axis. */
        private inner class StackPlacement(
            val layer: JsonObject,
            val alignment: String,
            val fillsWidth: Boolean,
            val fillsHeight: Boolean,
        )

        /**
         * The place of a [layer] in a stacked [board], from its constraints and its offsets; null
         * with a problem if it is away from an edge or from the center, or pinned to scale.
         */
        private fun stackPlacement(board: JsonObject, layer: JsonObject): StackPlacement? {
            val name: String = layer.string("name").orEmpty()
            val boardName: String = board.string("name").orEmpty()
            val offsets: JsonObject = layer.child("offsets").orEmpty()
            fun offset(side: String): Double = offsets.double(side) ?: 0.0
            fun flush(value: Double): Boolean = abs(value) <= SizeTolerance
            /** The alignment along an axis, as `Start`, and if the layer fills it. */
            fun axis(horizontal: Boolean): Pair<String, Boolean>? {
                val constraint: String =
                    layer.string(if (horizontal) "constraintsH" else "constraintsV")
                        ?: if (horizontal) "left" else "top"
                val (start: String, end: String) =
                    if (horizontal) "left" to "right" else "top" to "bottom"
                val (startEdge: String, endEdge: String) =
                    if (horizontal) "start" to "end" else "top" to "bottom"
                val (startAlignment: String, endAlignment: String) =
                    if (horizontal) "Start" to "End" else "Top" to "Bottom"
                fun away(distance: Double, edge: String): Nothing? {
                    problem(
                        PenpotScreenRule.Layout,
                        "`$name` is ${distance.format()} from the $edge of `$boardName`, without a token: pin it at the $edge, in a board with padding tokens for its layers",
                    )
                    return null
                }
                return when (constraint) {
                    start ->
                        if (flush(offset(start))) startAlignment to false
                        else away(offset(start), startEdge)
                    end ->
                        if (flush(offset(end))) endAlignment to false
                        else away(offset(end), endEdge)
                    "center" ->
                        if (flush(offset(start) - offset(end))) "Center" to false
                        else {
                            problem(
                                PenpotScreenRule.Layout,
                                "`$name` is pinned to the center of `$boardName`, but ${((offset(start) - offset(end)) / 2).format()} away from it, without a token: center it, or pin it at an edge in a board with padding tokens for its layers",
                            )
                            null
                        }
                    "scale" -> {
                        problem(
                            PenpotScreenRule.Layout,
                            "`$name` scales with `$boardName`: pin it at an edge, at both edges or at the center",
                        )
                        null
                    }
                    // Pinned to both edges, as `leftright`: it stretches with the board
                    else ->
                        when {
                            !flush(offset(start)) -> away(offset(start), startEdge)
                            !flush(offset(end)) -> away(offset(end), endEdge)
                            else -> startAlignment to true
                        }
                }
            }
            val (horizontal: String, fillsWidth: Boolean) = axis(horizontal = true) ?: return null
            val (vertical: String, fillsHeight: Boolean) = axis(horizontal = false) ?: return null
            val alignment: String =
                if (horizontal == "Center" && vertical == "Center") "Center"
                else "$vertical$horizontal"
            val sized: JsonObject =
                JsonObject(
                    layer +
                        listOfNotNull(
                            ("layoutItemHSizing" to JsonPrimitive("fill")).takeIf { fillsWidth },
                            ("layoutItemVSizing" to JsonPrimitive("fill")).takeIf { fillsHeight },
                        )
                )
            return StackPlacement(sized, alignment, fillsWidth, fillsHeight)
        }

        private fun text(node: JsonObject, parent: Parent, indent: Int): String {
            imports += "androidx.compose.foundation.text.BasicText"
            val pad: String = "    ".repeat(indent)
            val name: String = node.string("name").orEmpty()
            val tokens: JsonObject = node.child("appliedTokens").orEmpty()
            val typography: String? =
                tokens.string("typography")?.let { token(it, "the text style of `$name`") }
            val color: String? = tokens.string("fill")?.let { token(it, "the color of `$name`") }
            if (typography == null)
                problem(PenpotScreenRule.Tokens, "`$name` has no typography token: apply one")
            if (color == null)
                problem(
                    PenpotScreenRule.Tokens,
                    "`$name` has a color without a token: ${hints.applyColor(node.string(PenpotLayerStyles.FillColorKey), to = "its fill")}",
                )
            val drawn: String = node.string("text").orEmpty()
            val value: String =
                // The number of a year over its months is the one of each year
                if (drawnYear != null && drawn.trim() == drawnYear) YearNumber
                else
                    textCode(
                        Leaf(emptyList(), placedNames[node] ?: name, "String", literal(drawn)),
                        drawn,
                        node,
                    )
            val hugs: Boolean = node.string("growType") == "auto-width"
            val modifiers: List<String> =
                margins(node) +
                    size(node, parent) +
                    listOfNotNull(
                        PenpotTextBaseline.arguments(themes, fonts, tokens.string("typography"))
                            .also { arguments ->
                                if (arguments.any { ".sp" in it.second })
                                    imports += "androidx.compose.ui.unit.sp"
                            }
                            .joinToString(
                                prefix = "${PenpotTextBaseline.ScreensFunction}(",
                                postfix = ")",
                            ) { (name, value) ->
                                "$name = $value"
                            },
                        "${PenpotTextWidth.ScreensFunction}()".takeIf { hugs },
                    )
            val maxLines: Int? = maxLines(node)
            val align: String? = textAlign(node)
            val styled: String =
                if (align == null) "color = $color" else "color = $color, textAlign = $align"
            val line: List<Pair<String, String>> =
                PenpotTextDecoration.arguments(themes, fonts, tokens.string("typography")).orEmpty()
            if (line.isNotEmpty()) imports += "androidx.compose.ui.unit.sp"
            val function: String =
                if (line.isEmpty()) "BasicText" else PenpotTextDecoration.ScreensFunction
            return buildString {
                append("$pad$function(\n")
                append("$pad    text = $value,\n")
                if (modifiers.isNotEmpty())
                    append("$pad    modifier = Modifier${chain(modifiers, indent + 1)},\n")
                append("$pad    style = $typography.copy($styled),\n")
                line.forEach { (name, value) -> append("$pad    $name = $value,\n") }
                if (maxLines != null) {
                    append("$pad    maxLines = $maxLines,\n")
                    append("$pad    overflow = TextOverflow.Ellipsis,\n")
                }
                append("$pad)\n")
            }
        }

        /**
         * The most lines of a text before its ellipsis: the ones of the `@lines` mark in its name,
         * or one if it is as long as its text, without line breaks; null for one that wraps in all
         * the lines it needs.
         */
        private fun maxLines(node: JsonObject): Int? {
            val marks: PenpotMarks = PenpotMarks.ofText(node.strings("marks"))
            marks.errors.forEach {
                problem(PenpotScreenRule.Marks, "`${node.string("name")}`: $it")
            }
            val isOneLine: Boolean =
                node.string("growType") == "auto-width" && PenpotTextLines.Key !in node
            val lines: Int =
                marks.maxLines.firstOrNull()?.count ?: if (isOneLine) 1 else return null
            imports += "androidx.compose.ui.text.style.TextOverflow"
            return lines
        }

        /**
         * The alignment of the lines of a text, as `TextAlign.Center`, null for the one of the
         * start, which is the one of the style.
         */
        private fun textAlign(node: JsonObject): String? {
            val entry: String =
                when (val align: String? = node.string("textAlign")) {
                    null,
                    "left" -> return null
                    "center" -> "Center"
                    "right" -> "End"
                    "justify" -> "Justify"
                    else -> {
                        problem(
                            PenpotScreenRule.Unsupported,
                            "`${node.string("name")}` has the text alignment `$align`, which isn't left, center, right nor justify",
                        )
                        return null
                    }
                }
            imports += "androidx.compose.ui.text.style.TextAlign"
            return "TextAlign.$entry"
        }

        // endregion

        // region style

        /**
         * The paints of a board: its shadow, from a shadow token, and its fill, from a color token,
         * both with the shape of its corners.
         */
        private fun style(node: JsonObject): List<String> {
            val name: String = node.string("name").orEmpty()
            val tokens: JsonObject = node.child("appliedTokens").orEmpty()
            val fills: Int = node.double("fills")?.toInt() ?: 0
            val glow: String? = boardGlow(node)
            val hasShadow: Boolean =
                (node.double("shadows") ?: 0.0) > 0 && PenpotPictureGlow.ShadowsKey !in node
            val hasStroke: Boolean = (node.double("strokes") ?: 0.0) > 0
            if (fills == 0 && !hasShadow && !hasStroke) return listOfNotNull(glow)
            val shape: String? = shape(node)
            val modifiers: MutableList<String> = listOfNotNull(glow).toMutableList()
            if (hasShadow) shadow(node, shape)?.let { modifiers += it }
            val border: String? = if (hasStroke) border(node, shape) else null
            val bounds: String? = clickBounds(node, shape)
            if (fills == 0) return modifiers + listOfNotNull(border, bounds)
            if (fills > 1)
                problem(
                    PenpotScreenRule.Tokens,
                    "`$name` has $fills fills: use one, with a color token",
                )
            val token: String =
                tokens.string("fill")
                    ?: run {
                        problem(
                            PenpotScreenRule.Tokens,
                            "`$name` has a fill without a token: ${hints.applyColor(node.string(PenpotLayerStyles.FillColorKey))}",
                        )
                        return modifiers
                    }
            imports += "androidx.compose.foundation.background"
            token(token, "the fill of `$name`")?.let { color ->
                modifiers +=
                    if (shape == null) "background(color = $color)"
                    else "background(color = $color, shape = $shape)"
            }
            if (hasShadow) innerShadows(node, shape)?.let { modifiers += it }
            return modifiers + listOfNotNull(border, bounds)
        }

        /** The edges of a [board] with a background for the effects of the clicks inside it. */
        private fun clickBounds(board: JsonObject, shape: String?): String? {
            fun mayHaveClicks(node: JsonObject): Boolean =
                hasClicks(node) || hasLink(node) || node.objects("children").any(::mayHaveClicks)
            if (!isSeen(board) || board.objects("children").none(::mayHaveClicks)) return null
            return PenpotClickEffects.bounds(theme.removeSuffix("Theme")) +
                "(${shape?.let { "shape = $it" }.orEmpty()})"
        }

        /** The stroke of a board inside its [shape], from its tokens, or the one of some sides. */
        private fun border(node: JsonObject, shape: String?): String? {
            val name: String = node.string("name").orEmpty()
            val tokens: JsonObject = node.child("appliedTokens").orEmpty()
            val sides: JsonObject? = node.child(PenpotLayerStyles.StrokeSidesKey)
            val isRound: Boolean = RadiusCorners.any { (key, _) ->
                (node.double(key) ?: 0.0) != 0.0
            }
            val isOther: Boolean =
                (node.double("strokes") ?: 0.0) > 1 || PenpotLayerStyles.StrokeKindKey in node
            if (isOther || sides != null && isRound) {
                problem(
                    PenpotScreenRule.Unsupported,
                    "`$name`: a board of a screen draws one solid stroke, inside it, and in square corners if it isn't the same at the four sides: make it so, or put the board in a component",
                )
                return null
            }
            fun missing(what: String, fix: String): String? {
                problem(PenpotScreenRule.Tokens, "`$name`: $what has no token: $fix")
                return null
            }
            val color: String? =
                tokens.string("strokeColor")?.let { token(it, "the stroke of `$name`") }
                    ?: missing("the color of its stroke", "apply a color token to it")
            if (sides == null) {
                val width: String? =
                    PenpotLayerStyles.strokeWidth(node)?.let { token(it, "the stroke of `$name`") }
                        ?: missing("the width of its stroke", "apply a border token to it")
                if (color == null || width == null) return null
                imports += "androidx.compose.foundation.border"
                val outline: String = shape?.let { ", shape = $it" }.orEmpty()
                return "border(width = $width, color = $color$outline)"
            }
            val widths: List<String?> =
                PenpotSideBorder.drawn(sides).map { (key, value) ->
                    val side: String = PenpotSideBorder.Sides.getValue(key)
                    val width: String? =
                        tokens.string(key)?.let { token(it, "the stroke of `$name`") }
                            ?: missing(
                                "the width of its stroke at the $side",
                                hints.apply(PenpotTokenHints.Kind.Border, value),
                            )
                    width?.let { "$side = $it" }
                }
            if (color == null || null in widths) return null
            usesSideBorder = true
            return "penpotScreenSideBorder(${(listOf("color = $color") + widths).joinToString()})"
        }

        /**
         * The shape of the corners of a board, from its radius tokens, as
         * `RoundedCornerShape(topStart = SampleTheme.radius.xl, topEnd = SampleTheme.radius.xl)`,
         * null if it has none. A radius without a token is a violation.
         */
        private fun shape(node: JsonObject): String? {
            val name: String = node.string("name").orEmpty()
            val tokens: JsonObject = node.child("appliedTokens").orEmpty()
            val corners: List<String?> = RadiusCorners.map { (key, corner) ->
                val token: String? = tokens.string(key)
                when {
                    token != null -> token(token, "the $corner radius of `$name`")
                    (node.double(key) ?: 0.0) != 0.0 -> {
                        problem(
                            PenpotScreenRule.Tokens,
                            "`$name`: its $corner radius is ${node.double(key)!!.format()} without a token: ${hints.apply(PenpotTokenHints.Kind.Radius, node.double(key))}",
                        )
                        null
                    }
                    else -> null
                }
            }
            if (corners.all { it == null }) return null
            imports += "androidx.compose.foundation.shape.RoundedCornerShape"
            if (corners.distinct().size == 1) return "RoundedCornerShape(size = ${corners.first()})"
            return "RoundedCornerShape(" +
                RadiusCorners.zip(corners)
                    .filter { it.second != null }
                    .joinToString { (corner, value) -> "${corner.second} = $value" } +
                ")"
        }

        /** The glow of the only picture of a board marked with `@glow`, null without the mark. */
        private fun boardGlow(node: JsonObject): String? {
            if (PenpotPictureGlow.ShadowsKey !in node) return null
            val glow: PenpotGlow = PenpotMarks.ofBoard(node.strings("marks")).glow ?: return null
            fun pictures(layer: JsonObject): List<JsonObject> =
                when (layer.child("copy")?.string("group")) {
                    null -> layer.objects("children").flatMap(::pictures)
                    ImagesGroup -> listOf(layer)
                    else -> emptyList()
                }
            val name: String = node.string("name").orEmpty()
            val picture: JsonObject? = pictures(node).singleOrNull()
            if (picture == null) {
                problem(
                    PenpotScreenRule.Marks,
                    "`$name` is `${written(PenpotMarks.Glow, glow.value)}`, and it doesn't have one picture: write the mark in the name of the picture that glows, with its shadow, or remove it",
                )
                return null
            }
            val painter: String = drawing(picture, "`${picture.string("name")}`") ?: return null
            return glow(node, glow, painter, shape(node), crops = true)
        }

        /**
         * The [glow] behind the picture [painter], with the drop shadows of [node], whose color is
         * the one of the picture: see [PenpotPictureGlow].
         */
        private fun glow(
            node: JsonObject,
            glow: PenpotGlow,
            painter: String,
            shape: String?,
            crops: Boolean,
        ): String? {
            val shadows: List<PenpotShadow> =
                node.objects(PenpotPictureGlow.ShadowsKey).map(::PenpotShadow)
            val token: String? = node.child("appliedTokens")?.string("shadow")
            if (shadows.isEmpty() && token == null) {
                problem(
                    PenpotScreenRule.Marks,
                    "`${node.string("name")}` is `${written(PenpotMarks.Glow, glow.value)}`, and it has no drop shadow, which gives the glow its offset, blur and opacity: add one to it, or remove the mark",
                )
                return null
            }
            imports += "androidx.compose.ui.graphics.shadow.Shadow"
            val drawn: String =
                if (token != null) {
                    val value: String =
                        token(token, "the shadow of `${node.string("name")}`") ?: return null
                    if ((shadowLayers[token] ?: 1) > 1) "$value.drop" else "listOf($value)"
                } else {
                    imports += shadows.flatMap(PenpotPictureGlow::shadowImports)
                    shadows.joinToString(prefix = "listOf(", postfix = ")") {
                        PenpotPictureGlow.shadow(it)
                    }
                }
            val outline: String =
                shape
                    ?: "RectangleShape"
                        .also {
                            imports += "androidx.compose.ui.graphics.RectangleShape"
                        }
            return "${PenpotPictureGlow.Function}(image = $painter, shape = $outline, " +
                "shadows = $drawn, reflects = ${glow == PenpotGlow.Reflection}, crops = $crops)"
        }

        /** The drop shadow of a board, from a shadow token, drawn with its [shape]. */
        private fun shadow(node: JsonObject, shape: String?): String? {
            val name: String = node.string("name").orEmpty()
            val token: String =
                node.child("appliedTokens")?.string("shadow")
                    ?: run {
                        problem(
                            PenpotScreenRule.Tokens,
                            "`$name` has a shadow without a shadow token: apply one",
                        )
                        return null
                    }
            val shadow: String = token(token, "the shadow of `$name`") ?: return null
            if ((shadowLayers[token] ?: 1) > 1) return shadows("drop", "$shadow.drop", shape)
            imports += "androidx.compose.ui.draw.dropShadow"
            val outline: String =
                shape
                    ?: "RectangleShape"
                        .also {
                            imports += "androidx.compose.ui.graphics.RectangleShape"
                        }
            return "dropShadow(shape = $outline, shadow = $shadow)"
        }

        /** The inner shadows of a board with a shadow token of several layers, over its fill. */
        private fun innerShadows(node: JsonObject, shape: String?): String? {
            val token: String = node.child("appliedTokens")?.string("shadow") ?: return null
            if ((shadowLayers[token] ?: 1) <= 1) return null
            // A token that the theme doesn't have is already a violation of [shadow]
            val shadow: String =
                token(token, "the shadow of `${node.string("name")}`") ?: return null
            return shadows("inner", "$shadow.inner", shape)
        }

        /** Draws the [shadows] of a [kind], `drop` or `inner`, as Penpot: the first one on top. */
        private fun shadows(kind: String, shadows: String, shape: String?): String {
            imports += "androidx.compose.ui.draw.${kind}Shadow"
            imports += "androidx.compose.ui.graphics.shadow.Shadow"
            if (shape == null) imports += "androidx.compose.ui.graphics.RectangleShape"
            return "then($shadows.asReversed().fold<Shadow, Modifier>(Modifier) { modifier, shadow -> " +
                "modifier.${kind}Shadow(shape = ${shape ?: "RectangleShape"}, shadow = shadow) })"
        }

        /** The padding of [node], only the sides [keys] of [PaddingSides]. */
        private fun padding(
            node: JsonObject,
            keys: Set<String> = PaddingSides.keys,
        ): List<String> {
            val padding: JsonObject = node.child("layoutPadding") ?: return emptyList()
            val sides: Map<String, String> = PaddingSides.filterKeys { it in keys }
            val values: List<String> = sides.mapNotNull { (key, side) ->
                spacing(node, key, padding.double(key), "its $side padding")?.let { "$side = $it" }
            }
            if (values.isEmpty()) return emptyList()
            imports += "androidx.compose.foundation.layout.padding"
            return listOf("padding(${values.joinToString()})")
        }

        /** The padding of a copy as the argument of its component. */
        private fun paddingValues(node: JsonObject): String {
            imports += "androidx.compose.foundation.layout.PaddingValues"
            val padding: JsonObject? = node.child("layoutPadding")
            val values: List<String> = PaddingSides.mapNotNull { (key, side) ->
                spacing(node, key, padding?.double(key), "its $side padding")?.let { "$side = $it" }
            }
            if (values.isNotEmpty()) return "PaddingValues(${values.joinToString()})"
            imports += "androidx.compose.ui.unit.dp"
            return "PaddingValues(0.dp)"
        }

        /** The first modifiers of [node]: the one of its part of the screen, and its margins. */
        private fun margins(node: JsonObject): List<String> {
            val part: List<String> = listOfNotNull(partModifier)
            partModifier = null
            return part + marginPadding(node)
        }

        private fun marginPadding(node: JsonObject): List<String> {
            val margin: JsonObject = node.child("layoutItemMargin") ?: return emptyList()
            val sides: List<Pair<String, String>> =
                listOf("m1" to "top", "m2" to "end", "m3" to "bottom", "m4" to "start")
            val values: List<String> = sides.mapNotNull { (key, side) ->
                spacing(node, key, margin.double(key), "its $side margin")?.let { "$side = $it" }
            }
            if (values.isEmpty()) return emptyList()
            imports += "androidx.compose.foundation.layout.padding"
            return listOf("padding(${values.joinToString()})")
        }

        /** The token of a spacing, null if it is 0; a value without a token is a violation. */
        private fun spacing(node: JsonObject, key: String, value: Double?, what: String): String? {
            val token: String? = node.child("appliedTokens")?.string(key)
            if (token != null) return token(token, "$what of `${node.string("name")}`")
            if ((value ?: 0.0) != 0.0) {
                problem(
                    PenpotScreenRule.Tokens,
                    "`${node.string("name")}`: $what is ${value!!.format()} without a token: ${hints.apply(PenpotTokenHints.Kind.Spacing, value)}",
                )
            }
            return null
        }

        private fun gap(node: JsonObject, vertical: Boolean): String? {
            val key: String = if (vertical) "rowGap" else "columnGap"
            return spacing(node, key, node.child("layoutGap")?.double(key), "its gap")
        }

        /**
         * An [arrangement] that spreads the layers, with the [gap] as the minimum space between
         * them, as in Penpot and in the components: Compose's ones have none, so a layer that fills
         * the rest, or a long text, would touch the next one.
         */
        private fun spread(arrangement: String, gap: String?): String {
            if (gap == null) return arrangement
            usesMinimumGap = true
            return "PenpotScreenMinimumGap($arrangement, $gap)"
        }

        /**
         * The arrangement of the layers of a board along its flow, and their alignment across it.
         * One that [wraps] its layers, a flow row or column, also spaces its lines with its other
         * gap, and aligns the layers of each line.
         */
        private fun arrangement(
            node: JsonObject,
            vertical: Boolean,
            wraps: Boolean = false,
        ): List<String> {
            val gap: String? = gap(node, vertical)
            val justify: String = node.string("layoutJustifyContent") ?: "start"
            val (start: String, center: String, end: String) =
                if (vertical) Triple("Top", "CenterVertically", "Bottom")
                else Triple("Start", "CenterHorizontally", "End")
            val parameter: String = if (vertical) "verticalArrangement" else "horizontalArrangement"
            val main: String? =
                when (justify) {
                    "start" -> gap?.let { "Arrangement.spacedBy($it)" }
                    "center" ->
                        gap?.let { "Arrangement.spacedBy($it, Alignment.$center)" }
                            ?: "Arrangement.Center"
                    "end" ->
                        gap?.let { "Arrangement.spacedBy($it, Alignment.$end)" }
                            ?: "Arrangement.$end"
                    "space-between" -> spread("Arrangement.SpaceBetween", gap)
                    "space-around" -> spread("Arrangement.SpaceAround", gap)
                    "space-evenly" -> spread("Arrangement.SpaceEvenly", gap)
                    else -> {
                        problem(
                            PenpotScreenRule.Unsupported,
                            "`${node.string("name")}` justifies its layers as `$justify`: not supported",
                        )
                        null
                    }
                }
            val align: String = node.string("layoutAlignItems") ?: "start"
            val crossParameter: String =
                when {
                    wraps && vertical -> "itemHorizontalAlignment"
                    wraps -> "itemVerticalAlignment"
                    vertical -> "horizontalAlignment"
                    else -> "verticalAlignment"
                }
            // The lines of a flow are spaced by the gap across it
            val lines: String? =
                if (wraps) {
                    gap(node, !vertical)?.let {
                        val lineParameter: String =
                            if (vertical) "horizontalArrangement" else "verticalArrangement"
                        "$lineParameter = Arrangement.spacedBy($it)"
                    }
                } else null
            val cross: String? =
                when (align) {
                    "start" -> null
                    "center" ->
                        if (vertical) "Alignment.CenterHorizontally"
                        else "Alignment.CenterVertically"
                    "end" -> if (vertical) "Alignment.End" else "Alignment.Bottom"
                    // Each layer already fills the board, so nothing is left to stretch
                    "stretch" if areAcross(node, vertical, "fill") -> null
                    else -> {
                        problem(
                            PenpotScreenRule.Layout,
                            "`${node.string("name")}` aligns its layers as `$align`: use start, center or end, and make the layers fill",
                        )
                        null
                    }
                }
            val arguments: List<String> =
                listOfNotNull(
                    main?.let { "$parameter = $it" },
                    lines,
                    cross?.let { "$crossParameter = $it" },
                )
            if (main != null || lines != null)
                imports += "androidx.compose.foundation.layout.Arrangement"
            if (arguments.any { "Alignment." in it }) imports += "androidx.compose.ui.Alignment"
            return arguments
        }

        /** If the layers in the flow of [node] have the [sizing] across it, as `fill`. */
        private fun areAcross(node: JsonObject, vertical: Boolean, sizing: String): Boolean =
            node
                .objects("children")
                .filter { it.flag("absolute") != true }
                .all {
                    it.string(if (vertical) "layoutItemHSizing" else "layoutItemVSizing") == sizing
                }

        // endregion

        // region size

        /**
         * The size of a layer in its [parent]: fill, hug, a sizing token or the one of its main;
         * and its [opacity].
         */
        private fun size(node: JsonObject, parent: Parent): List<String> =
            limited(node, horizontal = true, parent) +
                limited(node, horizontal = false, parent) +
                listOfNotNull(if (growsWithFill(node)) contentHeight(listOf(node)) else null) +
                alignSelf(node, parent) +
                listOfNotNull(opacity(node))

        /**
         * The opacity of a layer, or the one that a copy has and its main doesn't, as `alpha(…)`
         * with its token. A blur, or an effect that a copy changes of its component, is a
         * violation.
         */
        private fun opacity(node: JsonObject): String? {
            val name: String = node.string("name").orEmpty()
            node.string(PenpotLayerEffects.OfMainKey)?.let { effects ->
                val component: String = node.child("copy")?.string("component").orEmpty()
                problem(
                    PenpotScreenRule.Overrides,
                    "`$name` changes $effects of `$component`, which draws it: reset it, or add a variant to the component",
                )
                return null
            }
            if (PenpotLayerEffects.BlurKey in node) {
                problem(
                    PenpotScreenRule.Unsupported,
                    "`$name` has a blur, which only a component draws: remove it, or put the layer in a component",
                )
            }
            val value: Double = node.double(PenpotLayerEffects.OpacityKey) ?: return null
            val token: String =
                node.child("appliedTokens")?.string(PenpotLayerEffects.OpacityKey)
                    ?: run {
                        problem(
                            PenpotScreenRule.Tokens,
                            "`$name`: its opacity is ${value.format()} without a token: ${hints.apply(PenpotTokenHints.Kind.Opacity, value)}",
                        )
                        return null
                    }
            val opacity: String = token(token, "the opacity of `$name`") ?: return null
            imports += "androidx.compose.ui.draw.alpha"
            return "alpha($opacity)"
        }

        /**
         * [node], whose height is a token, is at least that high, and grows with its texts, which
         * would be cut with a larger font, as in the components. Not one whose picture, or whose
         * layer that fills its height, has the height that the texts leave.
         */
        private fun growsWithTexts(node: JsonObject): Boolean {
            if (node.string("type") != "frame" || !drawsText(node) { true }) return false
            return boardsOf(node).none { board ->
                hasFillingLayer(board) || board.objects("children").any(::fillsWithPicture)
            }
        }

        /** The boards that draw [node]: itself, or the mains of its component if it is a copy. */
        private fun boardsOf(node: JsonObject): List<JsonObject> {
            val component: String = node.child("copy")?.string("component") ?: return listOf(node)
            return mains[component].orEmpty()
        }

        /** [layer] is a picture without a height of its own, or a board that one fills. */
        private fun fillsWithPicture(layer: JsonObject): Boolean {
            val hasHeight: Boolean = layer.child("appliedTokens")?.string("height") != null
            if (hasHeight || layer.string("layoutItemVSizing") == "auto") return false
            val isPicture: Boolean =
                layer.child("copy")?.string("group") == ImagesGroup || "image" in layer
            return isPicture ||
                boardsOf(layer).any { it.objects("children").any(::fillsWithPicture) }
        }

        /** [layer] is as high as its board, by its sizing or by its constraints. */
        private fun fillsHeight(layer: JsonObject): Boolean =
            layer.string("layoutItemVSizing") == "fill" ||
                layer.string("constraintsV") in setOf("topbottom", "scale")

        /** [node] is higher than its token with its texts, and one of its layers fills it. */
        private fun growsWithFill(node: JsonObject): Boolean =
            node.string("layoutItemVSizing").let { it == null || it == "fix" } &&
                node.child("appliedTokens")?.string("height") != null &&
                growsWithTexts(node) &&
                boardsOf(node).any { it.objects("children").any(::fillsHeight) }

        /**
         * The row [node] is as high as its highest layer, and another one fills that height:
         * without it that layer would take all the height that the screen has left.
         */
        private fun hugsFilledHeight(node: JsonObject): Boolean =
            node.string("layoutItemVSizing") == "auto" &&
                node.objects("children").any {
                    it.flag("absolute") != true &&
                        it.flag("hidden") != true &&
                        it.string("layoutItemVSizing") == "fill"
                }

        /** [node] draws a calendar, also inside a component. */
        private fun drawsCalendar(node: JsonObject): Boolean {
            if (node.flag("hidden") == true) return false
            if (apis[node.child("copy")?.string("component")]?.calendar != null) return true
            return boardsOf(node).any { it.objects("children").any(::drawsCalendar) }
        }

        /** The height that [layers], the content of a board, have, for the ones that fill it. */
        private fun contentHeight(layers: List<JsonObject>): String {
            layers.firstOrNull(::drawsCalendar)?.let { layer ->
                problem(
                    PenpotScreenRule.Calendars,
                    "`${layer.string("name")}` has a calendar, whose height isn't known before it is drawn, and a layer beside it or inside it fills the height that is left: make that layer hug its layers",
                )
            }
            imports += "androidx.compose.foundation.layout.IntrinsicSize"
            imports += "androidx.compose.foundation.layout.height"
            return "height(IntrinsicSize.Min)"
        }

        /**
         * The size of a layer along an axis after its minimum and maximum sizes, as `widthIn(max =
         * …).fillMaxWidth()`. A `weight(1f)` is an exact size, which a maximum after it can't
         * change, so a layer that fills with a maximum is `weight(1f, fill = false).widthIn(max =
         * …).fillMaxWidth()`.
         *
         * A board that wraps breaks its lines by the minimum sizes of the layers that fill it, as
         * Penpot does, not by their content, as a text that would be longer than its line: a layer
         * that fills it with a minimum and no maximum starts at that size, `width(min)`, and its
         * `weight(1f)` grows it to fill its line.
         */
        private fun limited(node: JsonObject, horizontal: Boolean, parent: Parent): List<String> {
            val size: String? = axis(node, horizontal, parent)
            val limits: Limits = limits(node, horizontal) ?: return listOfNotNull(size)
            if (size == Shrink) {
                imports += "androidx.compose.foundation.layout.${limits.function}"
                return listOf(size, limits.call)
            }
            val isWeighted: Boolean = size == "weight(1f)"
            if (isWeighted && parent.wraps && limits.min != null && limits.max == null) {
                if (horizontal && node in collapseLayers) {
                    return listOf("${PenpotCollapse.width(collapsePrefix)}(${limits.min})", size)
                }
                val dimension: String = if (horizontal) "width" else "height"
                imports += "androidx.compose.foundation.layout.$dimension"
                return listOf("$dimension(${limits.min})", size)
            }
            imports += "androidx.compose.foundation.layout.${limits.function}"
            if (!isWeighted || limits.max == null) return listOfNotNull(limits.call, size)
            val fill: String = if (horizontal) "fillMaxWidth" else "fillMaxHeight"
            imports += "androidx.compose.foundation.layout.$fill"
            return listOf("weight(1f, fill = false)", limits.call, "$fill()")
        }

        /**
         * The minimum and maximum sizes of a layer along an axis, from their sizing tokens, as
         * `widthIn(min = SampleTheme.size.column)`, null without them. One without a token is a
         * violation.
         */
        private fun limits(node: JsonObject, horizontal: Boolean): Limits? {
            val name: String = node.string("name").orEmpty()
            val dimension: String = if (horizontal) "width" else "height"
            val axis: String = if (horizontal) "W" else "H"
            val values: Map<String, String> =
                listOf("min" to "minimum", "max" to "maximum")
                    .mapNotNull { (bound, what) ->
                        val key = "layoutItem${bound.replaceFirstChar(Char::uppercaseChar)}$axis"
                        val value: Double =
                            node.double(key)?.takeIf { it > 0.0 } ?: return@mapNotNull null
                        val token: String? = node.child("appliedTokens")?.string(key)
                        if (token == null) {
                            problem(
                                PenpotScreenRule.Sizes,
                                "`$name`: its $what $dimension ${value.format()} has no token: ${hints.apply(PenpotTokenHints.Kind.Size, value)}",
                            )
                            return@mapNotNull null
                        }
                        token(token, "the $what $dimension of `$name`")?.let { bound to it }
                    }
                    .toMap()
            if (values.isEmpty()) return null
            val function: String = if (horizontal) "widthIn" else "heightIn"
            return Limits(function, min = values["min"], max = values["max"])
        }

        private fun axis(node: JsonObject, horizontal: Boolean, parent: Parent): String? {
            val name: String = node.string("name").orEmpty()
            val sizing: String =
                node.string(if (horizontal) "layoutItemHSizing" else "layoutItemVSizing") ?: "fix"
            val dimension: String = if (horizontal) "width" else "height"
            // It hugs its content, up to what the other layers of its row leave
            if (horizontal && parent == Parent.Row && node in yieldingLayers) return Shrink
            when (sizing) {
                "fill" -> {
                    val weighted: Boolean = if (horizontal) parent.isRow else parent.isColumn
                    return if (weighted) "weight(1f)"
                    else {
                        val function: String = if (horizontal) "fillMaxWidth" else "fillMaxHeight"
                        imports += "androidx.compose.foundation.layout.$function"
                        "$function()"
                    }
                }
                "auto" -> return if (horizontal && hugsFillingLayers(node)) ownWidth() else null
            }
            if (node.string("type") == "text") {
                val grow: String? = node.string("growType")
                if (grow == "auto-width" || (!horizontal && grow == "auto-height")) return null
            }
            val token: String? = node.child("appliedTokens")?.string(dimension)
            if (token != null) {
                val size: String = token(token, "the $dimension of `$name`") ?: return null
                if (!horizontal && growsWithTexts(node)) {
                    imports += "androidx.compose.foundation.layout.heightIn"
                    return "heightIn(min = $size)"
                }
                imports += "androidx.compose.foundation.layout.$dimension"
                return "$dimension($size)"
            }
            val value: Double = node.double(dimension) ?: 0.0
            val copy: JsonObject? = node.child("copy")
            val main: Double? = copy?.double(if (horizontal) "mainWidth" else "mainHeight")
            if (copy != null && main != null && abs(main - value) <= SizeTolerance) {
                if (leavesSize(copy, horizontal)) {
                    problem(
                        PenpotScreenRule.Sizes,
                        "${layerPath(node)}: $dimension ${value.format()} is fixed without a sizing token, and `${copy.string("component")}` leaves its $dimension to the layout it is in, so the screen would drop it: apply a sizing token to its $dimension, or make it fill or hug",
                    )
                }
                return null
            }
            val fix: String =
                if (copy != null && main != null)
                    "`${copy.string("component")}` is ${main.format()}: use that size, hug, fill or ${hints.apply(PenpotTokenHints.Kind.Size, value, to = "its $dimension")}"
                else
                    "make it fill, hug or ${hints.apply(PenpotTokenHints.Kind.Size, value, to = "its $dimension")}"
            problem(PenpotScreenRule.Sizes, "`$name`: $dimension ${value.format()} is fixed: $fix")
            return null
        }

        /**
         * The component of [copy] leaves its size along one axis to the layout it is in: a main of
         * it is fixed there without a sizing token nor limits, so its composable doesn't have that
         * size, and a copy that keeps it has to say it, as the components do. Along the height,
         * only the mains whose height is their caller's are, the ones that spread their layers or
         * have a layer that fills it; a component written by hand has no size of Penpot along any
         * axis. The icons and the images are sized by their own drawings, and the official
         * components of Material 3, marked with `@material`, by Material.
         */
        private fun leavesSize(copy: JsonObject, horizontal: Boolean): Boolean {
            val component: String = copy.string("component") ?: return false
            if (copy.string("group") in setOf(IconsGroup, ImagesGroup)) return false
            val isHandWritten: Boolean = component in this@PenpotScreensGenerator.handWritten
            val variants: List<JsonObject> = mains[component].orEmpty()
            val isMaterial: Boolean = variants.any { main ->
                PenpotMarks(main.child("copy")?.string("annotation"), customMarks).material != null
            }
            if (isMaterial) return false
            return variants.any { main ->
                isFixedWithoutToken(main, horizontal) &&
                    (isHandWritten || horizontal || spreadsLayers(main) || hasFillingLayer(main))
            }
        }

        /** [node] is fixed along one axis without a sizing token, a minimum or a maximum. */
        private fun isFixedWithoutToken(node: JsonObject, horizontal: Boolean): Boolean {
            val sizing: String =
                node.string(if (horizontal) "layoutItemHSizing" else "layoutItemVSizing") ?: "fix"
            val dimension: String = if (horizontal) "width" else "height"
            val axis: String = if (horizontal) "W" else "H"
            val hasLimits: Boolean =
                listOf("Min", "Max").any { bound ->
                    (node.double("layoutItem$bound$axis") ?: 0.0) > 0.0
                }
            return sizing == "fix" &&
                node.child("appliedTokens")?.string(dimension) == null &&
                !hasLimits
        }

        /** A column that spreads its layers with `space-between`: its height is its caller's. */
        private fun spreadsLayers(node: JsonObject): Boolean =
            node.string("layout") == "flex" &&
                node.string("layoutJustifyContent") == "space-between" &&
                node.string("layoutFlexDir") == "column"

        /** A column with a layer that fills its height: its height is its caller's. */
        private fun hasFillingLayer(node: JsonObject): Boolean =
            node.string("layout") == "flex" &&
                node.string("layoutWrapType") != "wrap" &&
                node.string("layoutFlexDir") == "column" &&
                node.objects("children").any { layer ->
                    layer.flag("absolute") != true && layer.string("layoutItemVSizing") == "fill"
                }

        /**
         * The names of the layers from the board that is drawing down to [node], as `content ›
         * card`, or its own name if it isn't one of its layers.
         */
        private fun layerPath(node: JsonObject): String =
            "`${layersDownTo(node).joinToString(" › ") { it.string("name").orEmpty() }}`"

        /** The layers from the board that is drawing, out of it, down to [node]. */
        private fun layersDownTo(node: JsonObject): List<JsonObject> {
            fun find(layer: JsonObject, path: List<JsonObject>): List<JsonObject>? {
                val here: List<JsonObject> = path + layer
                if (layer === node) return here
                return layer.objects("children").firstNotNullOfOrNull { find(it, here) }
            }
            return currentBoard?.let { board -> find(board, emptyList())?.drop(1) } ?: listOf(node)
        }

        private fun alignSelf(node: JsonObject, parent: Parent): List<String> {
            if (parent == Parent.Box) return emptyList()
            val self: String = node.string("layoutItemAlignSelf") ?: return emptyList()
            val vertical: Boolean = parent.isColumn
            val alignment: String =
                when (self) {
                    "start" -> if (vertical) "Start" else "Top"
                    "center" -> if (vertical) "CenterHorizontally" else "CenterVertically"
                    "end" -> if (vertical) "End" else "Bottom"
                    else -> {
                        problem(
                            PenpotScreenRule.Layout,
                            "`${node.string("name")}` aligns itself as `$self`: use start, center or end",
                        )
                        return emptyList()
                    }
                }
            imports += "androidx.compose.ui.Alignment"
            return listOf("align(Alignment.$alignment)")
        }

        // endregion

        // region copies

        /**
         * The [click] on a copy whole, whose component isn't clicked, with the effects of the
         * clicks of the components: see [PenpotClickEffects].
         */
        private fun ownClick(
            api: PenpotComponentApi,
            copy: JsonObject,
            role: String,
            click: String,
        ): String {
            val shape: String? =
                api.parameters.firstOrNull { it.name == "shape" }?.default?.takeIf { "when" !in it }
            val look: PenpotClickEffects.Look =
                clickLook(api, copy) ?: PenpotClickEffects.Look(PenpotClickEffects.Kind.Around)
            return ownClick(
                look = look,
                shape = shape.takeIf { look.kind != PenpotClickEffects.Kind.Circle },
                role = role,
                click = click,
            )
        }

        private fun ownClick(
            look: PenpotClickEffects.Look,
            shape: String?,
            role: String,
            click: String,
        ): String {
            if (shape?.startsWith("RoundedCornerShape") == true) {
                imports += "androidx.compose.foundation.shape.RoundedCornerShape"
            }
            if (shape == "CircleShape") {
                imports += "androidx.compose.foundation.shape.CircleShape"
            }
            if (shape == "RectangleShape") {
                imports += "androidx.compose.ui.graphics.RectangleShape"
            }
            imports += "androidx.compose.ui.graphics.Color"
            val prefix: String = theme.removeSuffix("Theme")
            return "then(${PenpotClickEffects.click(prefix)}(enabled = true, " +
                "kind = ${PenpotClickEffects.kind(prefix, look.kind)}, content = Color.Unspecified" +
                look.flags.joinToString("") { ", $it = true" } +
                "${shape?.let { ", shape = $it" }.orEmpty()}) { effects -> " +
                "Modifier.clickable(${role}interactionSource = null, indication = effects, " +
                "onClick = $click) })"
        }

        /**
         * The click of a copy whose component isn't clicked: the `@clickable` in its name, or a
         * link of the prototype that starts at it. Null without one.
         */
        private fun ownClickable(node: JsonObject, api: PenpotComponentApi): PenpotClickable? {
            val own: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"), customMarks)
            own.clickable?.let {
                return it
            }
            val isClicked: Boolean =
                api.marks.clickable != null || api.parameters.any { it.name == ClickCallback }
            return PenpotClickable.Plain.takeIf { !isClicked && hasLink(node) }
        }

        /** If the name of the copy [node] says that it isn't clicked, with `@not-clickable`. */
        private fun isNotClickable(node: JsonObject): Boolean =
            PenpotMarks.ofCopy(node.strings("marks"), customMarks).isNotClickable

        private fun hasLink(layer: JsonObject): Boolean =
            layer.objects("interactions").any {
                it.string("event") == null && PenpotScreenLinks.ProblemKey !in it
            }

        /** The callback of the click on the layer [node], a copy or a board, as code. */
        private fun clickOf(node: JsonObject, path: List<String>): String {
            val own = Leaf(path, ClickCallback, "() -> Unit", "{}")
            val leaf: Leaf = if (literal > 0) itemClick(node, own) else own
            if (literal == 0) {
                val link: Link? = link(node, leaf)
                val other: Link? = variantLinks[leaf.key]
                if (link != null && other != null && other.screen != link.screen) {
                    problem(
                        PenpotScreenRule.Names,
                        "the layers named `${path.last()}` link to $other and to $link: give each one a name of its own",
                    )
                }
                variantClicks += leaf.key
                link?.let { variantLinks[leaf.key] = it }
            }
            imports += "androidx.compose.foundation.clickable"
            return placeholder(leaf)
        }

        /** The click of a [board] of the screen with a link of the prototype, as a card. */
        private fun boardClick(board: JsonObject): String? {
            if (!hasLink(board)) return null
            fun texts(layer: JsonObject): Boolean =
                layer.string("type") == "text" || layer.objects("children").any(::texts)
            val size: List<Double> = listOfNotNull(board.double("width"), board.double("height"))
            val isIcon: Boolean =
                !texts(board) && size.size == 2 && size.max() <= minOf(size.min() * 1.25, 56.0)
            val padding: JsonObject? = board.child("layoutPadding")
            fun hasSpace(vararg keys: String): Boolean = keys.all {
                (padding?.double(it) ?: 0.0) >= 8.0
            }
            val kind: PenpotClickEffects.Kind =
                when {
                    isSeen(board) -> PenpotClickEffects.Kind.Layer
                    isIcon -> PenpotClickEffects.Kind.Circle
                    else -> PenpotClickEffects.Kind.Around
                }
            val isAround: Boolean = kind == PenpotClickEffects.Kind.Around
            return ownClick(
                look =
                    PenpotClickEffects.Look(
                        kind = kind,
                        hasSides = isAround && hasSpace("p2", "p4"),
                        hasTops = isAround && hasSpace("p1", "p3"),
                    ),
                shape = shape(board) ?: "RectangleShape".takeIf { isSeen(board) },
                role = "",
                click = clickOf(board, listOf(board.string("name").orEmpty())),
            )
        }

        private fun copyCode(
            node: JsonObject,
            copy: JsonObject,
            parent: Parent,
            indent: Int,
        ): String {
            val pad: String = "    ".repeat(indent)
            val component: String = copy.string("component").orEmpty()
            val marks: Set<String> = marks(node)
            when {
                StatusBarMark in marks -> {
                    imports += "androidx.compose.foundation.layout.Spacer"
                    imports += "androidx.compose.foundation.layout.WindowInsets"
                    imports += "androidx.compose.foundation.layout.statusBars"
                    imports += "androidx.compose.foundation.layout.windowInsetsTopHeight"
                    return "${pad}Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.statusBars))\n"
                }
                BarInsetMark in marks -> {
                    val top: Boolean =
                        insets[node]
                            ?: run {
                                // The content has the space of the bar as its padding instead
                                boardProblem(
                                    PenpotScreenRule.Marks,
                                    "`${node.string("name")}` is a bar inset away from the start and the end of the content of a screen with bars pinned over it: put it first or last in the content, under or over its bars",
                                )
                                return ""
                            }
                    imports += "androidx.compose.foundation.layout.Spacer"
                    imports += "androidx.compose.foundation.layout.height"
                    val padding: String = if (top) "Top" else "Bottom"
                    return "${pad}Spacer(modifier = Modifier.height(bars.calculate${padding}Padding()))\n"
                }
                NavigationBarMark in marks -> {
                    imports += "androidx.compose.foundation.layout.Spacer"
                    imports += "androidx.compose.foundation.layout.WindowInsets"
                    imports += "androidx.compose.foundation.layout.navigationBars"
                    imports += "androidx.compose.foundation.layout.windowInsetsBottomHeight"
                    return "${pad}Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))\n"
                }
            }
            val icons: ItemIcons? = itemIcons
            if (icons != null && copy.string("group") == IconsGroup) {
                return itemIcon(node, icons, parent, indent)
            }
            when (copy.string("group")) {
                IconsGroup -> return icon(node, copy, parent, indent)
                ImagesGroup ->
                    if (PenpotMarks.ofCopy(node.strings("marks"), customMarks).custom == null) {
                        return image(node, parent, indent)
                    }
            }
            val modifiers: List<String> =
                margins(node) + size(node, parent) + listOfNotNull(clickSpaces[node])
            val modifier: String? =
                if (modifiers.isEmpty()) null else "Modifier${chain(modifiers, indent + 1)}"
            if (copy.string("group") == ImagesGroup) {
                PenpotMarks.ofCopy(node.strings("marks"), customMarks).errors.forEach {
                    problem(PenpotScreenRule.Marks, "`${node.string("name")}`: $it")
                }
                return handWritten(node, component, modifier, indent)
            }
            if (component in handWritten) return handWritten(node, component, modifier, indent)
            if (isBoardUnfinished && PenpotMarks.UnderConstruction in marks) {
                return pad + noticeCall(node, modifier, indent) + "\n"
            }
            return pad + call(node, listOf(placedName(node)), modifier, emptyList(), indent) + "\n"
        }

        /** The notice of a board under construction is drawing. */
        private var drawsNotice: Boolean = false

        /**
         * The call of the notice of a board under construction, whose texts are the ones of its
         * main, and not parameters of the screen, as it leaves with the mark.
         */
        private fun noticeCall(node: JsonObject, modifier: String?, indent: Int): String {
            drawsNotice = true
            literal++
            val code: String = call(node, listOf(placedName(node)), modifier, emptyList(), indent)
            literal--
            drawsNotice = false
            if (NoSample in code) {
                val component: String? = node.child("copy")?.string("component")
                problem(
                    PenpotScreenRule.Marks,
                    "`$component`, the notice of the screens under construction, has a layer whose content the design doesn't give, as a component written by hand: remove it",
                )
            }
            return code
        }

        /**
         * The click of a button of the notice, a callback of the screen named after the screen that
         * it goes to, as `onProfileClick`, or `onBackClick`, or null if [node] goes nowhere.
         */
        private fun destinationClick(
            node: JsonObject,
            parameter: PenpotComponentParameter,
        ): String? {
            val link: JsonObject = node.objects("interactions").firstOrNull() ?: return null
            val destination: String? = link.string("screen")
            val name: String = destination?.let { PenpotOverlayKind.of(it)?.first ?: it } ?: "Back"
            val goes: String = if (destination == null) "goes back" else "goes to `$name`"
            val leaf =
                Leaf(
                    path = listOf("under construction", name),
                    local = parameter.name,
                    type = parameter.type,
                    sample = "{}",
                    imports = parameter.imports,
                    doc = "`${parameter.name}` of the button of the notice that $goes.",
                )
            variantClicks += leaf.key
            link(node, leaf)?.let { variantLinks[leaf.key] = it }
            // It is a callback of the screen, unlike the rest of the notice
            val outer: Int = literal
            literal = 0
            return placeholder(leaf).also { literal = outer }
        }

        /** What the clicks of the board that is drawing do, by the key of their callback. */
        private val variantActions: MutableMap<String, MutableList<ClickAction>> = linkedMapOf()

        /**
         * The code of each parameter of the copy that is drawing, also of the ones that only its
         * variant has.
         */
        private var drawnParameters: MutableList<Pair<PenpotComponentParameter, String>> =
            mutableListOf()

        /**
         * Keeps what the clicks of a copy do, whose callbacks are parameters of the screen: the
         * fixed texts and the icons of what is clicked, by its parameter, and its link. The texts
         * that are data say what is clicked, and not what the click does.
         */
        private fun clickActions(
            node: JsonObject,
            api: PenpotComponentApi,
            path: List<String>,
            isClickedWhole: Boolean,
        ) {
            val (ofScreen, ofDesign) = drawnParameters.partition { it.second.startsWith(LeafMark) }
            val layers: Map<String, JsonObject> = clickedLayers(node, api)
            val clicks: List<String> =
                ofScreen.map { it.first.name }.filter { it in RootClicks || it in layers } +
                    listOf(ClickCallback).filter { isClickedWhole }
            if (clicks.isEmpty()) return
            val around: List<JsonObject> = layersDownTo(node).takeWhile { it.child("copy") == null }
            for (click: String in clicks) {
                // A click on a layer does what that layer says, and one on the copy what the rest
                val clicked: List<Pair<PenpotComponentParameter, String>> =
                    ofDesign.filter { (parameter, code) ->
                        val name: String = parameter.layer.orEmpty()
                        fun JsonObject.has(): Boolean =
                            string("name") == name || find(this, name) != null
                        code != "null" && (layers[click]?.has() ?: layers.values.none { it.has() })
                    }
                val texts: List<PenpotComponentParameter> =
                    clicked
                        .map { it.first }
                        .filter { it.content == PenpotComponentParameter.Content.Text }
                variantActions.getOrPut((path + click).joinToString("/"), ::mutableListOf) +=
                    ClickAction(
                        layers = around.map { it.string("name").orEmpty() } + path.first(),
                        texts =
                            texts.associate { parameter ->
                                val layer: String = parameter.layer.orEmpty()
                                val text: JsonObject? =
                                    find(node, layer)?.takeIf { "text" in it } ?: main(api, layer)
                                val form: PenpotStringForm? = stringRules?.rule(text)?.form
                                parameter.name to (form?.other ?: text?.string("text").orEmpty())
                            },
                        icons =
                            clicked
                                .filter {
                                    it.first.content == PenpotComponentParameter.Content.Icon
                                }
                                .associate { (parameter, code) -> parameter.name to code },
                        link =
                            (layers[click]?.let { clicks(it) } ?: clicks(node, layers.values))
                                .firstOrNull()
                                ?.let { (_, interaction) ->
                                    val screen: String? = interaction.string("screen")
                                    Link(screen?.let(PenpotOverlayKind::screen), text = null)
                                },
                    )
            }
        }

        /**
         * Reports a board whose texts and data are more than a function can take: its code would
         * compile, and fail when the screen opens.
         */
        private fun checkParameters() {
            // Besides the parameters, `modifier` and the ones that Compose adds: the composer, and
            // the bits that say which parameters changed or have a default
            val count: Int = leaves.size + 1
            val slots: Int = count + 1 + (count + 9) / 10 + (count + 30) / 31
            if (slots <= MaxSlots) return
            problem(
                PenpotScreenRule.Unsupported,
                "it has ${leaves.size} texts, data and clicks of its own, and a screen can have $MaxParameters: name the board around the ones that repeat with `[]`, as `rows[]`, so they are the items of one list, or make components of its parts",
            )
        }

        /**
         * Reports the copies of the board with the same name whose clicks do different things: they
         * would call one callback of the screen, which can't tell which one is clicked.
         */
        private fun sharedClicks() {
            for ((key: String, actions: List<ClickAction>) in variantActions) {
                val path: List<String> = key.split("/")
                val name: String = path.first()
                fun differ(values: (ClickAction) -> Map<String, String>): Boolean =
                    actions
                        .flatMap { values(it).entries }
                        .groupBy({ it.key }, { it.value })
                        .any { (_, all) -> all.distinct().size > 1 }
                val isShared: Boolean =
                    differ { it.texts } ||
                        differ { it.icons } ||
                        actions.mapNotNull { it.link }.distinctBy { it.screen }.size > 1
                if (!isShared) continue
                val names: List<String> = namesApart(name, actions)
                boardProblem(
                    PenpotScreenRule.Names,
                    "the clicks of the copies named `$name` do different things, and they are one callback of the screen, `${path.drop(1).joinToString(" › ")}`: ${actions.joinToString("; ")}. Name each copy apart" +
                        if (names.isEmpty()) "" else ", as ${names.joinToString { "`$it`" }}",
                )
            }
        }

        /**
         * A name for each of the copies named [name], whose clicks are [actions], with the names of
         * the layers around it, as `trips head` and `notes head`, or with its text, as `save
         * primary`, or nothing if they don't tell them apart.
         */
        private fun namesApart(name: String, actions: List<ClickAction>): List<String> {
            val paths: List<List<String>> = actions.map { it.layers }
            val depth: Int = paths.minOf { it.size } - 1
            for (level: Int in 1..depth) {
                val around: List<String> = paths.map { it[it.lastIndex - level] }
                if (around.distinct().size == paths.size) return around.map { "$it $name" }
            }
            val texts: List<String> = actions.mapNotNull { it.texts.values.firstOrNull() }
            return if (texts.distinct().size < actions.size) emptyList()
            else texts.map { "${it.lowercase()} $name" }
        }

        /**
         * The name of a copy for its parameters: its layer name, or the name of its component
         * without the group, as `list-row`, while the layer keeps the one of the component.
         */
        private fun copyName(node: JsonObject): String {
            val component: String = node.child("copy")?.string("component").orEmpty()
            val name: String = node.string("name").orEmpty().trim()
            return if (name.isEmpty() || name == component.trim()) component.shortName() else name
        }

        /**
         * A copy of a component written by hand: a parameter of the screen that draws it, as
         * `routeMap: @Composable () -> Unit`, which the design can't give a sample of.
         */
        private fun handWritten(
            node: JsonObject,
            component: String,
            modifier: String?,
            indent: Int,
        ): String {
            val pad: String = "    ".repeat(indent)
            return "$pad${handWrittenCall(node, component, modifier)}\n"
        }

        /** The call of a copy written by hand, as `routeMap()`: see [handWritten]. */
        private fun handWrittenCall(
            node: JsonObject,
            component: String,
            modifier: String?,
            path: List<String> = emptyList(),
        ): String {
            if (node.child("copy")?.string("group") == ImagesGroup) {
                return customImageCall(node, component, modifier, path)
            }
            val name: String = node.string("name").orEmpty()
            lacks +=
                "$label: `$name`, a copy of `$component`, ${PenpotGeneratedScreens.HandWritten}"
            val content: String =
                placeholder(
                    Leaf(
                        path = path,
                        local = name,
                        type = "@Composable () -> Unit",
                        sample = null,
                        doc =
                            "the content of `$name`, a copy of `$component`, which is written by hand.",
                    )
                )
            if (modifier == null) return "$content()"
            imports += "androidx.compose.foundation.layout.Box"
            return "Box(modifier = $modifier) { $content() }"
        }

        /**
         * The call of a copy of an image with a mark of the project in its name, as `qr @qr-code`:
         * its picture is data, so it is a parameter of the screen that draws it. Its sample is the
         * picture of the design, so the samples and the previews of the screen show it.
         */
        private fun customImageCall(
            node: JsonObject,
            component: String,
            modifier: String?,
            path: List<String>,
        ): String {
            val name: String = node.string("name").orEmpty()
            val painter: String = drawing(node, "`$name`") ?: return ""
            sampleImports += "androidx.compose.foundation.Image"
            val content: String =
                placeholder(
                    Leaf(
                        path = path,
                        local = name,
                        type = "@Composable () -> Unit",
                        sample = "{ Image(painter = $painter, contentDescription = null) }",
                        doc = "the picture of `$name`, instead of the one of `$component`.",
                    )
                )
            if (modifier == null) return "$content()"
            imports += "androidx.compose.foundation.layout.Box"
            return "Box(modifier = $modifier, propagateMinConstraints = true) { $content() }"
        }

        /** The icons of the component whose item of a list is drawing, by layer. */
        private inner class ItemIcons(
            val api: PenpotComponentApi,
            val values: Map<String, Map<String, String?>>,
            /** The item that is drawing, which is the layer `""` if it is an icon itself. */
            val item: JsonObject,
        )

        private var itemIcons: ItemIcons? = null

        /**
         * An icon straight in the screen, as `SampleIcon(imageVector = …, tint = …)`, drawn as the
         * components draw theirs: with the color token of its drawing, and the one of its stroke.
         */
        private fun icon(
            node: JsonObject,
            copy: JsonObject,
            parent: Parent,
            indent: Int,
        ): String {
            val name: String = node.string("name").orEmpty()
            val colors: Set<String?> = PenpotScreenDrawings.colors(node)
            val color: String? = colors.singleOrNull()
            if (color == null) {
                val fix: String =
                    if (colors.size > 1)
                        "apply one color token to all of its drawing, as it has one color"
                    else "apply a color token to its drawing"
                problem(
                    PenpotScreenRule.Tokens,
                    "the color of the icon `$name` has no token: $fix",
                )
                return ""
            }
            val strokes: Set<String?> =
                PenpotScreenDrawings.tokens(node, "strokes", PenpotScreenDrawings.StrokeWidthKeys)
            val isScaled: Boolean = isScaled(node)
            // Penpot keeps the width of a stroke at any size, and the code scales the drawing
            if (strokes.size > 1 || isScaled && null in strokes) {
                problem(
                    PenpotScreenRule.Tokens,
                    "the icon `$name` has another size than in its component, and the width of its stroke has no token: apply one border token to its drawing",
                )
                return ""
            }
            val vector: String = drawing(node, "`$name`") ?: return ""
            val tint: String = token(color, "the color of the icon `$name`") ?: return ""
            val stroke: String? =
                strokes.singleOrNull()?.let {
                    token(it, "the stroke of the icon `$name`")
                }
            val spins: Boolean = PenpotMarks.ofCopy(node.strings("marks")).spins
            val arguments: List<String> =
                listOfNotNull("imageVector = $vector", "tint = $tint") +
                    drawingModifier(
                        margins(node) +
                            size(node, parent) +
                            listOfNotNull(clickSpaces[node], if (spins) spin() else null),
                        indent,
                    ) +
                    listOfNotNull(stroke?.let { "stroke = $it" })
            return drawingCall("${theme.removeSuffix("Theme")}Icon", arguments, indent)
        }

        /** Whether a copy of a drawing has another size than its main. */
        private fun isScaled(node: JsonObject): Boolean =
            listOf("width" to "mainWidth", "height" to "mainHeight").any { (own, main) ->
                val size: Double = node.double(own) ?: return@any false
                abs(size - (node.child("copy")?.double(main) ?: size)) > SizeTolerance
            }

        /** An image straight in the screen, cut by the corners of its copy. */
        private fun image(node: JsonObject, parent: Parent, indent: Int): String {
            val painter: String = drawing(node, "`${node.string("name")}`") ?: return ""
            val shape: String? = shape(node)
            if (shape != null) imports += "androidx.compose.ui.draw.clip"
            imports += "androidx.compose.foundation.Image"
            val mask: PenpotMask? = masks[node.child("copy")?.string("component")]
            val marks: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"))
            marks.errors.forEach {
                problem(PenpotScreenRule.Marks, "`${node.string("name")}`: $it")
            }
            val shadow: String? =
                when {
                    marks.glow != null && mask != null -> {
                        problem(
                            PenpotScreenRule.Marks,
                            "`${node.string("name")}` is `${written(PenpotMarks.Glow, marks.glow.value)}`, and its image is a mask, which the theme paints with one color: remove the mark, and apply a shadow token to it",
                        )
                        null
                    }
                    marks.glow != null -> glow(node, marks.glow, painter, shape, crops = false)
                    (node.double("shadows") ?: 0.0) > 0 -> shadow(node, shape)
                    else -> null
                }
            val modifiers: List<String> =
                margins(node) +
                    size(node, parent) +
                    listOfNotNull(clickSpaces[node], shadow, shape?.let { "clip($it)" }) +
                    mask?.let { maskPaint(node, it, shape) }.orEmpty() +
                    listOfNotNull(scaledBorder(node, shape).takeIf { mask == null })
            val arguments: List<String> =
                listOf("painter = $painter", "contentDescription = null") +
                    listOfNotNull(mask?.let { maskColor(node, it) }) +
                    drawingModifier(modifiers, indent)
            return drawingCall("Image", arguments, indent)
        }

        /**
         * The stroke of an image of another size than its main. The one of its drawing is scaled
         * with it, so the corners of the copy, which Penpot does not scale, would cut it.
         */
        private fun scaledBorder(node: JsonObject, shape: String?): String? =
            if (shape == null || (node.double("strokes") ?: 0.0) == 0.0 || !isScaled(node)) null
            else border(node, shape)

        /** The color of the theme for the layers of the [mask] that [node] draws. */
        private fun maskColor(node: JsonObject, mask: PenpotMask): String? {
            val color: String =
                token(mask.color, "the color of `${node.string("name")}`") ?: return null
            imports += "androidx.compose.ui.graphics.ColorFilter"
            return "colorFilter = ColorFilter.tint($color)"
        }

        /** The background and the border of the board of the [mask] that [node] draws. */
        private fun maskPaint(node: JsonObject, mask: PenpotMask, shape: String?): List<String> {
            val name: String = node.string("name").orEmpty()
            val background: String? =
                mask.background
                    ?.let { token(it, "the fill of `$name`") }
                    ?.let { color ->
                        imports += "androidx.compose.foundation.background"
                        "background(color = $color)"
                    }
            // A copy can hide the stroke
            val isBordered: Boolean = (node.double("strokes") ?: 0.0) > 0
            val border: String? =
                mask.border
                    ?.takeIf { isBordered }
                    ?.let { stroke ->
                        val color: String? =
                            stroke.paint.token?.let { token(it, "the stroke of `$name`") }
                        val width: String? =
                            stroke.widthToken?.let { token(it, "the stroke of `$name`") }
                        if (stroke.widthToken == null) {
                            problem(
                                PenpotScreenRule.Tokens,
                                "`$name`: the width of its stroke has no token: apply a border token to it in `${node.child("copy")?.string("component")}`",
                            )
                        }
                        if (color == null || width == null) return@let null
                        imports += "androidx.compose.foundation.border"
                        "border(width = $width, color = $color${shape?.let { ", shape = $it" }.orEmpty()})"
                    }
            return listOfNotNull(background, border)
        }

        private fun drawingModifier(modifiers: List<String>, indent: Int): List<String> =
            if (modifiers.isEmpty()) emptyList()
            else listOf("modifier = Modifier${chain(modifiers, indent + 1)}")

        private fun drawingCall(function: String, arguments: List<String>, indent: Int): String {
            val pad: String = "    ".repeat(indent)
            return "$pad$function(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)\n"
        }

        /** An icon of an item of a list, drawn as its component says. */
        private fun itemIcon(
            node: JsonObject,
            icons: ItemIcons,
            parent: Parent,
            indent: Int,
        ): String {
            val pad: String = "    ".repeat(indent)
            val name: String = node.string("name").orEmpty()
            val values: Map<String, String?> =
                (if (node === icons.item) icons.values[""] else icons.values[name])
                    ?: run {
                        problem(
                            PenpotScreenRule.Unsupported,
                            "`$name` is an icon in an item of `${icons.api.penpotName}`, which doesn't say how it is drawn",
                        )
                        return ""
                    }
            // The design can paint each item, as the stars that a review doesn't have
            val color: String? = PenpotScreenDrawings.colors(node).singleOrNull()
            val tint: String? =
                color?.let { token(it, "the color of the icon `$name`") } ?: values["tint"]
            if (tint == null) {
                problem(
                    PenpotScreenRule.Tokens,
                    "`$name` in an item of `${icons.api.penpotName}` has no color token: apply one",
                )
                return ""
            }
            val vector: String = drawing(node, "`$name`") ?: return ""
            val spins: Boolean = PenpotMarks.ofCopy(node.strings("marks")).spins
            val modifiers: List<String> =
                margins(node) + size(node, parent) + listOfNotNull(if (spins) spin() else null)
            val arguments: List<String> =
                listOfNotNull(
                    "imageVector = $vector",
                    "tint = $tint",
                    modifiers
                        .takeIf { it.isNotEmpty() }
                        ?.let { "modifier = Modifier${chain(it, indent + 1)}" },
                    values["stroke"]?.let { "stroke = $it" },
                )
            if (arguments.any { Regex("""\.dp\b""").containsMatchIn(it) })
                imports += "androidx.compose.ui.unit.dp"
            return "$pad${icons.api.iconFunction}(\n" +
                arguments.joinToString("") { "$pad    $it,\n" } +
                "$pad)\n"
        }

        private fun marks(layer: JsonObject): Set<String> = PenpotScreenReferences.marks(layer)

        /**
         * The call of the composable of a copy: its variant, and its texts and callbacks as
         * parameters of the screen, its icons and images as the ones of the theme, and the copies
         * inside it as calls too.
         */
        private fun call(
            node: JsonObject,
            path: List<String>,
            modifier: String?,
            passed: List<String>,
            indent: Int,
            itemValues: Map<String, PenpotItemArgument> = emptyMap(),
        ): String {
            val copy: JsonObject = node.child("copy")!!
            val component: String = copy.string("component").orEmpty()
            val where: String = "`${path.joinToString(" › ")}`"
            val own: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"), customMarks)
            own.errors.forEach { problem(PenpotScreenRule.Marks, "$where: $it") }
            if (own.glow != null) {
                problem(
                    PenpotScreenRule.Marks,
                    "$where is `${written(PenpotMarks.Glow, own.glow.value)}`, but its component, `$component`, draws its picture: write the mark there, in the name of the picture, or remove it",
                )
            }
            // A slot that the copy around it marks as `@not-focusable`
            val skipped: Boolean = slotNotFocusable
            slotNotFocusable = false
            val modifier: String? =
                if (!skipped) modifier
                else {
                    imports += PenpotKeyboard.FocusPropertiesImport
                    (modifier ?: "Modifier") +
                        chain(listOf(PenpotKeyboard.NotFocusable), indent + 1)
                }
            // A copy marked in its name with a mark of the project is written by hand
            if (own.custom != null) return handWrittenCall(node, component, modifier)
            // A copy of one marked in its main, in a slot of another copy
            if (component in handWritten) {
                return handWrittenCall(node, component, modifier, path.dropLast(1))
            }
            val api: PenpotComponentApi? = apis[component]
            if (api == null) {
                problem(
                    PenpotScreenRule.Copies,
                    "$where is a copy of `$component`, which isn't generated",
                    cause = component.takeIf { it in failed },
                )
                // Only it is a box, and not the copy or the list that it is in
                boxed += problems.lastIndex
                return faultCode(node, emptyList(), indent, modifier ?: "Modifier").trim()
            }
            val unresolved: List<String> = unresolved(node)
            if (unresolved.isNotEmpty()) {
                problem(
                    PenpotScreenRule.Copies,
                    "$where has layers that aren't in `$component` anymore (${unresolved.take(3).joinToString { "`$it`" }}…): update the library in the Penpot file of the screen",
                )
                boxed += problems.lastIndex
                // The hidden ones draw nothing, and the ones made again draw what the copy says
                if (lacksDrawn(node, mainOf(copy))) {
                    return faultCode(node, emptyList(), indent, modifier ?: "Modifier").trim()
                }
            }
            if (api.calendar != null) return calendarCall(node, api, path, modifier, indent)
            val pad: String = "    ".repeat(indent)
            val inherited: PenpotEnter? = slotEnter
            slotEnter = null
            val marks: PenpotCopyBehavior = copyMarks(node, api, where, path, passed, inherited)
            val arguments: MutableList<String> = mutableListOf()
            val values: MutableMap<String, String> = mutableMapOf()
            slotEnter = marks.slotEnter
            // The copies in its slots scroll with it
            val outerScroll: String? = scrollingRow
            val outerParameters: MutableList<Pair<PenpotComponentParameter, String>> =
                drawnParameters
            drawnParameters = mutableListOf()
            if (marks.scrolls) scrollingRow = where
            for (parameter: PenpotComponentParameter in api.parameters) {
                val marked: String? = marks.arguments[parameter.name]
                if (marked != null) {
                    arguments += "${parameter.argument} = $marked"
                    values[parameter.name] = marked
                    continue
                }
                if (parameter.name in passed) {
                    arguments += "${parameter.argument} = ${parameter.name}"
                    values[parameter.name] = parameter.name
                    continue
                }
                // As the component draws its items, as the color of the links of a footer
                val itemValue: PenpotItemArgument? = itemValues[parameter.name]
                if (itemValue != null && parameter.hasDefault) {
                    arguments += "${parameter.argument} = ${itemValue.code}"
                    imports += itemValue.imports
                    continue
                }
                if (parameter.name == ShapeParameter && parameter.hasDefault) {
                    val corners: String? = cornersOverride(node, api)
                    if (corners != null) {
                        arguments += "${parameter.argument} = $corners"
                        continue
                    }
                }
                if (parameter.name == ContainerColorParameter && parameter.hasDefault) {
                    val color: String? = fillOverride(node, api)
                    if (color != null) {
                        arguments += "${parameter.argument} = $color"
                        continue
                    }
                }
                val style: PenpotLayerStyle? =
                    RootParameters.entries
                        .firstOrNull { it.value == parameter.name && it.key in RootStyles }
                        ?.key
                        ?.takeIf { parameter.hasDefault }
                if (style != null) {
                    val main: JsonObject? = mains[component].orEmpty().firstOrNull()
                    if (PenpotLayerStyles.changes(node, main)[style] == true) {
                        style(node, style)?.let { arguments += "${parameter.argument} = $it" }
                        continue
                    }
                }
                slotNotFocusable =
                    parameter.content == PenpotComponentParameter.Content.Slot &&
                        parameter.layer in marks.notFocusableSlots
                argument(node, copy, api, parameter, path, indent + 1)?.let {
                    arguments += "${parameter.argument} = $it"
                    values[parameter.name] = it
                    drawnParameters += parameter to it
                    // A button of the board, which Enter clicks in a field marked to submit
                    if (marks.isButton && parameter.name == ClickCallback && literal == 0) {
                        submitButtons +=
                            SubmitButton(where, it, parameter.isNullable, marks.submits)
                    }
                }
            }
            scrollingRow = outerScroll
            slotEnter = null
            slotNotFocusable = false
            if (literal == 0 && !drawsNotice) {
                val isClickedWhole: Boolean =
                    ownClickable(node, api) != null &&
                        ClickCallback !in api.parameters.map { it.name }
                clickActions(node, api, path, isClickedWhole)
            }
            drawnParameters = outerParameters
            val keys: List<String> = keyModifiers(marks, values, path, where)
            val modifiers: String? =
                when {
                    marks.modifiers.isEmpty() && keys.isEmpty() -> modifier
                    else -> (modifier ?: "Modifier") + chain(marks.modifiers + keys, indent + 1)
                }
            modifiers?.let { arguments += "modifier = $it" }
            return "${api.function}(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)"
        }

        // region calendars

        /** The number of the year that is drawing, which its text shows, as `2026`. */
        private var drawnYear: String? = null

        /** The space over and under the years of the board, which scrolls with them. */
        private var yearPadding: String? = null

        private fun isYears(node: JsonObject): Boolean =
            node.child("copy") == null &&
                node.string("type") == "frame" &&
                PenpotMarks.ofBoard(node.strings("marks")).calendar == PenpotCalendarView.Year

        private fun hasYears(node: JsonObject): Boolean =
            isYears(node) ||
                (node.child("copy") == null && node.objects("children").any(::hasYears))

        /**
         * The [board] of a screen with the years of a calendar, which scroll without an end in the
         * height that the other layers leave, so the screen itself doesn't scroll; null without
         * them. The boards around them fill it, and the paddings and the insets of the system bars
         * and of the [bars] next to them are their [yearPadding], so they scroll under the bars.
         */
        private fun yearScroll(board: JsonObject, bars: String?): JsonObject? {
            if (!hasYears(board)) return null
            val padding: Map<String, MutableList<String>> =
                mapOf("top" to mutableListOf(), "bottom" to mutableListOf())
            val open: MutableSet<String> = mutableSetOf("top", "bottom")
            /** The height of a copy that only leaves the space of a bar, or null. */
            fun space(layer: JsonObject): String? {
                val marks: Set<String> = marks(layer)
                val inset: Boolean? = insets[layer]
                return when {
                    BarInsetMark in marks && inset != null && bars != null ->
                        "$bars.calculate${if (inset) "Top" else "Bottom"}Padding()"
                    StatusBarMark in marks || NavigationBarMark in marks -> {
                        val isTop: Boolean = StatusBarMark in marks
                        val insets: String = if (isTop) "statusBars" else "navigationBars"
                        val side: String = if (isTop) "Top" else "Bottom"
                        imports += "androidx.compose.foundation.layout.WindowInsets"
                        imports += "androidx.compose.foundation.layout.asPaddingValues"
                        imports += "androidx.compose.foundation.layout.$insets"
                        "WindowInsets.$insets.asPaddingValues().calculate${side}Padding()"
                    }
                    else -> null
                }
            }
            /** Takes the [padding] of the sides of [node] next to the years out of it. */
            fun take(node: JsonObject): JsonObject {
                val sides: JsonObject? = node.child("layoutPadding")
                val tokens: JsonObject? = node.child("appliedTokens")
                val taken: Set<String> =
                    listOf("p1" to "top", "p3" to "bottom")
                        .filter { (_, side) -> side in open }
                        .onEach { (key, side) ->
                            spacing(node, key, sides?.double(key), "its $side padding")?.let {
                                padding.getValue(side) += it
                            }
                        }
                        .map { it.first }
                        .toSet()
                return JsonObject(
                    node +
                        listOfNotNull(
                            sides?.let { "layoutPadding" to JsonObject(it - taken) },
                            tokens?.let { "appliedTokens" to JsonObject(it - taken) },
                            "layoutItemVSizing" to JsonPrimitive("fill"),
                        )
                )
            }
            fun fill(node: JsonObject): JsonObject {
                if (isYears(node)) return take(node)
                val children: List<JsonObject> = node.objects("children")
                val index: Int = children.indexOfFirst(::hasYears)
                val removed: MutableSet<JsonObject> =
                    java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
                val filled: JsonObject = fill(children[index])
                if (node.string("layoutFlexDir") == "column") {
                    val gap: String? = gap(node, vertical = true)
                    fun side(name: String, layers: List<JsonObject>) {
                        for (layer: JsonObject in layers.filter { it.flag("absolute") != true }) {
                            val space: String? = if (name in open) space(layer) else null
                            if (space == null) {
                                open -= name
                                return
                            }
                            removed += layer
                            padding.getValue(name) += listOfNotNull(gap, space)
                        }
                    }
                    side("top", children.take(index).reversed())
                    side("bottom", children.drop(index + 1))
                }
                val kept: List<JsonObject> = children.mapIndexedNotNull { position, child ->
                    when {
                        position == index -> filled
                        child in removed -> null
                        else -> child
                    }
                }
                return take(JsonObject(node + ("children" to JsonArray(kept))))
            }
            val result: JsonObject = fill(board)
            val sides: List<String> =
                padding.entries
                    .filter { it.value.isNotEmpty() }
                    .map { (side, values) -> "$side = ${values.joinToString(" + ")}" }
            yearPadding = null
            if (sides.isNotEmpty()) {
                imports += "androidx.compose.foundation.layout.PaddingValues"
                yearPadding = "PaddingValues(${sides.joinToString()})"
            }
            return result
        }

        /** The column of a screen with the years of a calendar: see [yearScroll]. */
        private fun yearsColumnCode(
            board: JsonObject,
            modifier: String,
            style: List<String>,
            bars: String?,
            size: List<String>?,
        ): String =
            frame(
                composable = "Column",
                modifier = modifier,
                modifiers =
                    (size ?: listOf("fillMaxSize()")) +
                        style +
                        padding(board) +
                        listOfNotNull(bars?.let(::barsPadding)),
                arguments = arrangement(board, vertical = true),
                children =
                    if (bars == null) children(board)
                    else board.objects("children").filter { it.flag("absolute") != true },
                parent = Parent.Column,
                indent = 1,
            )

        /** The days that the copy [node] of the calendar [api] draws, in its rows. */
        private fun drawnDays(node: JsonObject, api: PenpotCalendarApi): List<DrawnDay> {
            fun rows(layer: JsonObject): List<List<JsonObject>> {
                if (layer.flag("hidden") == true) return emptyList()
                val days: List<JsonObject> =
                    layer.objects("children").filter {
                        it.child("copy")?.string("component") == api.item.penpotName
                    }
                return if (days.isNotEmpty()) listOf(days)
                else layer.objects("children").flatMap(::rows)
            }
            val number: String? =
                api.itemParameters.firstOrNull { it.name == null }?.parameter?.layer
            return rows(node).flatMap { days ->
                days.mapIndexed { column, day ->
                    val text: JsonObject? =
                        number?.let { find(day, it) }?.takeIf { it.flag("hidden") != true }
                    DrawnDay(day, column, text?.string("text")?.trim()?.toIntOrNull())
                }
            }
        }

        /** The names of the days of the week that a copy draws, from its first column. */
        private fun drawnWeekdays(node: JsonObject, api: PenpotCalendarApi): List<String> {
            if (api.view == PenpotCalendarView.Month) {
                fun row(layer: JsonObject): List<String>? {
                    val children: List<JsonObject> = layer.objects("children")
                    // The weekend may be in a board, as in [PenpotCalendarLayers.weekdayTexts]
                    val texts: List<JsonObject> = children.flatMap { child ->
                        if (child.string("type") == "text") listOf(child)
                        else child.objects("children").filter { it.string("type") == "text" }
                    }
                    val isRow: Boolean =
                        children.size > 1 && texts.size == PenpotCalendarLayers.DaysOfWeek
                    return if (isRow) texts.map { it.string("text").orEmpty() }
                    else children.firstNotNullOfOrNull(::row)
                }
                return row(node).orEmpty()
            }
            val layer: String =
                api.itemParameters
                    .firstOrNull { it.name == PenpotCalendarParameter.Weekday }
                    ?.parameter
                    ?.layer ?: return emptyList()
            return drawnDays(node, api).map { find(it.node, layer)?.string("text").orEmpty() }
        }

        /** `DayOfWeek.MONDAY`, the first day of the week of the sample. */
        private fun firstDayOfWeek(sunday: Boolean): String {
            sampleImports += "kotlinx.datetime.DayOfWeek"
            return "firstDayOfWeek = DayOfWeek.${if (sunday) "SUNDAY" else "MONDAY"}"
        }

        /**
         * The arguments of the days of a calendar, functions of their date whose sample has the
         * values of the design: the ones of [months], each one with its days by number.
         */
        private fun dayArguments(
            api: PenpotCalendarApi,
            path: List<String>,
            months: List<List<Pair<Int, JsonObject>>>,
        ): List<String> {
            val isMonths: Boolean = api.view == PenpotCalendarView.Months
            val date: String = if (isMonths) "month" else "date"
            val dateType: String = if (isMonths) "YearMonth" else "LocalDate"
            val subject: String = if (isMonths) "month.month.ordinal + 1" else "date.day"
            return api.itemParameters.mapNotNull { calendar ->
                val name: String = calendar.name ?: return@mapNotNull null
                if (name == PenpotCalendarParameter.Weekday) return@mapNotNull null
                val parameter: PenpotComponentParameter = calendar.parameter
                literal++
                val values: List<List<Pair<Int, String>>> = months.map { days ->
                    days.mapNotNull { (number, node) ->
                        val copy: JsonObject = node.child("copy")!!
                        (argument(node, copy, api.item, parameter, path + name, indent = 0)
                                ?: parameter.default)
                            ?.let { number to it }
                    }
                }
                literal--
                if (values.any { it.isEmpty() }) return@mapNotNull null
                if (values.flatten().all { it.second == parameter.default }) return@mapNotNull null
                val leaf =
                    Leaf(
                        path = path,
                        local = name,
                        type = calendar.type,
                        sample = PenpotCalendarSamples.function(date, subject, values),
                        imports = parameter.imports + "kotlinx.datetime.$dateType",
                    )
                "$name = ${placeholder(leaf)}"
            }
        }

        /** The arguments of the clicks of the days, with their link if all of them have one. */
        private fun dayClicks(
            api: PenpotCalendarApi,
            path: List<String>,
            days: List<JsonObject>,
        ): List<String> {
            val isMonths: Boolean = api.view == PenpotCalendarView.Months
            val dateType: String = if (isMonths) "YearMonth" else "LocalDate"
            val imports: Set<String> = setOf("kotlinx.datetime.$dateType")
            val click: String = if (isMonths) "onMonthClick" else "onDayClick"
            val enabled: String = if (isMonths) "isMonthEnabled" else "isDayEnabled"
            val clickLeaf = Leaf(path, click, "(($dateType) -> Unit)?", "{}", imports)
            val enabledLeaf = Leaf(path, enabled, "($dateType) -> Boolean", "{ true }", imports)
            val links: List<Link> = days.mapNotNull { link(it, clickLeaf) }.distinctBy { it.screen }
            if (links.size == 1) {
                variantClicks += clickLeaf.key
                variantLinks[clickLeaf.key] = links.single()
            } else if (links.size > 1) {
                warnings +=
                    "$label: the days of `${path.joinToString(" › ")}` link to ${links.joinToString(" and ")}, so a click on one goes nowhere in its sample"
            }
            return listOf(
                "$click = ${placeholder(clickLeaf)}",
                "$enabled = ${placeholder(enabledLeaf)}",
            )
        }

        /**
         * The arguments of the card of a calendar, whose copies are [nodes], one for each month:
         * its texts, which depend on the month, and what the screen gives it, as any component.
         */
        private fun cardArguments(
            nodes: List<JsonObject>,
            api: PenpotComponentApi,
            path: List<String>,
            indent: Int,
            months: List<Month> = emptyList(),
        ): List<String> {
            val node: JsonObject = nodes.first()
            val calendar: PenpotCalendarApi = requireNotNull(api.calendar)
            checkMonthColors(nodes, path, months)
            /** A text of each month, as its title. */
            fun text(parameter: PenpotComponentParameter): String? {
                val texts: List<String?> = nodes.map { copy ->
                    parameter.layer
                        ?.let { find(copy, it) }
                        ?.takeIf { it.flag("hidden") != true }
                        ?.string("text")
                }
                if (texts.all { it == null } && parameter.hasDefault) return null
                val function = "(YearMonth) -> ${parameter.type}"
                val drawn: List<String> = texts.map { it?.let(::literal) ?: "null" }
                return placeholder(
                    Leaf(
                        path = path,
                        local = parameter.name,
                        type = if (parameter.hasDefault) "($function)?" else function,
                        sample =
                            if (drawn.distinct().size == 1) "{ ${drawn.first()} }"
                            else
                                "{ month -> listOf(${drawn.joinToString()})[month.month.ordinal] }",
                        imports = setOf("kotlinx.datetime.YearMonth"),
                    )
                )
            }
            return api.parameters.mapNotNull { parameter ->
                val isStyle: Boolean =
                    parameter.kind == PenpotComponentParameter.Kind.Style && parameter.hasDefault
                val value: String? =
                    when {
                        isStyle && parameter.name == ShapeParameter -> cornersOverride(node, api)
                        isStyle && parameter.name == ContainerColorParameter ->
                            // The one of the month is the default
                            if (monthOf(node) != null) null
                            else
                                fillOverride(node, api)?.let {
                                    if (hasMonthColors(api)) "{ $it }" else it
                                }
                        calendar.view == PenpotCalendarView.Month &&
                            parameter.name in calendar.texts -> text(parameter)
                        else ->
                            argument(node, node.child("copy")!!, api, parameter, path, indent + 1)
                    }
                value?.let { "${parameter.argument} = $it" }
            }
        }

        /** The month whose color is the fill of [node], as `color.month.january.frame`. */
        private fun monthOf(node: JsonObject): Month? =
            node.child("appliedTokens")?.string("fill")?.let(PenpotMonthTokens::month)

        /** The months whose colors are the ones of [layer] and of the layers inside it. */
        private fun monthsOf(layer: JsonObject): List<Month> =
            listOfNotNull(monthOf(layer)) + layer.objects("children").flatMap(::monthsOf)

        private fun hasMonthColors(api: PenpotComponentApi): Boolean =
            mains[api.penpotName].orEmpty().any { monthOf(it) != null }

        /** The copies of a calendar, [nodes], have the colors of the [months] that they draw. */
        private fun checkMonthColors(
            nodes: List<JsonObject>,
            path: List<String>,
            months: List<Month>,
        ) {
            nodes.zip(months).forEach { (node, month) ->
                val wrong: List<Month> = monthsOf(node).filter { it != month }.distinct()
                if (wrong.isNotEmpty()) {
                    fun Month.lower(): String = name.lowercase()
                    problem(
                        PenpotScreenRule.Calendars,
                        "`${path.joinToString(" › ")}` draws the days of ${month.lower()} with the colors of ${wrong.joinToString(" and ") { it.lower() }}: apply the tokens of ${month.lower()}",
                    )
                }
            }
        }

        private fun weekdayArgument(
            path: List<String>,
            weekdays: List<String>,
            sunday: Boolean,
        ): String {
            // `DayOfWeek` starts on a Monday
            val names: List<String> = if (sunday) weekdays.drop(1) + weekdays.take(1) else weekdays
            val leaf =
                Leaf(
                    path = path,
                    local = PenpotCalendarParameter.Weekday,
                    type = "(DayOfWeek) -> String",
                    sample =
                        "{ day -> listOf(${names.joinToString { literal(it) }})[day.ordinal] }",
                    imports = setOf("kotlinx.datetime.DayOfWeek"),
                )
            return "${PenpotCalendarParameter.Weekday} = ${placeholder(leaf)}"
        }

        /** The state of a calendar, of a [type] of the [library], which the app scrolls. */
        private fun stateArgument(
            path: List<String>,
            library: String,
            type: String,
            sample: String,
        ): String {
            sampleImports += "$library.remember$type"
            val leaf =
                Leaf(
                    path = path,
                    local = "state",
                    type = type,
                    sample = "remember$type($sample)",
                    imports = setOf("$library.$type"),
                    saysLayer = true,
                )
            return "state = ${placeholder(leaf)}"
        }

        /** The call of a copy of a component marked with `@calendar`. */
        private fun calendarCall(
            node: JsonObject,
            api: PenpotComponentApi,
            path: List<String>,
            modifier: String?,
            indent: Int,
        ): String {
            val calendar: PenpotCalendarApi = requireNotNull(api.calendar)
            val where: String = "`${path.joinToString(" › ")}`"
            val days: List<DrawnDay> = drawnDays(node, calendar)
            val numbered: List<Pair<Int, JsonObject>> = days.mapNotNull { day ->
                day.number?.let { it to day.node }
            }
            val weekdays: List<String> = drawnWeekdays(node, calendar)
            val sunday: Boolean = PenpotCalendarSamples.startsOnSunday(weekdays)
            val arguments: MutableList<String> = mutableListOf()
            var drawn: YearMonth? = null
            when (calendar.view) {
                PenpotCalendarView.Months -> {
                    val year = "${PenpotCalendarSamples.Years.first}"
                    arguments += "year = ${placeholder(Leaf(path, "year", "Int", year))}"
                    val months: List<Pair<Int, JsonObject>> = days.mapIndexed { index, day ->
                        index + 1 to day.node
                    }
                    arguments += dayArguments(calendar, path, listOf(months))
                }
                PenpotCalendarView.Week -> {
                    val numbers: List<Int?> = days.map { it.number }
                    val first: LocalDate =
                        PenpotCalendarSamples.week(numbers, sunday)
                            ?: run {
                                problem(
                                    PenpotScreenRule.Calendars,
                                    "$where draws the days ${numbers.joinToString { "${it ?: "_"}" }}, which aren't the ones of a week: write 7 days, one after the other",
                                )
                                return "Unit"
                            }
                    fun code(date: LocalDate): String =
                        "LocalDate(${date.year}, ${date.monthValue}, ${date.dayOfMonth})"
                    sampleImports += "kotlinx.datetime.LocalDate"
                    arguments +=
                        stateArgument(
                            path = path,
                            library = "$CalendarLibrary.compose.weekcalendar",
                            type = "WeekCalendarState",
                            sample =
                                "startDate = ${code(first)}, " +
                                    "endDate = ${code(first.plusDays(6))}, " +
                                    "firstVisibleWeekDate = ${code(first)}, " +
                                    firstDayOfWeek(sunday),
                        )
                    if (weekdays.isNotEmpty()) arguments += weekdayArgument(path, weekdays, sunday)
                    arguments += dayArguments(calendar, path, listOf(numbered))
                }
                else -> {
                    val month: YearMonth =
                        PenpotCalendarSamples.month(days, sunday, monthsOf(node).firstOrNull())
                            ?: run {
                                problem(
                                    PenpotScreenRule.Calendars,
                                    "$where draws days that aren't the ones of a month: write them from 1 to its last day, one after the other, from the column of the first one",
                                )
                                return "Unit"
                            }
                    drawn = month
                    sampleImports += "kotlinx.datetime.YearMonth"
                    arguments +=
                        stateArgument(
                            path = path,
                            library = "$CalendarLibrary.compose",
                            type = "CalendarState",
                            sample =
                                "startMonth = YearMonth(${month.year}, ${month.monthValue}), " +
                                    firstDayOfWeek(sunday),
                        )
                    arguments += weekdayArgument(path, weekdays, sunday)
                    arguments += dayArguments(calendar, path, listOf(numbered))
                }
            }
            arguments += dayClicks(calendar, path, days.map { it.node })
            val properties: JsonObject? = node.child("copy")?.child("properties")
            calendar.scaledWidth
                ?.takeIf { api.states?.isScaled { properties?.string(it) } == true }
                ?.let { arguments += "${PenpotCalendarCode.MinMonthWidth} = $it" }
            arguments += cardArguments(listOf(node), api, path, indent, listOfNotNull(drawn?.month))
            modifier?.let { arguments += "modifier = $it" }
            val pad: String = "    ".repeat(indent)
            return "${api.function}(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)"
        }

        /**
         * A board marked as `@calendar: year`: the months of every year, whose copies are in a
         * board that wraps them, or in the marked one. The layers before them are over the months
         * of each year, as its number, and the ones after them under them.
         */
        private fun yearsCode(node: JsonObject, parent: Parent, indent: Int): String {
            val name: String = node.string("name").orEmpty()
            val mark: String = written(PenpotMarks.Calendar, PenpotCalendarView.Year.value)
            val month: String = written(PenpotMarks.Calendar, PenpotCalendarView.Month.value)
            fun wrong(what: String): String {
                problem(PenpotScreenRule.Marks, "`$name` is `$mark`, but $what")
                return ""
            }
            fun JsonObject.isGrid(): Boolean =
                objects("children").any { copy ->
                    apis[copy.child("copy")?.string("component")]?.calendar?.view ==
                        PenpotCalendarView.Month
                }
            val layers: List<JsonObject> = node.objects("children")
            val grid: JsonObject =
                if (node.isGrid()) node
                else
                    layers.singleOrNull { it.child("copy") == null && it.isGrid() }
                        ?: return wrong(
                            "it has no board with the 12 copies of a component marked as `$month`, or several ones: draw them in one that wraps them"
                        )
            if (grid !== node && node.string("layoutFlexDir") != "column") {
                return wrong("it isn't a column: make it one, with the board of the months in it")
            }
            val copies: List<JsonObject> = grid.objects("children")
            val components: List<String?> =
                copies.map { it.child("copy")?.string("component") }.distinct()
            if (copies.size != PenpotCalendarLayers.MonthsOfYear || components.size != 1) {
                return wrong(
                    "`${grid.string("name")}` has ${copies.size} layers: draw the 12 months of a year in it, copies of the same component, and nothing else"
                )
            }
            if (grid.string("layoutFlexDir") != "row" || grid.string("layoutWrapType") != "wrap") {
                return wrong(
                    "`${grid.string("name")}` doesn't wrap its months: make it a row that wraps them, as the app draws fewer in a row with less width"
                )
            }
            val api: PenpotComponentApi = apis.getValue(components.single()!!)
            val calendar: PenpotCalendarApi = requireNotNull(api.calendar)
            val function: String =
                calendar.years
                    ?: return wrong(
                        "`${api.penpotName}` has no minimum width, which says how many months fit in a row: apply a sizing token to it"
                    )
            copies
                .firstOrNull { unresolved(it).isNotEmpty() }
                ?.let { copy ->
                    return wrong(
                        "`${copy.string("name")}` has layers that aren't in `${api.penpotName}` anymore: update the library in the Penpot file of the screen"
                    )
                }
            val path: List<String> = listOf(name)
            val weekdays: List<String> = drawnWeekdays(copies.first(), calendar)
            val sunday: Boolean = PenpotCalendarSamples.startsOnSunday(weekdays)
            val months: List<List<DrawnDay>> = copies.map { drawnDays(it, calendar) }
            val year: Int =
                PenpotCalendarSamples.year(months, sunday)
                    ?: return wrong(
                        "its months aren't the 12 of a year, in order: write in each one the days from 1 to its last one, from the column of the first one"
                    )
            sampleImports += "$CalendarLibrary.core.Year"
            val visible =
                Leaf(
                    path,
                    "isMonthVisible",
                    "(YearMonth) -> Boolean",
                    "{ true }",
                    setOf("kotlinx.datetime.YearMonth"),
                )
            val arguments: MutableList<String> = mutableListOf()
            arguments +=
                stateArgument(
                    path = path,
                    library = "$CalendarLibrary.compose.yearcalendar",
                    type = "YearCalendarState",
                    sample = "startYear = Year($year), ${firstDayOfWeek(sunday)}",
                )
            arguments += weekdayArgument(path, weekdays, sunday)
            arguments +=
                dayArguments(
                    calendar,
                    path,
                    months.map { days ->
                        days.mapNotNull { day -> day.number?.let { it to day.node } }
                    },
                )
            arguments += dayClicks(calendar, path, months.flatten().map { it.node })
            arguments += "isMonthVisible = ${placeholder(visible)}"
            arguments += cardArguments(copies, api, path, indent, Month.entries)
            val rowGap: String? = gap(grid, vertical = true)
            val yearGap: String? = if (grid === node) rowGap else gap(node, vertical = true)
            calendar.scaledWidth
                ?.takeIf { hasScaledCopies(api) }
                ?.let { arguments += "${PenpotCalendarCode.MinMonthWidth} = $it" }
            rowGap?.let { arguments += "rowSpacing = $it" }
            gap(grid, vertical = false)?.let { arguments += "columnSpacing = $it" }
            yearGap?.let { arguments += "yearSpacing = $it" }
            yearPadding?.let { arguments += "scrollPadding = $it" }
            val pad: String = "    ".repeat(indent)
            fun slot(parameter: String, content: List<JsonObject>) {
                if (content.isEmpty()) return
                val code: String = content.joinToString("") { child(it, Parent.Column, indent + 2) }
                val head: String = if (YearNumber in code) "{ year ->" else "{"
                arguments += "$parameter = $head\n$code$pad    }"
            }
            if (grid !== node) {
                val index: Int = layers.indexOf(grid)
                drawnYear = "$year"
                slot("yearHeader", layers.take(index))
                slot("yearFooter", layers.drop(index + 1))
                drawnYear = null
            }
            val modifiers: List<String> =
                margins(node) + size(node, parent) + style(node) + padding(node)
            if (modifiers.isNotEmpty()) {
                arguments += "modifier = Modifier${chain(modifiers, indent + 1)}"
            }
            return "$pad$function(\n" + arguments.joinToString("") { "$pad    $it,\n" } + "$pad)\n"
        }

        // endregion

        // region marks of copies

        /** A button of the board drawing, whose click is [reference], which Enter can click. */
        private inner class SubmitButton(
            val where: String,
            val reference: String,
            val isNullable: Boolean,
            /** It is marked as the button that Enter clicks, with `@enter: submit`. */
            val isMarked: Boolean,
            /** A box with a fault takes its place, so it isn't clicked. */
            val isInBox: Boolean = false,
        ) {
            val click: String =
                when {
                    isInBox -> "Unit"
                    isNullable -> "$reference?.invoke()"
                    else -> "$reference()"
                }

            fun inBox(): SubmitButton =
                SubmitButton(where, reference, isNullable, isMarked, isInBox = true)
        }

        /** The buttons of the board drawing, which Enter can click. */
        private val submitButtons: MutableList<SubmitButton> = mutableListOf()

        /** The fields of the board drawing whose Enter clicks its button. */
        private val submitFields: MutableList<String> = mutableListOf()

        /** The copies of the board drawing that have the focus when it opens. */
        private val startFocus: MutableList<String> = mutableListOf()

        /**
         * The `@enter` of a copy of a password whose own field is a copy in its slot: the field
         * drawn in it takes it.
         */
        private var slotEnter: PenpotEnter? = null

        /** The copy drawn next is the content of a slot that the focus skips. */
        private var slotNotFocusable: Boolean = false

        /** The boards of the screen whose keys move the focus, with its `FocusManager`. */
        private var usesFocusManager: Boolean = false

        /**
         * The modifiers that run what the keys of the `@key` marks in the name of a copy do, as
         * `onKey(Key.DirectionUp) { … }`: they run before the ones of its component, with the
         * [values] of its parameters, as its `value`.
         */
        private fun keyModifiers(
            marks: PenpotCopyBehavior,
            values: Map<String, String>,
            path: List<String>,
            where: String,
        ): List<String> {
            if (marks.keys.isEmpty()) return emptyList()
            val actions: Set<PenpotKeyAction> = marks.keys.map { it.action }.toSet()
            val steps: Boolean =
                PenpotKeyAction.Increment in actions || PenpotKeyAction.Decrement in actions
            val value: String? = values[FieldValueParameter]
            val onValueChange: String? = values[FieldChangeParameter]
            if (steps && (value == null || onValueChange == null)) {
                problem(
                    PenpotScreenRule.Marks,
                    "$where steps its number with its keys, but its component has no `$FieldValueParameter` that it draws: mark a field with a `value` text as `@text-field`",
                )
                return emptyList()
            }
            val dismiss: String? =
                if (PenpotKeyAction.Dismiss !in actions) null
                else placeholder(Leaf(path, PenpotKeyboard.DismissParameter, "() -> Unit", "{}"))
            if (PenpotKeyAction.Submit in actions) submitFields += where
            if (PenpotKeyAction.Next in actions || PenpotKeyAction.Previous in actions) {
                usesFocusManager = true
            }
            val field =
                PenpotKeyboard.Field(
                    value = value.orEmpty(),
                    onValueChange = onValueChange.orEmpty(),
                    minValue = values[PenpotKeyboard.MinValueParameter] ?: PenpotKeyboard.MinValue,
                    maxValue = values[PenpotKeyboard.MaxValueParameter] ?: PenpotKeyboard.MaxValue,
                    submit = SubmitClick,
                    dismiss = "$dismiss()",
                )
            return marks.keys.map { binding ->
                val action: PenpotKeyboard.Code = PenpotKeyboard.action(binding.action, field)
                imports += action.imports
                val shift: String = if (binding.key.shift) ", shift = true" else ""
                "onKey(${binding.key.code}$shift) { ${action.code} }"
            }
        }

        /** The modifier of a copy that turns, as `@spin` says. */
        private fun spin(): String {
            usesSpin = true
            imports += PenpotSpin.SpinImports
            return PenpotSpin.Modifier
        }

        private var usesSpin: Boolean = false

        /**
         * What the marks of a copy say, the ones of its main and the ones in its name over them, as
         * `status @text-field: multiline`: a field whose text wraps, of a component whose text has
         * one line. [inherited] is the `@enter` of the password whose slot it is drawn in. Null
         * with a problem if its component can't do what they say.
         */
        private fun copyMarks(
            node: JsonObject,
            api: PenpotComponentApi,
            where: String,
            path: List<String>,
            passed: List<String>,
            inherited: PenpotEnter?,
        ): PenpotCopyBehavior {
            val main: PenpotMarks = api.marks
            val own: PenpotMarks = PenpotMarks.ofCopy(node.strings("marks"), customMarks)
            val component: String = api.penpotName
            val arguments: MutableMap<String, String> = linkedMapOf()
            val modifiers: MutableList<String> = mutableListOf()
            /** If the component takes [name], so the copy can pass another value. */
            fun takes(name: String, mark: String): Boolean {
                if (name in passed || api.parameters.any { it.name == name && it.hasDefault }) {
                    return true
                }
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `$mark` in its name, but `$component` has no `$name` parameter: mark the component, or remove the mark from the copy",
                )
                return false
            }
            val ownField: PenpotTextField? = own.textField
            val mainField: PenpotTextField? = main.textField
            val field: PenpotTextField? = ownField ?: mainField
            // `@clickable` alone says nothing else of a component that is a button already
            val isSame: Boolean =
                own.clickable == PenpotClickable.Plain && main.clickable == PenpotClickable.Button
            val clickable: PenpotClickable? = own.clickable?.takeUnless { isSame } ?: main.clickable
            val isButton: Boolean = clickable == PenpotClickable.Button
            val enter: PenpotEnter? = own.enter ?: inherited ?: main.enter
            // The text of the field of the copy, as one that wraps or a password
            if (ownField != null && ownField != mainField) {
                val mark: String = written(PenpotMarks.TextField, ownField.value)
                val fixed: Set<PenpotTextField> =
                    setOf(PenpotTextField.Code, PenpotTextField.Password)
                when {
                    mainField == null ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but `$component` isn't a text field: mark the component as `${written(PenpotMarks.TextField, null)}`, or remove the mark from the copy",
                        )
                    mainField in fixed || ownField == PenpotTextField.Code ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but `$component` is `${written(PenpotMarks.TextField, mainField.value)}`, whose field a copy can't change: use a component marked as `$mark`, or remove the mark from the copy",
                        )
                    else -> {
                        val wraps: Boolean = ownField == PenpotTextField.Multiline
                        if (wraps != (mainField == PenpotTextField.Multiline)) {
                            if (takes(SingleLineParameter, mark)) {
                                arguments[SingleLineParameter] = "${!wraps}"
                            }
                        }
                        if (ownField == PenpotTextField.Password) {
                            if (takes(VisualTransformationParameter, mark)) {
                                imports += PasswordTransformationImport
                                arguments[VisualTransformationParameter] =
                                    "PasswordVisualTransformation()"
                            }
                        }
                    }
                }
            }
            // What Enter does: it moves the focus or clicks the button of the board
            if (own.enter != null) {
                val mark: String = written(PenpotMarks.Enter, own.enter.value)
                when {
                    isButton && own.enter != PenpotEnter.Submit ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but it is a button: write `${written(PenpotMarks.Enter, PenpotEnter.Submit.value)}` for the button that Enter clicks, or remove it",
                        )
                    field == null && !isButton ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but `$component` isn't a text field nor a button: Enter is a key of a text field, so remove the mark from the copy",
                        )
                }
            }
            val keyboardChanges: Boolean =
                own.enter != null ||
                    inherited != null ||
                    (ownField != null && ownField != mainField)
            if (field == PenpotTextField.Multiline && enter != null && keyboardChanges) {
                problem(
                    PenpotScreenRule.Marks,
                    "$where has `${written(PenpotMarks.Enter, enter.value)}` and its text has several lines, where Enter writes a new line: remove the mark from the copy",
                )
            }
            var slotEnter: PenpotEnter? = null
            if (field != null && !isButton && field != PenpotTextField.Multiline) {
                val hasKeyboard: Boolean =
                    KeyboardOptionsParameter in passed ||
                        api.parameters.any { it.name == KeyboardOptionsParameter }
                val submits: Boolean = enter == PenpotEnter.Submit
                when {
                    // A password whose field is a copy in its slot gives it its marks
                    !hasKeyboard && mainField == PenpotTextField.Password ->
                        if (keyboardChanges || submits) slotEnter = enter
                    !hasKeyboard && (keyboardChanges || submits) ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `${written(PenpotMarks.Enter, enter?.value)}`, but `$component` has no `$KeyboardOptionsParameter` parameter: mark its field as `${written(PenpotMarks.TextField, null)}`",
                        )
                    else -> {
                        if (keyboardChanges) {
                            val action: String? = PenpotKeyboard.imeAction(field, enter)
                            if (KeyboardOptionsParameter in passed) {
                                if (action != null) {
                                    imports += PenpotKeyboard.ImeActionImport
                                    arguments[KeyboardOptionsParameter] =
                                        "$KeyboardOptionsParameter.copy(imeAction = ImeAction.$action)"
                                }
                            } else {
                                // Only another keyboard than the one of the component
                                val options: PenpotKeyboard.Code =
                                    PenpotKeyboard.options(field, enter)
                                if (options != PenpotKeyboard.options(mainField, main.enter)) {
                                    imports += options.imports
                                    imports += PenpotKeyboard.KeyboardOptionsImport
                                    arguments[KeyboardOptionsParameter] = options.code
                                }
                            }
                        }
                        if (submits) {
                            val actions: PenpotKeyboard.Code =
                                PenpotKeyboard.submit(field, SubmitClick)
                            if (
                                takes(
                                    KeyboardActionsParameter,
                                    written(PenpotMarks.Enter, PenpotEnter.Submit.value),
                                )
                            ) {
                                imports += actions.imports
                                arguments[KeyboardActionsParameter] = actions.code
                                submitFields += where
                            }
                        }
                    }
                }
            }
            // A copy clicked whole, of a component that isn't
            val ownClick: PenpotClickable? = ownClickable(node, api)
            if (ownClick != null && ownClick != main.clickable && !isSame) {
                val mark: String = written(PenpotMarks.Clickable, ownClick.value)
                when {
                    main.clickable != null ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but `$component` is `${written(PenpotMarks.Clickable, main.clickable.value)}`, which a copy can't change: remove the mark from the copy",
                        )
                    // A field with a link isn't written in: it opens the screen where it is
                    mainField != null && own.clickable == null -> {
                        notes.getOrPut(PenpotScreenNotes.FieldLinks, ::linkedSetOf) +=
                            "$label: $where"
                        val click: String = clickOf(node, path)
                        modifiers +=
                            ownClick(api, node.child("copy").orEmpty(), role = "", click = click)
                        modifiers +=
                            "${PenpotClickEffects.over(theme.removeSuffix("Theme"))}(onClick = $click)"
                    }
                    mainField != null ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but `$component` is a text field, which isn't clicked whole: remove the mark from the copy",
                        )
                    ownClick.isSelectable || ownClick.isToggleable ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but a copy can't draw the state of `$component`: mark the component as `$mark`, or the copy as `${written(PenpotMarks.Clickable, PenpotClickable.Button.value)}`",
                        )
                    else -> {
                        val click: String = clickOf(node, path)
                        val role: String =
                            ownClick.role?.let {
                                imports += "androidx.compose.ui.semantics.Role"
                                "role = Role.$it, "
                            } ?: ""
                        modifiers += ownClick(api, node.child("copy").orEmpty(), role, click)
                        if (isButton && literal == 0) {
                            submitButtons +=
                                SubmitButton(
                                    where,
                                    click,
                                    isNullable = false,
                                    isMarked = enter == PenpotEnter.Submit,
                                )
                        }
                    }
                }
            }
            // The most lines of its texts
            for (lines: PenpotLines in own.maxLines) {
                val mark: String = PenpotMarks.linesMark(lines.count, lines.layer)
                val parameter: PenpotComponentParameter? =
                    api.parameters
                        .filter { it.content == PenpotComponentParameter.Content.MaxLines }
                        .let { limits ->
                            if (lines.layer == null) limits.singleOrNull()
                            else limits.firstOrNull { it.layer == lines.layer }
                        }
                if (parameter != null) arguments[parameter.name] = "${lines.count}"
                else
                    problem(
                        PenpotScreenRule.Marks,
                        "$where has `$mark` in its name, but `$component` ${if (lines.layer == null) "has no text, or several ones: name it" else "draws no text `${lines.layer}`: write the name of one of its texts"}, as `${PenpotMarks.linesMark(lines.count, "title")}`, or remove the mark from the copy",
                    )
            }
            // Its field selects its text on focus
            if (own.selectOnFocus && !main.selectOnFocus) {
                val mark: String = written(PenpotMarks.SelectOnFocus, null)
                if (takes(SelectOnFocusParameter, mark)) arguments[SelectOnFocusParameter] = "true"
            }
            // The focus skips the content of its slots
            val notFocusableSlots: MutableSet<String> = mutableSetOf()
            own.notFocusable
                .filter { it !in main.notFocusable }
                .forEach { layer ->
                    val isSlot: Boolean =
                        api.parameters.any {
                            it.content == PenpotComponentParameter.Content.Slot && it.layer == layer
                        }
                    if (isSlot) notFocusableSlots += layer
                    else
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `${written(PenpotMarks.NotFocusable, layer)}` in its name, but `$component` has no copy `$layer` that the screen draws: mark the main of `$component` with it, or remove the mark from the copy",
                        )
                }
            // What its keys do: the ones of its main are in its component
            if (own.keys.isNotEmpty()) {
                val mark: String = written(PenpotMarks.Key, own.keys.first().value)
                val enterKey: PenpotKeyBinding? = own.keys.firstOrNull { it.key == PenpotKey.Enter }
                when {
                    field == null || field == PenpotTextField.Code ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but `$component` isn't a text field: the keys act while a field has the focus, so remove the mark from the copy",
                        )
                    enterKey != null && enter != null ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `${written(PenpotMarks.Key, enterKey.value)}` and `${written(PenpotMarks.Enter, enter.value)}`: keep one",
                        )
                }
            }
            // A key of its main submits the board
            if (api.parameters.any { it.name == PenpotKeyboard.SubmitParameter } && literal == 0) {
                arguments[PenpotKeyboard.SubmitParameter] = "{ $SubmitClick }"
                submitFields += where
            }
            // The copy that has the focus when the board opens
            if ((own.focus ?: main.focus) == PenpotFocus.Start) {
                if (literal > 0) {
                    problem(
                        PenpotScreenRule.Marks,
                        "$where has `${written(PenpotMarks.Focus, PenpotFocus.Start.value)}` in an item of a list, which has many copies: mark a copy out of the list",
                    )
                } else {
                    startFocus += where
                    imports += "androidx.compose.ui.focus.focusRequester"
                    modifiers += "focusRequester($StartFocus)"
                }
            }
            // The copy scrolls in its place, of a component that doesn't scroll itself
            val scrolls: Boolean =
                own.scroll == PenpotScroll.Horizontal && main.scroll != PenpotScroll.Horizontal
            if (scrolls) {
                val mark: String = written(PenpotMarks.Scroll, PenpotScroll.Horizontal.value)
                val outer: String? = scrollingRow
                when {
                    node.string("layoutItemHSizing") == "auto" ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but its width hugs its component, so it always fits: make it fill its parent or give it a sizing token",
                        )
                    outer != null ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name inside $outer, which scrolls horizontally too and gives it no width: scroll only one of them",
                        )
                    else -> modifiers += horizontalScroll()
                }
            }
            // Its text is hidden where its row has no room for it
            val collapsed: String? = own.collapse ?: main.collapse
            if (collapsed != null) {
                val mark: String = written(PenpotMarks.Collapse, collapsed)
                when {
                    path.size > 1 || node in collapseLayers ->
                        modifiers += "${PenpotCollapse.copy(collapsePrefix)}()"
                    own.collapse != null ->
                        problem(
                            PenpotScreenRule.Marks,
                            "$where has `$mark` in its name, but it isn't in a row with other layers, so its text always has room: put it in a row, or remove the mark",
                        )
                }
            }
            // The component of a copy inside another one turns it
            if (own.spins && path.size == 1) modifiers += spin()
            return PenpotCopyBehavior(
                arguments = arguments,
                modifiers = modifiers,
                scrolls = scrolls,
                isButton = main.clickable == PenpotClickable.Button,
                submits = enter == PenpotEnter.Submit,
                slotEnter = slotEnter,
                keys = own.keys,
                notFocusableSlots = notFocusableSlots,
            )
        }

        /**
         * The [code] of the board, with the click of its button where Enter submits a field, and
         * the focus where it starts when the board opens, or a problem if the board doesn't say
         * which button or which copy.
         */
        private fun keys(code: String): String {
            var keyed: String = code
            if (submitFields.isNotEmpty()) {
                val marked: List<SubmitButton> = submitButtons.filter { it.isMarked }
                val button: SubmitButton? =
                    when {
                        marked.size == 1 -> marked.single()
                        marked.isEmpty() && submitButtons.size == 1 -> submitButtons.single()
                        else -> null
                    }
                val submit: String = written(PenpotMarks.Enter, PenpotEnter.Submit.value)
                val fields: String = submitFields.distinct().joinToString(" and ")
                when {
                    button != null -> keyed = keyed.replace(SubmitClick, button.click)
                    submitButtons.isEmpty() ->
                        boardProblem(
                            PenpotScreenRule.Marks,
                            "$fields ${if (submitFields.size > 1) "have" else "has"} `$submit`, but the board has no copy of a `${written(PenpotMarks.Clickable, PenpotClickable.Button.value)}` that Enter clicks: add one, or write `${written(PenpotMarks.Enter, PenpotEnter.Next.value)}`",
                        )
                    else -> {
                        val buttons: List<SubmitButton> = marked.ifEmpty { submitButtons }
                        boardProblem(
                            PenpotScreenRule.Marks,
                            "$fields ${if (submitFields.size > 1) "have" else "has"} `$submit`, and the board has the buttons ${buttons.joinToString(" and ") { it.where }}: write `$submit` in the name of the one that Enter clicks only",
                        )
                    }
                }
            }
            // Without its button, Enter does nothing
            keyed = keyed.replace(SubmitClick, "Unit")
            if (startFocus.size > 1) {
                boardProblem(
                    PenpotScreenRule.Marks,
                    "${startFocus.joinToString(" and ")} have `${written(PenpotMarks.Focus, PenpotFocus.Start.value)}`, and the focus starts in one: keep it in one",
                )
            }
            if (usesFocusManager) {
                imports += PenpotKeyboard.FocusManagerImports
                keyed = PenpotKeyboard.FocusManagerLine + keyed
            }
            if (startFocus.isEmpty()) return keyed
            imports += "androidx.compose.runtime.LaunchedEffect"
            imports += "androidx.compose.runtime.remember"
            imports += "androidx.compose.ui.focus.FocusRequester"
            return "    val $StartFocus: FocusRequester = remember { FocusRequester() }\n" +
                "    // The focus starts in ${startFocus.first()} when the board opens\n" +
                "    LaunchedEffect($StartFocus) { $StartFocus.requestFocus() }\n" +
                keyed
        }

        private fun written(key: String, value: String?): String = PenpotMarks.mark(key, value)

        /** The main of the variant of a [copy], null without it in the library. */
        private fun mainOf(copy: JsonObject): JsonObject? =
            mains[copy.string("component")].orEmpty().firstOrNull {
                it.child("copy")?.child("properties") == copy.child("properties")
            }

        // endregion

        /**
         * The modifier of each item of the [list] of a copy, as `{ index -> when (index) { 0 ->
         * Modifier.weight(1f); else -> Modifier.width(SampleTheme.size.column) } }`, or null if
         * they have the ones of the component: the ones of its [main], for a parameter without
         * them.
         */
        private fun itemModifier(
            list: JsonObject?,
            parameter: PenpotComponentParameter,
            main: JsonObject?,
        ): String? {
            val widths: List<String> = list?.let(PenpotItemSizes::widths).orEmpty()
            val modifiers: List<String> = widths.map { width ->
                when (width) {
                    PenpotItemSizes.Fill -> "Modifier.weight(1f)"
                    PenpotItemSizes.Hug -> "Modifier"
                    // The change of a width without a token is reported: see [overridden]
                    PenpotItemSizes.Fixed -> return null
                    else -> {
                        imports += "androidx.compose.foundation.layout.width"
                        val token: String =
                            token(width, "the width of the items of `${parameter.layer}`")
                                ?: return null
                        "Modifier.width($token)"
                    }
                }
            }
            val usual: String =
                modifiers.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: return null
            if (modifiers.all { it == usual }) {
                // Without it the items keep the widths of the variant, as the ones that it hugs
                if (parameter.isNullable) {
                    val designed: String =
                        main?.let(PenpotItemSizes::widths)?.distinct()?.singleOrNull()?.takeUnless {
                            it == PenpotItemSizes.Fixed
                        } ?: PenpotItemSizes.Hug
                    if (widths.distinct().singleOrNull() == designed) return null
                }
                return "{ $usual }".takeIf { it != parameter.default }
            }
            val branches: List<String> =
                modifiers
                    .withIndex()
                    .filter { it.value != usual }
                    .groupBy({ it.value }, { it.index })
                    .map { (modifier, indexes) -> "${indexes.joinToString()} -> $modifier" }
            return "{ index -> when (index) { ${branches.joinToString("; ")}; else -> $usual } }"
        }

        /**
         * The style that a copy gives to a [layer] of the component of [api], as its color, null if
         * it is the one of the component: one without a token is reported in [overridden].
         */
        private fun layerStyle(
            layer: JsonObject?,
            api: PenpotComponentApi,
            parameter: PenpotComponentParameter,
        ): String? {
            if (layer == null || layer.flag("hidden") == true) return null
            val style: PenpotLayerStyle = parameter.layerStyle ?: return null
            if (style == PenpotLayerStyle.Color && isIcon(layer)) return iconColor(layer, api)
            val main: JsonObject? = mainLayer(api, layer.string("name").orEmpty())
            val isMonth: Boolean = api.calendar?.view == PenpotCalendarView.Month
            if (PenpotLayerStyles.changes(layer, main, isMonth)[style] != true) return null
            return style(layer, style)
        }

        private fun isIcon(layer: JsonObject): Boolean =
            layer.child("copy")?.string("group") == PenpotComponents.DefaultIconsGroup

        /**
         * The color of the drawing of an [icon] that isn't the one of all the variants of its main.
         */
        private fun iconColor(icon: JsonObject, api: PenpotComponentApi): String? {
            val name: String = icon.string("name").orEmpty()
            val own: String = PenpotScreenDrawings.colors(icon).singleOrNull() ?: return null
            val isDesigned: Boolean =
                mains[api.penpotName]
                    .orEmpty()
                    .mapNotNull { find(it, name) }
                    .all { PenpotScreenDrawings.colors(it).singleOrNull() == own }
            return if (isDesigned) null else token(own, "the color of the icon `$name`")
        }

        /** The code of the [style] of a [node], from its tokens. */
        private fun style(node: JsonObject, style: PenpotLayerStyle): String? {
            val tokens: JsonObject = node.child("appliedTokens").orEmpty()
            val what = "the ${style.description} of `${node.string("name").orEmpty()}`"
            fun none(): String = "0.dp".also { imports += "androidx.compose.ui.unit.dp" }
            return when (style) {
                PenpotLayerStyle.Width,
                PenpotLayerStyle.Height ->
                    PenpotLayerStyles.sizeToken(node, style == PenpotLayerStyle.Width)?.let {
                        token(it, what)
                    }
                PenpotLayerStyle.Padding -> paddingValues(node)
                PenpotLayerStyle.Spacing ->
                    tokens.string(PenpotLayerStyles.gapKey(node))?.let { token(it, what) } ?: none()
                PenpotLayerStyle.Shape ->
                    shape(node)
                        ?: "RectangleShape"
                            .also {
                                imports += "androidx.compose.ui.graphics.RectangleShape"
                            }
                PenpotLayerStyle.Color ->
                    if ((node.double("fills") ?: 0.0) == 0.0 && tokens.string("fill") == null) {
                        imports += "androidx.compose.ui.graphics.Color"
                        "Color.Transparent"
                    } else {
                        tokens.string("fill")?.let { token(it, what) }
                    }
                PenpotLayerStyle.Border -> {
                    imports += "androidx.compose.foundation.BorderStroke"
                    if ((node.double("strokes") ?: 0.0) == 0.0) {
                        imports += "androidx.compose.ui.graphics.Color"
                        return "BorderStroke(${none()}, Color.Transparent)"
                    }
                    val width: String =
                        PenpotLayerStyles.strokeWidth(node)?.let { token(it, what) } ?: return null
                    val color: String =
                        tokens.string("strokeColor")?.let { token(it, what) } ?: return null
                    "BorderStroke($width, $color)"
                }
                PenpotLayerStyle.Text ->
                    tokens
                        .string("typography")
                        ?.let { token(it, what) }
                        ?.let { text ->
                            textAlign(node)?.let { "$text.copy(textAlign = $it)" } ?: text
                        }
                PenpotLayerStyle.Glow -> {
                    val shadows: List<PenpotShadow> =
                        node.objects(PenpotPictureGlow.ShadowsKey).map(::PenpotShadow)
                    imports += "androidx.compose.ui.graphics.shadow.Shadow"
                    imports += shadows.flatMap(PenpotPictureGlow::shadowImports)
                    shadows.joinToString(prefix = "listOf(", postfix = ")") {
                        PenpotPictureGlow.shadow(it)
                    }
                }
                PenpotLayerStyle.Stroke -> null
            }
        }

        /**
         * The shape of a copy whose radius tokens aren't the ones of its main, as a cover without
         * rounding where the board around it rounds the corners; null if they are the same.
         */
        private fun cornersOverride(node: JsonObject, api: PenpotComponentApi): String? {
            fun radii(shape: JsonObject): List<String?> = RadiusCorners.map { (key, _) ->
                shape.child("appliedTokens")?.string(key)
            }
            val own: List<String?> = radii(node)
            if (own.all { it == null }) return null
            val variants: List<JsonObject> = mains[api.penpotName].orEmpty()
            if (variants.isEmpty() || variants.any { radii(it) == own }) return null
            return shape(node)
        }

        /**
         * The color of a copy whose fill token isn't the one of its main, as a row with the
         * background color over a surface; null if it is the same, or the copy has no fill token.
         */
        private fun fillOverride(node: JsonObject, api: PenpotComponentApi): String? {
            fun fill(shape: JsonObject): String? = shape.child("appliedTokens")?.string("fill")
            val own: String = fill(node) ?: return null
            val variants: List<JsonObject> = mains[api.penpotName].orEmpty()
            if (variants.isEmpty() || variants.any { fill(it) == own }) return null
            return token(own, "the fill of `${node.string("name").orEmpty()}`")
        }

        /** The layers of a copy, also inside its copies, whose main isn't in the library. */
        private fun unresolved(node: JsonObject): List<String> =
            node.objects("children").flatMap { child ->
                listOfNotNull(child.string("layerName") ?: child.string("name")).filter {
                    child.flag("unresolved") == true
                } + unresolved(child)
            }

        /**
         * If a copy, as [node], shows a layer that its [main] doesn't have any more. One that was
         * made again in the library has the same name, type and board there, and is that one.
         */
        private fun lacksDrawn(node: JsonObject, main: JsonObject?): Boolean =
            node
                .objects("children")
                .filter { it.flag("hidden") != true }
                .any { child ->
                    val again: JsonObject? =
                        main?.objects("children").orEmpty().firstOrNull {
                            it.string("name") == child.string("name") &&
                                it.string("type") == child.string("type")
                        }
                    child.flag("unresolved") == true && again == null ||
                        lacksDrawn(child, child.child("copy")?.let(::mainOf) ?: again)
                }

        /**
         * If a board of the screen, of any width, has copies of the component of [api] drawn
         * smaller, as the months of a phone: all of its boards are one calendar.
         */
        private fun hasScaledCopies(api: PenpotComponentApi): Boolean {
            fun has(node: JsonObject): Boolean {
                val copy: JsonObject? = node.child("copy")
                return (copy?.string("component") == api.penpotName &&
                    api.states?.isScaled { copy.child("properties")?.string(it) } == true) ||
                    node.objects("children").any(::has)
            }
            return root
                .objects("screens")
                .filter { PenpotOverlayKind.screen(it.string("screen").orEmpty()) == name }
                .any { board -> board.child("root")?.let(::has) ?: has(board) }
        }

        /** If the design draws the [copy] of a field with an error. */
        private fun hasError(api: PenpotComponentApi, copy: JsonObject): Boolean =
            api.states?.hasError { copy.child("properties")?.string(it) } == true

        /** If the text of [parameter] is where the [copy], drawn with an error, says it. */
        private fun isErrorText(
            api: PenpotComponentApi,
            copy: JsonObject,
            parameter: PenpotComponentParameter,
        ): Boolean =
            hasError(api, copy) &&
                api.parameters.any {
                    it.content == PenpotComponentParameter.Content.Error &&
                        it.layer == parameter.layer
                }

        private fun argument(
            node: JsonObject,
            copy: JsonObject,
            api: PenpotComponentApi,
            parameter: PenpotComponentParameter,
            path: List<String>,
            indent: Int,
        ): String? {
            val component: String = api.penpotName
            val layer: JsonObject? = parameter.layer?.let { find(node, it) }
            val where: String = "`${path.joinToString(" › ")}`"
            if (
                layer?.string("text") != null &&
                    parameter.content == PenpotComponentParameter.Content.Text &&
                    isHiddenByCopy(node, copy, layer)
            ) {
                notes.getOrPut(PenpotScreenNotes.HiddenTexts, ::linkedSetOf) +=
                    "$label: `${(path + parameter.layer.orEmpty()).joinToString(" › ")}`"
            }
            if (layer != null && isInHiddenBoard(node, layer)) {
                undrawnArgument(parameter)?.let {
                    return it.code
                }
            }
            return when (parameter.content) {
                PenpotComponentParameter.Content.Variant -> {
                    val drawn: String? = copy.child("properties")?.string(parameter.layer!!)
                    // A field with an error, or a smaller calendar, is only drawn so
                    val value: String? = api.states?.of(parameter.layer!!, drawn) ?: drawn
                    val sealed: PenpotComponentSealed? = api.sealed[parameter.layer]
                    if (sealed != null) {
                        return sealedArgument(node, copy, api, sealed, value, path, indent)
                    }
                    val entry: String? = value?.let {
                        api.variants[parameter.layer]?.entries?.get(it)
                    }
                    if (entry == null)
                        problem(
                            PenpotScreenRule.Copies,
                            "$where: the `${parameter.layer}` `$value` isn't a variant of `$component`",
                        )
                    val toggled: Toggled? =
                        toggled(copy, api, path)?.takeIf { it.toggle.property == parameter.layer }
                    if (toggled != null) {
                        val entries: Map<String, String> =
                            api.variants[parameter.layer]?.entries.orEmpty()
                        val on: String = "${parameter.type}.${entries[toggled.toggle.on]}"
                        val off: String = "${parameter.type}.${entries[toggled.toggle.off]}"
                        return "if (${toggled.isOn}) $on else $off"
                    }
                    chosenVariant(node, api, parameter, path, "${parameter.type}.$entry")
                }
                PenpotComponentParameter.Content.Placeholder -> {
                    // A field with a value hides its example, which is drawn once it is empty.
                    // Only spaces are no example: Penpot has no empty texts
                    val example: String? = layer?.string("text")
                    val main: String? = main(api, parameter.layer!!)?.string("text")
                    when {
                        parameter.isNullable && example.isNullOrBlank() ->
                            if (parameter.hasDefault) null else "null"
                        example == null && main == null -> {
                            problem(
                                PenpotScreenRule.Copies,
                                "$where has no text `${parameter.layer}`",
                            )
                            null
                        }
                        else -> {
                            val text: String = (example ?: main).orEmpty()
                            textCode(
                                Leaf(
                                    path,
                                    parameter.name,
                                    parameter.type.removeSuffix("?"),
                                    literal(text),
                                    parameter.imports,
                                ),
                                text,
                                layer.takeIf { example != null } ?: main(api, parameter.layer),
                                component,
                                PenpotTextRole.Placeholder,
                            )
                        }
                    }
                }
                PenpotComponentParameter.Content.Text,
                PenpotComponentParameter.Content.FieldText -> {
                    val text: String? =
                        layer?.string("text") ?: main(api, parameter.layer!!)?.string("text")
                    when {
                        layer == null && parameter.hasDefault -> null
                        // It is the example of the error, which goes in its own parameter
                        parameter.hasDefault && isErrorText(api, copy, parameter) -> null
                        text == null -> {
                            problem(
                                PenpotScreenRule.Copies,
                                "$where has no text `${parameter.layer}`",
                            )
                            null
                        }
                        // The copy hides it, so the screen doesn't draw it
                        layer?.flag("hidden") == true && parameter.isNullable ->
                            if (parameter.hasDefault) null else "null"
                        // A field that hides its value is empty, and draws its placeholder, as one
                        // whose value is only spaces: Penpot has no empty texts
                        parameter.content == PenpotComponentParameter.Content.FieldText &&
                            (layer?.flag("hidden") == true || text.isBlank()) ->
                            placeholder(
                                Leaf(
                                    path,
                                    parameter.name,
                                    parameter.type,
                                    literal(""),
                                    parameter.imports,
                                )
                            )
                        // The variant of the copy hides it too, so nobody sees what it says
                        layer?.flag("hidden") == true &&
                            !variantDraws(api, copy, parameter.layer!!) -> literal("")
                        layer?.flag("hidden") == true ->
                            problem(
                                    PenpotScreenRule.Copies,
                                    "$where hides `${parameter.layer}`, which `$component` always draws: show it",
                                )
                                .let { null }
                        else ->
                            textCode(
                                Leaf(
                                    path,
                                    parameter.name,
                                    parameter.type,
                                    literal(text),
                                    parameter.imports,
                                ),
                                text,
                                layer?.takeIf { "text" in it } ?: main(api, parameter.layer),
                                component,
                                if (parameter.content == PenpotComponentParameter.Content.FieldText)
                                    PenpotTextRole.Field
                                else PenpotTextRole.Text,
                            )
                    }
                }
                PenpotComponentParameter.Content.StyledTexts -> {
                    // The words of the value in the style of the ones with that name
                    val part: String? =
                        PenpotStyledValues.PartDoc.find(parameter.doc)?.groupValues?.get(1)
                    val words: List<String> =
                        layer
                            ?.objects(PenpotStyledValues.Parts)
                            .orEmpty()
                            .filter { it.string("name")?.trim() == part }
                            .mapNotNull { it.string("text")?.trim() }
                            .filter(String::isNotEmpty)
                            .distinct()
                    if (words.isEmpty()) null
                    else
                        placeholder(
                            Leaf(
                                path,
                                parameter.name,
                                parameter.type,
                                words.joinToString(prefix = "listOf(", postfix = ")") {
                                    literal(it)
                                },
                                parameter.imports,
                            )
                        )
                }
                PenpotComponentParameter.Content.Slot -> {
                    val slot: JsonObject? = layer?.takeIf { it.child("copy") != null }
                    when {
                        slot == null && parameter.hasDefault -> null
                        // The variant of the copy doesn't draw it, so it draws nothing
                        slot == null && !variantHas(api, copy, parameter.layer!!) ->
                            parameter.emptyLambda
                        slot == null -> {
                            problem(
                                PenpotScreenRule.Copies,
                                "$where has no copy `${parameter.layer}`",
                            )
                            null
                        }
                        slot.flag("hidden") == true && parameter.isNullable -> "null"
                        else -> {
                            val lambda: List<String> = parameter.lambdaParameters
                            // The colors that only other variants give stay as the slot has them
                            val given: List<String> =
                                lambda -
                                    unspecified(api, copy, parameter.name) -
                                    ownClickOf(slot, node, api)
                            val head: String =
                                if (lambda.isEmpty()) "{"
                                else
                                    lambda.joinToString(prefix = "{ ", postfix = " ->") {
                                        if (it in given) it else "_"
                                    }
                            val pad: String = "    ".repeat(indent)
                            val toggled: Toggled? = toggled(copy, api, path)
                            val other: JsonObject? =
                                toggled?.otherSlot(slot, copy, parameter.layer!!)
                            if (toggled == null || other == null) {
                                val inner: String =
                                    call(slot, path + parameter.layer!!, null, given, indent + 1)
                                "$head\n$pad    $inner\n$pad}"
                            } else {
                                // Its content changes with it, as the box of a checkbox
                                fun drawn(content: JsonObject): String =
                                    call(content, path + parameter.layer!!, null, given, indent + 2)
                                val drawn: String = drawn(slot)
                                val changed: String = drawn(other)
                                val on: String = if (toggled.isDrawnOn) drawn else changed
                                val off: String = if (toggled.isDrawnOn) changed else drawn
                                "$head\n$pad    if (${toggled.isOn}) {\n$pad        $on\n" +
                                    "$pad    } else {\n$pad        $off\n$pad    }\n$pad}"
                            }
                        }
                    }
                }
                PenpotComponentParameter.Content.Icon -> {
                    val icon: JsonObject? =
                        layer?.takeIf { it.child("copy") != null }
                            ?: mainLayer(api, parameter.layer!!)
                    when {
                        layer?.flag("hidden") == true && parameter.isNullable ->
                            if (parameter.hasDefault) null else "null"
                        layer == null && parameter.hasDefault -> null
                        icon == null -> {
                            problem(
                                PenpotScreenRule.Copies,
                                "$where has no icon `${parameter.layer}`",
                            )
                            null
                        }
                        else -> drawing(icon, where)
                    }
                }
                PenpotComponentParameter.Content.Image -> {
                    val image: JsonObject? =
                        layer?.let(::firstCopy)
                            ?: mainLayer(api, parameter.layer!!)?.let(::firstCopy)
                    val photo: JsonObject? = layer?.let(::firstImage)
                    when {
                        layer?.flag("hidden") == true && parameter.isNullable ->
                            if (parameter.hasDefault) null else "null"
                        layer == null && parameter.hasDefault -> null
                        // A photo of the screen, as the logo of a company: data of the screen, with
                        // the one of the design as sample
                        photo != null && layer?.let(::firstCopy) == null ->
                            placeholder(
                                Leaf(
                                    path,
                                    parameter.name,
                                    parameter.type,
                                    sampleImage(photo),
                                    parameter.imports,
                                )
                            )
                        image == null -> {
                            // The design doesn't give it, so it is a parameter of the screen
                            // without sample
                            lacks +=
                                "$label: $where: the image `${parameter.layer}` of `$component`"
                            placeholder(
                                Leaf(path, parameter.name, parameter.type, null, parameter.imports)
                            )
                        }
                        else -> drawing(image, where)
                    }
                }
                PenpotComponentParameter.Content.Cell -> {
                    val cell: JsonObject? = cells(node, parameter.layer!!).firstOrNull()
                    if (cell == null) {
                        problem(
                            PenpotScreenRule.Copies,
                            "$where has no copy of `${parameter.layer}`",
                        )
                        null
                    } else {
                        val lambda: List<String> = parameter.lambdaParameters
                        val pad: String = "    ".repeat(indent)
                        val inner: String =
                            call(cell, path + parameter.name, null, lambda, indent + 1)
                        "{ ${lambda.joinToString()} ->\n$pad    $inner\n$pad}"
                    }
                }
                PenpotComponentParameter.Content.Code -> {
                    // The characters of the filled cells of the design, out of the cursor
                    val cell: String? =
                        api.parameters
                            .firstOrNull { it.content == PenpotComponentParameter.Content.Cell }
                            ?.layer
                    val digits: String? =
                        cell
                            ?.let { cells(node, it) }
                            // The filled cells come first: the active one, with the cursor,
                            // and the empty ones, blank in the design, aren't written
                            ?.map { text(it).orEmpty().trim() }
                            ?.takeWhile { it.isNotEmpty() && it != CursorText }
                            ?.joinToString("")
                    if (digits == null) {
                        lacks +=
                            "$label: $where: `${parameter.name}: ${parameter.type}` of `$component`"
                        placeholder(
                            Leaf(path, parameter.name, parameter.type, null, parameter.imports)
                        )
                    } else
                        placeholder(
                            Leaf(
                                path,
                                parameter.name,
                                parameter.type,
                                literal(digits),
                                parameter.imports,
                            )
                        )
                }
                PenpotComponentParameter.Content.PasswordShown -> {
                    // The design hides a password with bullets
                    val password: String? =
                        texts(node).firstOrNull {
                            it.isNotEmpty() && it.all { c -> c in PasswordBullets }
                        }
                    val shown: String = if (password != null) "false" else "true"
                    if (texts(node).none { it.isNotEmpty() }) {
                        lacks +=
                            "$label: $where: `${parameter.name}: ${parameter.type}` of `$component`"
                        placeholder(
                            Leaf(path, parameter.name, parameter.type, null, parameter.imports)
                        )
                    } else
                        placeholder(
                            Leaf(path, parameter.name, parameter.type, shown, parameter.imports)
                        )
                }
                PenpotComponentParameter.Content.ItemModifier ->
                    itemModifier(
                        list = find(node, parameter.layer!!),
                        parameter = parameter,
                        main = mainOf(copy)?.let { find(it, parameter.layer) },
                    )
                PenpotComponentParameter.Content.LayerStyle -> layerStyle(layer, api, parameter)
                PenpotComponentParameter.Content.Fraction ->
                    // The progress is data of the screen, with the one of the design as sample
                    fraction(node, parameter)?.let {
                        placeholder(
                            Leaf(path, parameter.name, parameter.type, it, parameter.imports)
                        )
                    }
                PenpotComponentParameter.Content.Shown -> {
                    // Drawn unless the copy hides it, as a layer hidden in its main that it shows
                    val shown: String = "${layer != null && layer.flag("hidden") != true}"
                    if (layer == null || shown == parameter.default) null else shown
                }
                PenpotComponentParameter.Content.Scroll -> {
                    // The component starts it as its main draws it, and the copy can show its end
                    val isAtEnd: Boolean = PenpotScrolledRow.isAtEnd(node, parameter)
                    val main: JsonObject? = mainOf(copy)
                    if (main == null || isAtEnd == PenpotScrolledRow.isAtEnd(main, parameter)) null
                    else scrollState(isAtEnd)
                }
                PenpotComponentParameter.Content.List -> {
                    val list: String = parameter.layer!!
                    val type: String = "T" + list.removeSuffix("[]").toPascalName()
                    val isItems: Boolean = parameter.doc.startsWith("the items of")
                    val isItem: Boolean = parameter.doc.startsWith("an item of")
                    val container: JsonObject? = find(node, list)
                    when {
                        parameter.hasDefault -> null
                        // The variant of the copy doesn't draw the list, so it has no items
                        container == null && !variantHas(api, copy, list) ->
                            if (isItems) "emptyList<Unit>()" else "{}"
                        container == null -> {
                            problem(PenpotScreenRule.Copies, "$where has no list `$list`")
                            null
                        }
                        isItems -> {
                            // A list inside the items of another one is a sample of those items,
                            // not a parameter of the screen, so it has no type parameter
                            if (literal == 0) typeParameters += type
                            val pad: String = "    ".repeat(indent)
                            val outerLinks: MutableList<Link> = itemLinks
                            if (literal == 0) itemLinks = mutableListOf()
                            literal++
                            // The caller draws the items that aren't copies, with the icons as the
                            // component says
                            val itemParameter: String? =
                                api.parameters
                                    .firstOrNull {
                                        it.content == PenpotComponentParameter.Content.List &&
                                            it.layer == list &&
                                            it.doc.startsWith("an item of")
                                    }
                                    ?.name
                            // The items that the copy hides aren't drawn, as in the design
                            val items: List<String> =
                                container
                                    .objects("children")
                                    .filter { it.flag("hidden") != true }
                                    .map { item ->
                                        // An icon is drawn as the component says, as the layers
                                        val isIcon: Boolean =
                                            item.child("copy")?.string("group") == IconsGroup
                                        if (item.child("copy") == null || isIcon) {
                                            val previous: ItemIcons? = itemIcons
                                            itemIcons =
                                                ItemIcons(
                                                    api,
                                                    api.itemIcons[itemParameter].orEmpty(),
                                                    item,
                                                )
                                            val code: String =
                                                child(item, Parent.Column, indent + 2)
                                            itemIcons = previous
                                            "{\n$code$pad    }"
                                        } else {
                                            val component: String? =
                                                item.child("copy")?.string("component")
                                            val values: Map<String, PenpotItemArgument> =
                                                api.itemCopies[itemParameter]
                                                    ?.get(component)
                                                    .orEmpty()
                                            "{\n$pad        " +
                                                call(
                                                    item,
                                                    path + list,
                                                    null,
                                                    emptyList(),
                                                    indent + 2,
                                                    values,
                                                ) +
                                                "\n$pad    }"
                                        }
                                    }
                            literal--
                            val sample: String =
                                "listOf<@Composable () -> Unit>(\n" +
                                    items.joinToString("") { "$pad    $it,\n" } +
                                    "$pad)"
                            val leaf = Leaf(path, parameter.name, "List<$type>", sample)
                            if (literal == 0) {
                                variantItemLinks[leaf.key] = itemLinks
                                itemLinks = outerLinks
                                if (itemParameter != null) {
                                    itemsOf[(path + itemParameter).joinToString("/")] = leaf.key
                                }
                            }
                            placeholder(leaf)
                        }
                        isItem -> {
                            if (literal == 0) typeParameters += type
                            placeholder(
                                Leaf(
                                    path,
                                    parameter.name,
                                    "@Composable ($type) -> Unit",
                                    "{ item -> item() }",
                                )
                            )
                        }
                        else -> null
                    }
                }
                PenpotComponentParameter.Content.Callback -> {
                    // The variant of the copy has no `@clickable`: nothing is called, and it needs
                    // no destination, and with a link it is a fault, as the click would do nothing
                    if (parameter.name in RootClicks && isUnclicked(api, copy)) {
                        if (hasLink(node)) {
                            problem(
                                PenpotScreenRule.Navigation,
                                "$where has a link, but its variant of `$component` isn't clicked, as it has no `${PenpotMarks.mark(PenpotMarks.Clickable)}`: remove the link, or add the mark to that variant of the component",
                            )
                        }
                        return undrawnArgument(parameter)?.code
                    }
                    val clickedLayers: Map<String, JsonObject> = clickedLayers(node, api)
                    val isWhole: Boolean = parameter.name == ClickCallback
                    // The screen says that this copy isn't clicked, although its component can be
                    if (parameter.name in RootClicks && isNotClickable(node)) {
                        return undrawnArgument(parameter)?.code
                    }
                    // The copy, or the layer of it with a click of its own, as its `back`
                    val clicked: JsonObject? = if (isWhole) node else clickedLayers[parameter.name]
                    if (clicked != null && !isWhole) {
                        val isHidden: Boolean =
                            clicked.flag("hidden") == true || isInHiddenBoard(node, clicked)
                        if (isHidden) {
                            undrawnArgument(parameter)?.let {
                                return it.code
                            }
                        }
                    }
                    val others: Collection<JsonObject> =
                        if (isWhole) clickedLayers.values else emptyList()
                    val leaf =
                        Leaf(
                            path,
                            parameter.name,
                            parameter.type,
                            "{}",
                            parameter.imports,
                            clicked = clicked?.takeIf { !isWhole }?.string("name"),
                        )
                    // A click links where the prototype of the design says. The one of an item of
                    // a list is of its caller, so it only links in the sample
                    if (isWhole && drawsNotice) {
                        destinationClick(node, parameter)?.let {
                            return it
                        }
                    }
                    val link: Link? =
                        if (clicked == null || literal > 0) null else link(clicked, leaf, others)
                    val isChoice: Boolean = isWhole && api.marks.clickable?.isChoice == true
                    val isTab: Boolean = isWhole && api.marks.clickable == PenpotClickable.Tab
                    val item: Leaf =
                        if (clicked == null || literal == 0) leaf
                        else itemClick(clicked, leaf, others, isChoice, isTab)
                    when {
                        item !== leaf -> placeholder(item)
                        link == null && parameter.hasDefault -> null
                        else -> {
                            if (clicked != null && literal == 0) {
                                variantClicks += leaf.key
                                if (isChoice) choiceClicks += leaf.key
                                link?.let { variantLinks[leaf.key] = it }
                            }
                            placeholder(leaf)
                        }
                    }
                }
                PenpotComponentParameter.Content.Error -> {
                    // Every field of a screen can have an error, which the design gives to some
                    val message: String? =
                        if (!hasError(api, copy)) null
                        else (layer ?: main(api, parameter.layer!!))?.string("text")
                    val leaf =
                        Leaf(
                            path,
                            parameter.name,
                            parameter.type,
                            message?.let(::literal) ?: "null",
                            parameter.imports,
                            doc =
                                "the message of the error of `${path.joinToString(" › ")}`, or " +
                                    "null without one.",
                        )
                    if (message == null) placeholder(leaf)
                    else
                        textCode(
                            leaf,
                            message,
                            layer ?: main(api, parameter.layer!!),
                            component,
                            PenpotTextRole.Error,
                        )
                }
                // Only a copy marked with `@lines` says others than its component
                PenpotComponentParameter.Content.MaxLines -> null
                PenpotComponentParameter.Content.AccessibleName ->
                    accessibleName(node, copy, api, parameter, path)
                PenpotComponentParameter.Content.Other ->
                    if (parameter.hasDefault) null
                    else {
                        // The design doesn't give it, so it is a parameter of the screen without
                        // sample
                        lacks +=
                            "$label: $where: `${parameter.name}: ${parameter.type}` of `$component`"
                        placeholder(
                            Leaf(path, parameter.name, parameter.type, null, parameter.imports)
                        )
                    }
            }
        }

        /**
         * What the copy [node] is for who can't see it, or its clicked layer of the [parameter]: a
         * string of the resources, from what the design says, from the name of the layer or from
         * where its link goes. Null if its words already say it, or if nobody clicks it.
         */
        private fun accessibleName(
            node: JsonObject,
            copy: JsonObject,
            api: PenpotComponentApi,
            parameter: PenpotComponentParameter,
            path: List<String>,
        ): String? {
            val inner: String? = parameter.layer?.takeIf(String::isNotEmpty)
            val clicked: JsonObject =
                (if (inner == null) node else find(node, inner)) ?: return null
            if (clicked.flag("hidden") == true) return null
            val isWhole: Boolean = inner == null
            if (isWhole && (isUnclicked(api, copy) || isNotClickable(node))) return null
            val own: String? =
                if (isWhole) PenpotMarks.ofCopy(node.strings("marks"), customMarks).accessibleName
                else null
            val saysIt: Boolean = PenpotAccessibleNames.sayIt(texts(clicked))
            if (own == null && saysIt) return null
            val name: String = inner ?: placedName(node)
            val words: String? =
                own
                    ?: (if (isWhole) api.marks.accessibleName else api.accessibleNames[name])
                    ?: PenpotAccessibleNames.ofLayer(name, api.penpotName)
                    ?: clicks(clicked).firstNotNullOfOrNull { (_, link) ->
                        PenpotAccessibleNames.ofLink(link.string("action"), link.string("screen"))
                    }
            if (words == null) {
                notes.getOrPut(PenpotScreenNotes.Nameless, ::linkedSetOf) +=
                    "$label: `${(path + listOfNotNull(inner)).joinToString(" › ")}`"
                return null
            }
            if (strings == null) return literal(words)
            val use =
                PenpotStrings.Use(
                    screen = this.name,
                    path = path,
                    layer = inner.orEmpty(),
                    component = api.penpotName,
                    text = words,
                    form = null,
                    key = null,
                    naming =
                        if (PenpotStringKeys.isShared(words)) PenpotStrings.Naming.Shared
                        else PenpotStrings.Naming.Component,
                )
            return strings.code(use, arguments = emptyList())
        }

        /** A checkbox or a switch of the screen, whose [toggle] is a parameter, [isOn]. */
        private inner class Toggled(
            val toggle: PenpotComponentToggle,
            val isOn: String,
            /** The design draws it on. */
            val isDrawnOn: Boolean,
            private val other: JsonObject,
        ) {
            /**
             * The [slot] of the [copy] in the other variant, null if both draw the same or if the
             * copy has something else there.
             */
            fun otherSlot(slot: JsonObject, copy: JsonObject, name: String): JsonObject? {
                fun drawing(node: JsonObject?): Pair<String?, JsonObject?>? =
                    node?.child("copy")?.let { it.string("component") to it.child("properties") }
                val main: JsonObject? = mainOf(copy)?.let { find(it, name) }
                val changed: JsonObject = find(other, name) ?: return null
                if (drawing(main) != drawing(slot) || drawing(changed) == drawing(slot)) return null
                return changed.takeIf { drawing(it) != null }
            }
        }

        /**
         * The state of a [copy] of a checkbox or a switch, which the caller of the screen changes
         * with its callback, with the one of the design as sample. The items of a list are of their
         * caller, and a variant that isn't clicked or without the other one doesn't change.
         */
        private fun toggled(
            copy: JsonObject,
            api: PenpotComponentApi,
            path: List<String>,
        ): Toggled? {
            val toggle: PenpotComponentToggle = api.toggle ?: return null
            if (literal > 0 || isUnclicked(api, copy)) return null
            val properties: JsonObject = copy.child("properties").orEmpty()
            val drawn: String? = properties.string(toggle.property)
            val isDrawnOn: Boolean = drawn == toggle.on
            if (!isDrawnOn && drawn != toggle.off) return null
            val changed: String = if (isDrawnOn) toggle.off else toggle.on
            val other: JsonObject =
                mains[api.penpotName].orEmpty().firstOrNull { main ->
                    val values: JsonObject = main.child("copy")?.child("properties").orEmpty()
                    values.string(toggle.property) == changed &&
                        values - toggle.property == properties - toggle.property
                } ?: return null
            val leaf =
                Leaf(
                    path,
                    CheckedParameter,
                    "Boolean",
                    "$isDrawnOn",
                    doc = "if `${path.joinToString(" › ")}` is on.",
                )
            return Toggled(toggle, placeholder(leaf), isDrawnOn, other)
        }

        /** The [code] of an argument, or null if the default of its parameter is enough. */
        private inner class Undrawn(val code: String?)

        /** If a board of the copy [node] around its [layer] is hidden, so it isn't drawn. */
        private fun isInHiddenBoard(node: JsonObject, layer: JsonObject): Boolean {
            fun visit(board: JsonObject, isHidden: Boolean): Boolean? {
                for (child: JsonObject in board.objects("children")) {
                    if (child === layer) return isHidden
                    visit(child, isHidden || child.flag("hidden") == true)?.let {
                        return it
                    }
                }
                return null
            }
            return visit(node, isHidden = false) == true
        }

        /**
         * If a copy, [node], hides its [layer], or a board around it, and its component shows it.
         */
        private fun isHiddenByCopy(node: JsonObject, copy: JsonObject, layer: JsonObject): Boolean {
            fun isHidden(root: JsonObject, layer: JsonObject): Boolean =
                layer.flag("hidden") == true || isInHiddenBoard(root, layer)
            if (!isHidden(node, layer)) return false
            val variants: List<JsonObject> = mains[copy.string("component")].orEmpty()
            val main: JsonObject =
                variants.firstOrNull {
                    it.child("copy")?.child("properties") == copy.child("properties")
                } ?: return true
            val shown: JsonObject = find(main, layer.string("name").orEmpty()) ?: return true
            return !isHidden(main, shown)
        }

        /**
         * What a copy gives to a [parameter] of a layer that it doesn't draw: nothing, so the
         * screen has no parameter for a text that nobody sees. Null if it has to be the one of the
         * design.
         */
        private fun undrawnArgument(parameter: PenpotComponentParameter): Undrawn? =
            when (parameter.content) {
                PenpotComponentParameter.Content.Text,
                PenpotComponentParameter.Content.Placeholder,
                PenpotComponentParameter.Content.Slot,
                PenpotComponentParameter.Content.Icon,
                PenpotComponentParameter.Content.Image,
                PenpotComponentParameter.Content.Callback ->
                    when {
                        parameter.hasDefault -> Undrawn(null)
                        parameter.isNullable -> Undrawn("null")
                        parameter.type == "String" -> Undrawn("\"\"")
                        parameter.content == PenpotComponentParameter.Content.Slot ->
                            Undrawn(parameter.emptyLambda)
                        parameter.type == "() -> Unit" -> Undrawn("{}")
                        else -> null
                    }
                else -> null
            }

        /**
         * The variant [drawn] in the design, which the app can change if it also chooses the text
         * of the copy among several ones: a status with other words has its own color.
         */
        private fun chosenVariant(
            node: JsonObject,
            api: PenpotComponentApi,
            parameter: PenpotComponentParameter,
            path: List<String>,
            drawn: String,
        ): String {
            // The `state` of a button is what is done with it, whatever its text says
            if (parameter.layer == "state") return drawn
            if (literal > 0 || drawsNotice || path.isEmpty() || !choosesText(node, api))
                return drawn
            fun leaf(local: String): Leaf =
                Leaf(
                    path = path,
                    local = local,
                    type = "${parameter.type}?",
                    sample = "null",
                    imports = parameter.imports,
                    doc =
                        "the `${parameter.layer}` of ${path.joinToString(" › ") { "`$it`" }}, which goes with its text, or null for the one of the design.",
                    isOptional = true,
                )
            val named: Leaf = leaf(parameter.name)
            // The board of the other width can draw it with another enum, as the one of its size
            val isTaken: Boolean = leaves[named.key]?.let { it.type != named.type } == true
            val ownName: String = parameter.type.removePrefix(api.function).toCamelName()
            return "${placeholder(if (isTaken) leaf(ownName) else named)} ?: $drawn"
        }

        /** If the app chooses a text of the [copy] of [api] among several strings. */
        private fun choosesText(copy: JsonObject, api: PenpotComponentApi): Boolean =
            hasChosenText(copy) || mains[api.penpotName].orEmpty().any(::hasChosenText)

        /** The copies inside it have their own variants. */
        private fun hasChosenText(layer: JsonObject): Boolean =
            layer.objects("children").any { child ->
                if (child.string("type") == "text") stringRules?.rule(child)?.isChosen == true
                else child.child("copy") == null && hasChosenText(child)
            }

        /**
         * The class of the value of a sealed variant property of a copy, as
         * `CalendarDayPurpose.Status(state = CalendarDayState.Variance)`, with the arguments of
         * what it holds, as the ones of the composable.
         */
        private fun sealedArgument(
            node: JsonObject,
            copy: JsonObject,
            api: PenpotComponentApi,
            sealed: PenpotComponentSealed,
            value: String?,
            path: List<String>,
            indent: Int,
        ): String? {
            val sealedValue: PenpotComponentSealedValue? = value?.let { sealed.values[it] }
            if (sealedValue == null) {
                val where: String = "`${path.joinToString(" › ")}`"
                problem(
                    PenpotScreenRule.Copies,
                    "$where: `$value` isn't a value of `${sealed.type}` of `${api.penpotName}`",
                )
                return null
            }
            if (sealedValue.isObject) return sealedValue.type
            val inside: PenpotComponentApi =
                api.copy(
                    parameters = sealedValue.parameters,
                    variants = api.variants + sealedValue.variants,
                )
            val pad: String = "    ".repeat(indent)
            val arguments: List<String> =
                sealedValue.parameters.mapNotNull { parameter ->
                    argument(node, copy, inside, parameter, path, indent + 1)?.let {
                        drawnParameters += parameter to it
                        "${parameter.argument} = $it"
                    }
                }
            return "${sealedValue.type}(\n" +
                arguments.joinToString("") { "$pad    $it,\n" } +
                "$pad)"
        }

        /** The icon or image of the theme that a copy of an icon or an image is. */
        private fun drawing(copyNode: JsonObject, where: String): String? {
            val copy: JsonObject = copyNode.child("copy") ?: return null
            val component: String = copy.string("component").orEmpty()
            val properties: JsonObject = copy.child("properties").orEmpty()
            return when (copy.string("group")) {
                IconsGroup -> {
                    val name: String = properties.string(IconName) ?: component.shortName()
                    "$theme.icon.${name.toDrawingName()}"
                }
                ImagesGroup -> {
                    val values: List<String> =
                        properties.entries.map { (property, value) ->
                            val text: String = (value as JsonPrimitive).content
                            val isName: Boolean = text.firstOrNull()?.isLetter() == true
                            (if (isName) text else "$property $text").toDrawingName()
                        }
                    (listOf("$theme.image", component.shortName().toDrawingName()) + values)
                        .joinToString(".")
                }
                else -> {
                    problem(
                        PenpotScreenRule.Copies,
                        "$where: `$component` isn't an icon nor an image",
                    )
                    null
                }
            }
        }

        /** The copies of [component] in a copy, as the cells of a code. */
        private fun cells(node: JsonObject, component: String): List<JsonObject> =
            node.objects("children").flatMap { child ->
                if (child.child("copy")?.string("component") == component) listOf(child)
                else if (child.child("copy") == null) cells(child, component) else emptyList()
            }

        /**
         * The fraction of a progress track of a copy that its fill fills in the design, as `400f /
         * 400f`, from their sizes along the flow of the track, as the component measures it. Null
         * for the default of the component if the copy doesn't have them.
         */
        private fun fraction(node: JsonObject, parameter: PenpotComponentParameter): String? {
            val track: JsonObject = parameter.layer?.let { find(node, it) } ?: node
            val fillName: String = FillName.find(parameter.doc)?.groupValues?.get(1) ?: return null
            val fill: JsonObject = find(track, fillName) ?: return null
            // As the component: along the flow of the track, or its width without a flow
            val hasFlow: Boolean = track.string("layout") == "flex"
            val horizontal: Boolean = !hasFlow || track.string("layoutFlexDir") == "row"
            val padding: JsonObject? = track.child("layoutPadding")?.takeIf { hasFlow }
            val (size: String, start: String, end: String) =
                if (horizontal) Triple("width", "p4", "p2") else Triple("height", "p1", "p3")
            val filled: Double = fill.double(size) ?: return null
            val available: Double =
                (track.double(size) ?: return null) -
                    (padding?.double(start) ?: 0.0) -
                    (padding?.double(end) ?: 0.0)
            if (available <= 0.0) return null
            return "${filled.format()}f / ${available.format()}f"
        }

        /** The first layer of [node], or itself, with the fill of a photo. */
        private fun firstImage(node: JsonObject): JsonObject? =
            if (node.child("image") != null) node
            else node.objects("children").firstNotNullOfOrNull(::firstImage)

        /** The first text that is seen of a layer, or of its layers. */
        private fun text(node: JsonObject): String? =
            if (node.flag("hidden") == true) null
            else node.string("text") ?: node.objects("children").firstNotNullOfOrNull(::text)

        /** The texts of a layer and of its layers, out of the hidden ones. */
        private fun texts(node: JsonObject): List<String> =
            if (node.flag("hidden") == true) emptyList()
            else listOfNotNull(node.string("text")) + node.objects("children").flatMap(::texts)

        /** The sample of a photo of the design, the image of the screens file with its id. */
        private fun sampleImage(node: JsonObject): String? {
            val image: JsonObject = node.child("image") ?: return null
            val id: String = image.string("id").orEmpty()
            if (images.child(id)?.string("data") == null) {
                lacks +=
                    "$label: the photo `${image.string("name")}` of `${node.string("name")}` isn't in the design"
                return null
            }
            usedImages += id
            return "PenpotScreenImages.${imageName(id)}"
        }

        private fun firstCopy(node: JsonObject): JsonObject? =
            if (node.child("copy") != null) node
            else node.objects("children").firstNotNullOfOrNull(::firstCopy)

        /**
         * If the main of the variant of a [copy] of the component of [api] has the layer [name],
         * true if the variant isn't known.
         */
        private fun variantHas(api: PenpotComponentApi, copy: JsonObject, name: String): Boolean {
            val properties: JsonObject = copy.child("properties").orEmpty()
            val main: JsonObject =
                mains[api.penpotName].orEmpty().firstOrNull {
                    it.child("copy")?.child("properties").orEmpty() == properties
                } ?: return true
            return find(main, name) != null
        }

        /** As [variantHas], but false too for a layer that the main of the variant hides. */
        private fun variantDraws(api: PenpotComponentApi, copy: JsonObject, name: String): Boolean {
            val properties: JsonObject = copy.child("properties").orEmpty()
            val main: JsonObject =
                mains[api.penpotName].orEmpty().firstOrNull {
                    it.child("copy")?.child("properties").orEmpty() == properties
                } ?: return true
            return find(main, name)?.let { it.flag("hidden") != true } ?: false
        }

        /** The colors that the variant of [copy] doesn't give its [slot], as others do. */
        private fun unspecified(
            api: PenpotComponentApi,
            copy: JsonObject,
            slot: String,
        ): Set<String> {
            val properties: JsonObject = copy.child("properties").orEmpty()
            return api.unspecified.entries
                .firstOrNull { (variant) ->
                    variant.keys == properties.keys &&
                        variant.all { (name, value) -> properties.string(name) == value }
                }
                ?.value
                ?.get(slot)
                .orEmpty()
        }

        /** The layer [name] in a variant of the component of [api] that has it. */
        private fun mainLayer(api: PenpotComponentApi, name: String): JsonObject? =
            mains[api.penpotName].orEmpty().firstNotNullOfOrNull { find(it, name) }

        private fun main(api: PenpotComponentApi, name: String): JsonObject? = mainLayer(api, name)

        // endregion
    }

    /**
     * The layer [name] in a copy, out of the copies inside it, or else inside them: the component
     * draws the layers of a copy inside it that isn't a slot as its own, as the icon of the box of
     * a checkbox, so they are its parameters too.
     */
    private fun find(node: JsonObject, name: String): JsonObject? {
        // A layer with the name of others, with the one of its board, as `header › title`
        val board: String = name.substringBeforeLast(PathSeparator, missingDelimiterValue = "")
        if (board.isNotEmpty()) {
            val layer: String = name.substringAfterLast(PathSeparator)
            return find(node, board)?.let { inside ->
                // Its own layer before the one with that name of a board inside it
                inside.objects("children").firstOrNull { it.string("name") == layer }
                    ?: find(inside, layer)
            }
        }
        return find(node, name, intoCopies = false) ?: find(node, name, intoCopies = true)
    }

    private fun find(node: JsonObject, name: String, intoCopies: Boolean): JsonObject? {
        for (child: JsonObject in node.objects("children")) {
            if (child.string("name") == name) return child
            if (intoCopies || child.child("copy") == null)
                find(child, name, intoCopies)?.let {
                    return it
                }
        }
        return null
    }

    // endregion

    /** Between the name of a board and the one of a layer inside it: see [find]. */
    private val PathSeparator: String = " › "

    /** Where a layer is in its board, which says nothing of the layer. */
    private val PlaceKeys: Set<String> =
        setOf("absolute", "offsets", "layoutItemMargin", "layoutItemAlignSelf")

    /** The styles of a copy in a board that its component takes as parameters. */
    private val RootParameters: Map<PenpotLayerStyle, String> =
        mapOf(
            PenpotLayerStyle.Color to ContainerColorParameter,
            PenpotLayerStyle.Shape to ShapeParameter,
            PenpotLayerStyle.Border to "border",
            PenpotLayerStyle.Padding to "contentPadding",
            PenpotLayerStyle.Spacing to "spacing",
        )

    /** The ones that a copy only passes if Penpot says that it changes them. */
    private val RootStyles: Set<PenpotLayerStyle> =
        setOf(PenpotLayerStyle.Border, PenpotLayerStyle.Padding, PenpotLayerStyle.Spacing)

    /** A token of the theme, as `SampleTheme.space.xs` for `space.xs`, if it exists. */
    private fun Screen.token(name: String, what: String): String? {
        if (name !in tokenNames) {
            problem(
                PenpotScreenRule.Tokens,
                "$what has the token `$name`, which isn't in the design system",
            )
            return null
        }
        return "$theme.${PenpotTokenFolder.path(name)}"
    }

    private fun samplesFile(samples: List<Sample>, hasGlow: Boolean): String = buildString {
        append("// Generated from the Penpot screens. Do not edit it.\n\n")
        append("package $packageName\n\n")
        val imports: MutableSet<String> = sortedSetOf()
        imports += "androidx.compose.runtime.Composable"
        imports += "androidx.compose.ui.Modifier"
        imports += "androidx.navigation.NavGraphBuilder"
        imports += "androidx.navigation.NavHostController"
        imports += "androidx.navigation.compose.NavHost"
        imports += "androidx.navigation.compose.rememberNavController"
        if (usedImages.isNotEmpty()) {
            imports += "androidx.compose.ui.graphics.painter.BitmapPainter"
            imports += "androidx.compose.ui.graphics.painter.Painter"
            imports += "kotlin.io.encoding.Base64"
            imports += "org.jetbrains.compose.resources.decodeToImageBitmap"
        }
        imports += ReferenceImports
        val hasActions: Boolean = samples.any { it.actions != null }
        if (hasActions) {
            imports += "androidx.compose.runtime.MutableState"
            imports += "androidx.compose.runtime.State"
            imports += "androidx.compose.runtime.mutableStateOf"
            imports += "androidx.compose.runtime.remember"
            imports += "androidx.compose.runtime.rememberCoroutineScope"
            imports += "androidx.compose.runtime.rememberUpdatedState"
            imports += "kotlinx.coroutines.CoroutineScope"
            imports += "kotlinx.coroutines.CoroutineStart"
            imports += "kotlinx.coroutines.launch"
        }
        val hasOverlays: Boolean = samples.any { it.isOverlay }
        val hasPanels: Boolean = samples.any { PenpotOverlayKind.Panel in it.kinds.values }
        if (hasOverlays) imports += "androidx.compose.runtime.remember"
        imports.forEach { append("import $it\n") }
        append("\n")
        append(
            "/** A generated screen with the texts of the design and callbacks that do nothing. */\n"
        )
        append("internal class PenpotScreenSample(\n")
        append("    /** The widths of the boards that it draws, as `narrow` and `wide`. */\n")
        append("    val widths: List<String>,\n")
        append(
            if (underConstruction.isEmpty())
                "    /** The boards of [widths], as the images of their references. */\n"
            else
                "    /**\n     * The boards of [widths], as the images of their references. The ones under construction\n" +
                    "     * aren't here, as their images have what their screens don't draw yet.\n     */\n"
        )
        append("    val boards: Map<String, PenpotScreenBoard>,\n")
        append("    val content: @Composable (Modifier) -> Unit,\n")
        append(")\n\n")
        append(penpotScreenBoardCode(theme, hasPanels, hasGlow))
        append("/** The samples of the screens, by the name of their composable. */\n")
        append("internal val penpotScreenSamples: Map<String, PenpotScreenSample> =\n")
        append("    mapOf(\n")
        samples.forEach { sample ->
            append("        \"${sample.function}\" to ${sample.variable}Sample,\n")
        }
        append("    )\n")
        append(
            "\n/** The routes of the screens with a sample, the names of their composables. */\n"
        )
        append("internal object PenpotScreenRoutes {\n")
        samples.forEach { sample ->
            append("    const val ${sample.function}: String = \"${sample.function}\"\n")
        }
        append("}\n\n")
        append(
            "/**\n * The routes of the overlays, which open over another screen, so a navigation doesn't\n" +
                " * start with them.\n */\n"
        )
        append("internal val penpotScreenOverlays: Set<String> =\n")
        append(
            "    setOf(${samples.filter { it.isOverlay }.joinToString { "PenpotScreenRoutes.${it.function}" }})\n\n"
        )
        append(
            "/**\n * A link of the prototype of the design: a click on the layer with [text] of the screen\n" +
                " * [from] goes to the screen [to], or back to the previous one if it is null. Only the boards\n" +
                " * of its [widths] have it, as `narrow`: a sheet without a dialog opens from narrow screens.\n */\n"
        )
        append(
            "internal class PenpotScreenLink(\n    val from: String,\n    val text: String?,\n    val to: String?,\n    val widths: Set<String>,\n)\n\n"
        )
        append("/** The links of the prototype of the design between the samples. */\n")
        append("internal val penpotScreenLinks: List<PenpotScreenLink> =\n")
        append("    listOf<List<PenpotScreenLink>>(\n")
        samples.filter { it.hasLinks }.forEach { append("        ${it.variable}Links,\n") }
        append("    )\n        .flatten()\n\n")
        if (hasActions) {
            append(
                "/** The actions of the links of the screens, for [PenpotScreensNavigation]. */\n"
            )
            append("internal class PenpotScreensActions {\n")
            samples
                .filter { it.actions != null }
                .forEach {
                    append(
                        "\n    /** The actions of the links of [${it.function}]. */\n" +
                            "    var ${it.variable}: ${it.function}Actions = ${it.function}Actions()\n"
                    )
                }
            append("}\n\n")
        }
        append(
            "/**\n * The samples of the screens linked as the prototype of the design: a click goes to the screen\n" +
                " * that the design links, or back, and the other ones do nothing. A click that goes somewhere\n" +
                " * runs its action of the `Actions` of its screen first, and stays if it returns false.\n *\n" +
                " * @param startScreen the route of the first screen, one of [PenpotScreenRoutes].\n"
        )
        if (hasActions) append(" * @param actions the actions of the links of the screens.\n")
        append(
            " * @param screens the screens of the app, as `penpotScreen(PenpotScreenRoutes.HomeScreen) { … }`,\n" +
                " *   each one in the place of the sample of its route.\n"
        )
        append(" */\n")
        append("@Composable\n")
        append("internal fun PenpotScreensNavigation(\n")
        append("    startScreen: String,\n")
        append("    modifier: Modifier = Modifier,\n")
        append("    navController: NavHostController = rememberNavController(),\n")
        if (hasActions) {
            append("    actions: PenpotScreensActions = remember { PenpotScreensActions() },\n")
        }
        append("    screens: NavGraphBuilder.(NavHostController) -> Unit = {},\n")
        append(") {\n")
        if (hasOverlays) {
            append(
                "    val overlays: PenpotScreenOverlayNavigator =\n" +
                    "        remember(navController) { navController.penpotScreenOverlays() }\n"
            )
        }
        append(
            "    NavHost(\n        navController = navController,\n" +
                "        startDestination = startScreen,\n        modifier = modifier,\n" +
                "        enterTransition = { PenpotScreenMotion.enter },\n" +
                "        exitTransition = { PenpotScreenMotion.exit },\n" +
                "        popEnterTransition = { PenpotScreenMotion.popEnter },\n" +
                "        popExitTransition = { PenpotScreenMotion.popExit },\n    ) {\n"
        )
        samples.forEach { sample ->
            val arguments: String =
                if (sample.actions == null) "navController"
                else "navController, actions.${sample.variable}"
            append("        ${sample.variable}($arguments)\n")
        }
        // The last destination of a route is the one that the graph keeps
        append("        screens(navController)\n")
        append("    }\n")
        if (hasOverlays) append("    PenpotScreenOverlays(overlays)\n")
        append("}\n")
        if (hasActions) append(PenpotLinkFunction)
        if (usedImages.isNotEmpty()) {
            append(
                "\n/** The photos that the screens show in the design, as the samples of their data. */\n"
            )
            append("internal object PenpotScreenImages {\n")
            usedImages.forEach { id ->
                val image: JsonObject = images.child(id)!!
                append("\n    /** The Penpot image `${image.string("name")}`. */\n")
                // In parts: a string of a class file has up to 65535 bytes
                val parts: String =
                    image.string("data").orEmpty().chunked(ImageChunk).joinToString("") {
                        "            \"$it\",\n"
                    }
                append(
                    "    val ${imageName(id)}: Painter by lazy {\n        painter(\n$parts        )\n    }\n"
                )
            }
            append("\n    private fun painter(vararg base64: String): Painter =\n")
            append(
                "        BitmapPainter(image = Base64.decode(base64.joinToString(\"\")).decodeToImageBitmap())\n"
            )
            append("}\n")
        }
    }

    /**
     * The file of a [sample]: its content, its [links] and its place in the navigation, apart from
     * the other ones, as a class file has a limit that the samples of many screens pass.
     */
    private fun sampleFile(sample: Sample, links: List<GraphLink>): String {
        val function: String = sample.function
        val actions: String =
            if (sample.actions == null) ""
            else "    actions: ${function}Actions = ${function}Actions(),\n"
        val code: String = buildString {
            sample.actions?.let { append("$it\n") }
            val list: String = sample.widths.joinToString { "\"$it\"" }
            val boards: String =
                sample.boards.entries.joinToString { (width, board) ->
                    "\"$width\" to ${boardCode(board, referenceScales[width] ?: 1.0, sample.isPartOfWindow(width))}"
                }
            append("/** The sample of [$function]. */\n")
            append("internal val ${sample.variable}Sample: PenpotScreenSample =\n")
            append(
                "    PenpotScreenSample(listOf($list), mapOf($boards)) { ${function}Sample(it) }\n\n"
            )
            if (sample.hasLinks) {
                append("/** The links of the prototype of the design from [$function]. */\n")
                append("internal val ${sample.variable}Links: List<PenpotScreenLink> =\n")
                append("    listOf(\n")
                links.forEach { (from, text, to, widths) ->
                    val widthsSet: String =
                        widths.joinToString(prefix = "setOf(", postfix = ")") { literal(it) }
                    append(
                        "        PenpotScreenLink(from = PenpotScreenRoutes.$from, text = ${text?.let(::literal) ?: "null"}, to = ${to?.let { "PenpotScreenRoutes.$it" } ?: "null"}, widths = $widthsSet),\n"
                    )
                }
                append("    )\n\n")
            }
            append(destination(sample, links))
            append(
                "\n@Composable\nprivate fun ${function}Sample(\n    modifier: Modifier,\n    navigate: (String) -> Unit = {},\n    back: () -> Unit = {},\n$actions) {\n"
            )
            append(sample.body)
            append("}\n")
        }
        val names: Set<String> =
            Regex("""[\p{L}_][\p{L}\p{Nd}_]*""").findAll(code).map { it.value }.toSet()
        val imports: Set<String> =
            (sampleImports + sample.imports + SampleImports)
                .filter { it.substringAfterLast(".") in names }
                .toSortedSet()
        return buildString {
            append("// Generated from the Penpot screens. Do not edit it.\n\n")
            append("package $packageName\n\n")
            imports.forEach { append("import $it\n") }
            append("\n")
            append(code)
        }
    }

    /** The place of a [sample] in the navigation, a dialog if it is an overlay. */
    private fun destination(sample: Sample, links: List<GraphLink>): String = buildString {
        val function: String = sample.function
        append("/** [$function] in the navigation of the samples. */\n")
        append("internal fun NavGraphBuilder.${sample.variable}(\n")
        append("    navController: NavHostController,\n")
        if (sample.actions != null) append("    actions: ${function}Actions,\n")
        append(") {\n")
        if (sample.isOverlay) {
            // An overlay opens over the screen under it, which stays drawn
            val narrow: PenpotOverlayKind = sample.kinds["narrow"] ?: sample.kinds.getValue("wide")
            val wide: PenpotOverlayKind = sample.kinds["wide"] ?: narrow
            append(
                "    penpotOverlay(\n        route = PenpotScreenRoutes.$function,\n" +
                    "        narrow = PenpotOverlayPlacement.${narrow.name},\n" +
                    "        wide = PenpotOverlayPlacement.${wide.name},\n" +
                    "    ) {\n"
            )
        } else {
            append("    penpotScreen(route = PenpotScreenRoutes.$function) {\n")
        }
        val route = "PenpotScreenRoutes.$function"
        val details: List<String> =
            links.mapNotNull { it.to }.filter { it in sample.details }.distinct().sorted()
        append("        ${function}Sample(\n")
        append("            modifier = Modifier,\n")
        if (details.isEmpty()) {
            append(
                "            navigate = { navController.penpotNavigate(from = $route, to = it) },\n"
            )
        } else {
            append("            navigate = {\n")
            append("                val details: Set<String> =\n                    setOf(\n")
            details.forEach { append("                        PenpotScreenRoutes.$it,\n") }
            append("                    )\n")
            append(
                "                navController.penpotNavigate(from = $route, to = it, isDetail = it in details)\n"
            )
            append("            },\n")
        }
        append("            back = { navController.penpotBack(from = $route) },\n")
        if (sample.actions != null) append("            actions = actions,\n")
        append("        )\n")
        append("    }\n")
        append("}\n")
    }

    /** The file of the box that takes the place of a layer with a fault. */
    private fun faultFile(): String = PenpotFaultBox.file(FaultFunction, packageName, "internal")

    /** The file of `penpotScreenSideBorder`, which the screens and the items of the samples use. */
    private fun sideBorderFile(): String = buildString {
        appendLine("// Generated from the Penpot screens. Do not edit it.")
        appendLine()
        appendLine("package $packageName")
        appendLine()
        PenpotSideBorder.Imports.forEach { appendLine("import $it") }
        appendLine()
        append(PenpotSideBorder.modifier("penpotScreenSideBorder", "internal"))
    }

    /** The file of `PenpotScreenMinimumGap`, which the screens and the items of the samples use. */
    private fun minimumGapFile(): String =
        """
        |// Generated from the Penpot screens. Do not edit it.
        |
        |package $packageName
        |
        |import androidx.compose.foundation.layout.Arrangement
        |import androidx.compose.ui.unit.Dp
        |
        |/** Spreads the layers as [arrangement], with [spacing] as the minimum gap, as Penpot. */
        |internal data class PenpotScreenMinimumGap(
        |    val arrangement: Arrangement.HorizontalOrVertical,
        |    override val spacing: Dp,
        |) : Arrangement.HorizontalOrVertical by arrangement
        |"""
            .trimMargin()

    /**
     * The file of `PenpotScreenBars`, which pins bars over the content of a screen, as a Scaffold
     * does, and gives their heights to the content as its padding.
     */
    private fun barsFile(): String =
        """
        |// Generated from the Penpot screens. Do not edit it.
        |
        |package $packageName
        |
        |import androidx.compose.foundation.layout.PaddingValues
        |import androidx.compose.foundation.layout.WindowInsets
        |import androidx.compose.foundation.layout.navigationBars
        |import androidx.compose.foundation.layout.statusBars
        |import androidx.compose.runtime.Composable
        |import androidx.compose.ui.Modifier
        |import androidx.compose.ui.layout.Placeable
        |import androidx.compose.ui.layout.SubcomposeLayout
        |import androidx.compose.ui.unit.Constraints
        |
        |/**
        | * A screen with bars pinned over its [content], as a Scaffold: [topBar] at the top, under the
        | * status bar if [belowStatusBar], and [bottomBar] at the bottom, over the navigation bar if
        | * [aboveNavigationBar]. The content fills the screen, and takes the heights of the bars as the
        | * padding that keeps its layers out from under them when it doesn't scroll.
        | */
        |@Composable
        |internal fun PenpotScreenBars(
        |    modifier: Modifier,
        |    topBar: @Composable () -> Unit,
        |    bottomBar: @Composable () -> Unit,
        |    belowStatusBar: Boolean,
        |    aboveNavigationBar: Boolean,
        |    content: @Composable (bars: PaddingValues) -> Unit,
        |) {
        |    val statusBars: WindowInsets = WindowInsets.statusBars
        |    val navigationBars: WindowInsets = WindowInsets.navigationBars
        |    SubcomposeLayout(modifier = modifier) { constraints ->
        |        val loose: Constraints = constraints.copy(minWidth = 0, minHeight = 0)
        |        val top: List<Placeable> = subcompose(PenpotScreenSlot.Top, topBar).map { it.measure(loose) }
        |        val bottom: List<Placeable> =
        |            subcompose(PenpotScreenSlot.Bottom, bottomBar).map { it.measure(loose) }
        |        val topInset: Int = if (belowStatusBar) statusBars.getTop(this) else 0
        |        val bottomInset: Int = if (aboveNavigationBar) navigationBars.getBottom(this) else 0
        |        val bars =
        |            PaddingValues(
        |                top = (top.maxOfOrNull { it.height } ?: 0).toDp(),
        |                bottom = (bottom.maxOfOrNull { it.height } ?: 0).toDp(),
        |            )
        |        val body: List<Placeable> =
        |            subcompose(PenpotScreenSlot.Content) { content(bars) }.map { it.measure(constraints) }
        |        val width: Int = body.maxOfOrNull { it.width } ?: constraints.minWidth
        |        val height: Int = body.maxOfOrNull { it.height } ?: constraints.minHeight
        |        layout(width = width, height = height) {
        |            body.forEach { it.place(x = 0, y = 0) }
        |            top.forEach { it.place(x = 0, y = topInset) }
        |            bottom.forEach { it.place(x = 0, y = height - bottomInset - it.height) }
        |        }
        |    }
        |}
        |
        |/** The slots of [PenpotScreenBars]. */
        |private enum class PenpotScreenSlot {
        |    Top,
        |    Bottom,
        |    Content,
        |}
        |"""
            .trimMargin()

    /** The [board] of a sample, drawn at [scale]; [dialog] if it is the dialog of an overlay. */
    private fun boardCode(board: PenpotScreenBoard, scale: Double, dialog: Boolean): String {
        val (width: Int, height: Int) = board.pixels(scale)
        return "PenpotScreenBoard(width = $width, height = $height, scale = ${scale.toFloat()}f, " +
            "statusBar = ${board.statusBar}, navigationBar = ${board.navigationBar}, " +
            "reference = \"${PenpotScreenReferences.path(board.width, board.function)}\"" +
            (if (dialog) ", dialog = true" else "") +
            (board.focusedField?.let { ", focusedField = $it" }.orEmpty()) +
            (if (board.drawsCursor) ", drawsCursor = true" else "") +
            (board.glow
                ?.let { ", glow = Color(0xFF${it.removePrefix("#").uppercase()})" }
                .orEmpty()) +
            ")"
    }

    /** The parameter of `PenpotScreensNavigation` with the actions of [function]. */
    /** The minimum and maximum sizes of a layer along an axis, as their tokens. */
    private class Limits(val function: String, val min: String?, val max: String?) {
        /** The modifier of the sizes, as `widthIn(min = SampleTheme.size.column)`. */
        val call: String
            get() {
                val bounds: List<String> =
                    listOfNotNull(min?.let { "min = $it" }, max?.let { "max = $it" })
                return "$function(${bounds.joinToString()})"
            }
    }

    private enum class Parent(
        /** It lays its layers out in a row, its main axis is horizontal. */
        val isRow: Boolean = false,
        /** It lays its layers out in a column, its main axis is vertical. */
        val isColumn: Boolean = false,
        /** It wraps its layers in more lines when they don't fit, as a `FlowRow`. */
        val wraps: Boolean = false,
    ) {
        Column(isColumn = true),
        Row(isRow = true),
        FlowColumn(isColumn = true, wraps = true),
        FlowRow(isRow = true, wraps = true),
        /** A box of the bars pinned over a screen, which places each layer by its constraints. */
        Box,
    }

    private fun literal(text: String): String =
        "\"" +
            text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("$", "\\$")
                .replace("\n", "\\n") +
            "\""

    private fun Double.format(): String =
        if (this == Math.rint(this)) toLong().toString() else toString()

    private fun tokenNames(tokens: JsonObject): Set<String> {
        val names: MutableSet<String> = mutableSetOf()
        fun walk(node: JsonObject, prefix: String) {
            if (node.containsKey("\$value")) {
                names += prefix
                return
            }
            node.forEach { (key, value) ->
                if (!key.startsWith("$") && value is JsonObject) {
                    walk(value, if (prefix.isEmpty()) key else "$prefix.$key")
                }
            }
        }
        tokens.forEach { (set, value) ->
            if (!set.startsWith("$") && value is JsonObject) walk(value, "")
        }
        return names
    }

    private fun shadowLayers(tokens: JsonObject): Map<String, Int> {
        val layers: MutableMap<String, Int> = mutableMapOf()
        fun walk(node: JsonObject, prefix: String) {
            if (node.containsKey("\$value")) {
                val value = node["\$value"]
                if (node.string("\$type") == "shadow" && value is JsonArray) {
                    layers[prefix] = value.size
                }
                return
            }
            node.forEach { (key, value) ->
                if (!key.startsWith("$") && value is JsonObject) {
                    walk(value, if (prefix.isEmpty()) key else "$prefix.$key")
                }
            }
        }
        tokens.forEach { (set, value) ->
            if (!set.startsWith("$") && value is JsonObject) walk(value, "")
        }
        return layers
    }

    private companion object {
        /** The radius keys of Penpot and the corners of `RoundedCornerShape`. */
        val RadiusCorners: List<Pair<String, String>> =
            listOf("r1" to "topStart", "r2" to "topEnd", "r3" to "bottomEnd", "r4" to "bottomStart")
        const val BreakpointToken: String = "breakpoint.wide"

        /** The parameters that a method of the JVM can have, with the ones that Compose adds. */
        const val MaxSlots: Int = 255
        /** The parameters of a screen that fit in [MaxSlots]. */
        const val MaxParameters: Int = 222
        const val BarsFile: String = "PenpotScreenBars.kt"

        /** The file of the strokes of some sides of the boards of the screens. */
        const val SideBorderFile: String = "PenpotScreenSideBorder.kt"

        /** The file of the arrangement of the screens that spreads layers with a gap. */
        const val MinimumGapFile: String = "PenpotScreenMinimumGap.kt"
        const val StatusBarMark: String = PenpotScreenReferences.StatusBarMark
        const val NavigationBarMark: String = PenpotScreenReferences.NavigationBarMark
        const val BarInsetMark: String = PenpotScreenReferences.BarInsetMark
        const val IconsGroup: String = "Icons"
        const val ImagesGroup: String = "Images"
        const val IconName: String = "name"
        /** The type of the items of a list, as `TRows` for `List<TRows>`. */
        val ListType: Regex = Regex("""List<(T\w+)>\??""")

        const val SizeTolerance: Double = 0.5
        /** The fill of a progress track in the documentation of its fraction. */
        val FillName: Regex = Regex("""that `([^`]+)` fills""")
        const val CursorText: String = "|"
        const val ClickCallback: String = "onClick"

        /** The callbacks of a click on a component whole. */
        /** The state of a checkbox or a switch of a screen, next to its `onCheckedChange`. */
        const val CheckedParameter: String = "checked"
        val RootClicks: Set<String> = setOf(ClickCallback, "onCheckedChange")
        /** The layer of a component that is clicked, in the documentation of its callback. */
        val LayerClick: Regex = Regex("""^called on a click on `([^`]+)`""")
        /** The start of the code of a parameter of the screen. */
        const val LeafMark: String = "\u0001"

        /** The place of a value of an item of a list that the design doesn't give. */
        const val NoSample: String = "\u0002"
        /** The parameter of a component with the shape of its corners. */
        const val ShapeParameter: String = "shape"
        /** The parameter of a component with the color of its background. */
        const val ContainerColorParameter: String = "containerColor"

        /** The parameter of a text field that keeps its text on one line. */
        const val SingleLineParameter: String = "singleLine"

        /** The width of a layer that gives way in its row: see `markYieldingLayer`. */
        const val Shrink: String = "weight(1f, fill = false)"
        const val SelectOnFocusParameter: String = "selectOnFocus"
        const val FieldValueParameter: String = "value"
        const val FieldChangeParameter: String = "onValueChange"
        const val VisualTransformationParameter: String = "visualTransformation"
        const val KeyboardOptionsParameter: String = "keyboardOptions"
        const val KeyboardActionsParameter: String = "keyboardActions"
        const val PasswordTransformationImport: String =
            "androidx.compose.ui.text.input.PasswordVisualTransformation"

        /** The focus requester of the copy marked with `@focus: start`, in a board. */
        const val StartFocus: String = "startFocus"

        /** Where the click of the button that Enter clicks goes, once the board says which. */
        const val SubmitClick: String = "\u0003submit\u0003"
        const val ImageChunk: Int = 16_000
        const val PasswordBullets: String = "•●*·"
        val Widths: List<String> = listOf("narrow", "wide")

        /** The imports of [penpotScreenBoardCode]. */
        const val FaultFunction: String = "PenpotScreenFault"
        const val FaultFile: String = "PenpotScreenFault.kt"

        /** The imports that a sample can need for its place in the navigation. */
        val SampleImports: List<String> =
            listOf(
                "androidx.compose.ui.graphics.Color",
                "androidx.compose.runtime.Composable",
                "androidx.compose.ui.Modifier",
                "androidx.navigation.NavGraphBuilder",
                "androidx.navigation.NavHostController",
                "androidx.navigation.compose.composable",
            )

        val ReferenceImports: List<String> =
            listOf(
                "androidx.compose.foundation.background",
                "androidx.compose.foundation.layout.Box",
                "androidx.compose.foundation.layout.fillMaxSize",
                "androidx.compose.foundation.layout.fillMaxWidth",
                "androidx.compose.foundation.layout.height",
                "androidx.compose.foundation.layout.padding",
                "androidx.compose.foundation.layout.requiredWidth",
                "androidx.compose.foundation.layout.wrapContentWidth",
                "androidx.compose.runtime.CompositionLocalProvider",
                "androidx.compose.ui.Alignment",
                "androidx.compose.ui.graphics.Color",
                "androidx.compose.ui.platform.LocalDensity",
                "androidx.compose.ui.unit.Density",
                "androidx.compose.ui.unit.dp",
            )

        /**
         * The board of a sample as its reference image has it, and the composable that draws a
         * sample as that image, for a screenshot test that compares them.
         */
        fun penpotScreenBoardCode(
            theme: String,
            hasPanels: Boolean,
            hasGlow: Boolean = false,
        ): String =
            """
            /**
             * A board of a screen as its reference image: [width] × [height] pixels
             * at [scale], with the system bars that it draws, [statusBar] and [navigationBar] high, covered
             * with [PenpotScreenMask].
             */
            internal class PenpotScreenBoard(
                val width: Int,
                val height: Int,
                val scale: Float,
                val statusBar: Int,
                val navigationBar: Int,
                /**
                 * The file of the reference image in the references directory, as
                 * `narrow/HomeScreen.png`: its own per width, for the comparisons too.
                 */
                val reference: String,
                /**
                 * If it is the ${if (hasPanels) "dialog or the panel" else "dialog"} of an overlay, which opens over a wide window although the board
                 * is only the ${if (hasPanels) "dialog or the panel" else "dialog"}.
                 */
                val dialog: Boolean = false,
                /**
                 * Which of its text fields, from 0, is drawn with the focus, null without one: a
                 * screenshot test gives it the focus before its picture.
                 */
                val focusedField: Int? = null,
                /** If the design draws the cursor of that field, as the one of a code. */
                val drawsCursor: Boolean = false,
                /** The color of the glow of its picture in the design, if it isn't the one of its component. */
                val glow: Color = Color.Unspecified,
            )

            /** The color that covers the system bars in the references and in [PenpotScreenReference]. */
            internal val PenpotScreenMask: Color = Color(0x${"%08X".format(PenpotScreenReferences.MaskColor)})

            /**
             * Draws [content] as the reference of [board], in a window of its size in pixels: at its scale,
             * with its system bars as insets that [PenpotScreenMask] covers, as in the reference.
             */
            @Composable
            internal fun PenpotScreenReference(
                board: PenpotScreenBoard,
                content: @Composable (Modifier) -> Unit,
            ) {
                CompositionLocalProvider(LocalDensity provides Density(board.scale)${if (hasGlow) ", ${PenpotPictureGlow.designLocal(theme.removeSuffix("Theme"))} provides board.glow" else ""}) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        content(
                            Modifier.fillMaxSize()
                                .padding(top = board.statusBar.dp, bottom = board.navigationBar.dp)
                                .then(if (board.dialog) DialogWindow else Modifier)
                        )
                        Box(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .height(board.statusBar.dp)
                                    .background(PenpotScreenMask)
                        )
                        Box(
                            modifier =
                                Modifier.align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(board.navigationBar.dp)
                                    .background(PenpotScreenMask)
                        )
                    }
                }
            }

            /**
             * The window of a dialog: a wide one, so the overlay draws its dialog, which the board
             * of the reference shows from its start.
             */
            private val DialogWindow: Modifier
                @Composable
                get() =
                    Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true)
                        .requiredWidth($theme.breakpoint.wide)
            """
                .trimIndent()
                .let { "$it\n\n" }

        /**
         * The click of a link of the samples: it runs its action at once, ignores the clicks until
         * it ends, and goes on if it returns true. It stops if the screen leaves.
         */
        val PenpotLinkFunction: String =
            """

            /**
             * The click of a link of the design: it runs [action], ignoring the clicks until it ends, and
             * calls [go] if it returns true. A screen that leaves cancels it, so it doesn't go anywhere.
             */
            @Composable
            internal fun rememberPenpotLink(action: suspend () -> Boolean, go: () -> Unit): () -> Unit {
                val scope: CoroutineScope = rememberCoroutineScope()
                val currentAction: State<suspend () -> Boolean> = rememberUpdatedState(action)
                val currentGo: State<() -> Unit> = rememberUpdatedState(go)
                val running: MutableState<Boolean> = remember { mutableStateOf(false) }
                return remember(scope) {
                    {
                        if (!running.value) {
                            running.value = true
                            // At once: an action that doesn't suspend goes in the same click
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    if (currentAction.value()) currentGo.value()
                                } finally {
                                    running.value = false
                                }
                            }
                        }
                    }
                }
            }
            """
                .trimIndent()
                .let { "\n$it\n" }
    }
}

private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())

/** The number of parameters of a function type, as 1 for `((String) -> Unit)?`. */
private fun arity(type: String): Int {
    var function: String = type.trim().removeSuffix("?").trim()
    if (function.startsWith("(") && function.endsWith(")") && function.indexOf("->") > 0) {
        val inner: String = function.substring(1, function.length - 1).trim()
        if (inner.startsWith("(")) function = inner
    }
    val parameters: String = function.substringAfter("(").substringBefore(") ->")
    return parameters.split(",").count { it.isNotBlank() }
}

/** The name of a component without its path, as `tag` for `Inputs / tag`. */
private fun String.shortName(): String = substringAfterLast("/").trim()

/**
 * What the marks of a copy do: the [arguments] that it passes instead of the defaults of its
 * component, and the [modifiers] that the screen adds to it.
 */
private class PenpotCopyBehavior(
    val arguments: Map<String, String>,
    val modifiers: List<String>,
    /** It scrolls horizontally in its place, with `@scroll: horizontal` in its name. */
    val scrolls: Boolean,
    /** It is a `@clickable: button`, which Enter can click. */
    val isButton: Boolean,
    /** It is the button that Enter clicks, with `@enter: submit`. */
    val submits: Boolean,
    /** The `@enter` that the field in its slot takes, as the one of a password. */
    val slotEnter: PenpotEnter?,
    /** What the keys of the marks in its name do, before the ones of its component. */
    val keys: List<PenpotKeyBinding>,
    /** The slots of its component whose content the focus skips. */
    val notFocusableSlots: Set<String>,
)

/** The number of the year of the months that a calendar is drawing. */
private const val YearNumber: String = "year.toString()"

private const val CalendarLibrary: String = "com.kizitonwose.calendar"
