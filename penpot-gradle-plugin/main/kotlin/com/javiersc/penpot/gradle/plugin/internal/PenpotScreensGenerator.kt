package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.BreakpointTokenRule
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotBoardSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotCopyChangeSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotLoosePiecesSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotNavigationGraph
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotScreenBoardsSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.check
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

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
    internal val apis: Map<String, PenpotComponentApi>,
    internal val packageName: String,
    themeName: String,
    /** The scales of the references of the boards by width, which their samples are drawn at. */
    internal val referenceScales: Map<String, Double> = PenpotScreenReferences.DefaultScales,
    /**
     * The components written by hand, skipped or with a mark of the project, whose copies are
     * parameters of the screens, as `routeMap: @Composable () -> Unit`.
     */
    internal val handWritten: Set<String> = emptySet(),
    /** The marks that the build declares, which a copy can have in its name too. */
    internal val customMarks: Set<String> = emptySet(),
    /** The resources that the fixed texts are taken from, null if they are parameters. */
    stringResources: PenpotResources? = null,
    /** The key of the string that says the words of an example, null if it isn't translated. */
    exampleKey: (String) -> String? = { null },
    /** The components that aren't generated for their own violations, which their copies follow. */
    internal val failed: Set<String> = emptySet(),
    /**
     * The boards marked with `@under-construction` are read whole, as the finished ones, to check
     * them: without it they are the ones of [PenpotUnderConstruction.reduced].
     */
    internal val readsUnfinished: Boolean = false,
    /**
     * A component has a picture with `@glow`, and so the file of [PenpotPictureGlow.designFile].
     */
    internal val componentsGlow: Boolean = false,
    /** A component has a text, and so the file of [PenpotBaseText]. */
    internal val componentsText: Boolean = false,
    /** The colors that the theme paints the images that are masks with, by their component. */
    internal val masks: Map<String, PenpotMask> = emptyMap(),
    /** The fonts of the project, which say where the letters rest. */
    internal val fonts: PenpotFonts = PenpotFonts(),
    /**
     * A click marked `@missing` is only reported, and not a fault: the screens that the design
     * still has to draw are listed in the report.
     */
    internal val allowsMissing: Boolean = false,
    /** The screens tell the inspector of the design where they are. */
    internal val isInspected: Boolean = false,
) {
    internal val strings: PenpotStrings? = stringResources?.let { PenpotStrings(it, exampleKey) }

    /** The start of the names of the code that the components and the screens share. */
    internal val prefix: String = themeName.toPascalName()

    internal val theme: String = "${prefix}Theme"

    internal val root: JsonObject =
        PenpotItemStyles.inScreens(
            PenpotStyledValues.inScreens(
                PenpotScreenLinks.resolved(Json.parseToJsonElement(screensJson) as JsonObject)
            )
        )

    /** The boards of the screens, by screen and width, as their references are drawn. */
    internal val referenceBoards: Map<Pair<String, String>, PenpotScreenBoard> =
        PenpotScreenReferences.boards(screensJson).associateBy { it.screen to it.width }

    internal val designedMains: Map<String, List<JsonObject>> =
        root.child("components").orEmptyObject().mapValues {
            (it.value as JsonArray).map { v -> v as JsonObject }
        }

    /** What is equal in several screens, which stays still when one changes to another one. */
    internal val screenParts: PenpotScreenParts = PenpotScreenParts(root.objects("screens"))

    /** The components have the file of the effects of the clicks, as something is clicked. */
    internal val hasClickEffects: Boolean =
        PenpotClickEffects.isInScreens(screensJson) || apis.values.any { it.hasClicks }

    /** What each text is, data or a string, null if all of them are parameters. */
    internal val stringRules: PenpotStringRules? = strings?.let {
        PenpotStringRules()
    }

    internal val mains: Map<String, List<JsonObject>> =
        if (stringRules == null) designedMains
        else
            designedMains.mapValues { (_, variants) ->
                // What they say is checked in the copies of the screens
                variants.map { stringRules.marked(it, problem = {}) }
            }

    /** The photos of the screens, by Penpot media id, with their name and their bytes in Base64. */
    internal val images: JsonObject = root.child("images").orEmptyObject()

    /** The ids of the photos that the samples show. */
    internal val usedImages: MutableSet<String> = sortedSetOf()

    /** The name of each photo in `PenpotScreenImages`, as `logoAcme`, unique. */
    internal val imageNames: Map<String, String> by lazy {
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

    internal fun imageName(id: String): String = imageNames.getValue(id)

    internal val hints = PenpotTokenHints(PenpotTokens.parse(tokensJson))

    internal val themes = PenpotThemes(PenpotTokens.parse(tokensJson))

    internal val tokenNames: Set<String> =
        tokenNames(Json.parseToJsonElement(tokensJson) as JsonObject)

    /** The number of layers of each shadow token, by name. */
    internal val shadowLayers: Map<String, Int> =
        shadowLayers(Json.parseToJsonElement(tokensJson) as JsonObject)

    internal val violations: MutableList<PenpotScreenViolation> = mutableListOf()

    /** The boards with a box in the place of a layer with a fault. */
    internal val faulty: MutableSet<String> = linkedSetOf()

    internal val warnings: MutableList<String> = mutableListOf()

    /** What the code doesn't have by decision, by its kind: see [PenpotScreenNotes]. */
    internal val notes: MutableMap<String, MutableSet<String>> = linkedMapOf()

    internal val mismatches: MutableList<PenpotScreenViolation> = mutableListOf()

    /** What the main of a component gives to its items and the code can't have, said once. */
    internal val itemMismatches: MutableSet<String> = mutableSetOf()

    internal val handChanges: PenpotHandChanges by lazy {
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
    internal val changedByHand: MutableList<Pair<String, List<PenpotHandChanges.Change>>> =
        mutableListOf()

    internal val lacks: MutableList<String> = mutableListOf()

    internal val sampleImports: MutableSet<String> = sortedSetOf()

    internal val links: MutableList<String> = mutableListOf()

    internal val unlinked: MutableList<String> = mutableListOf()

    /** The clicks that leave the app and don't come back, which only inform. */
    internal val leaving: MutableList<String> = mutableListOf()
    internal val tabChoices: MutableList<String> = mutableListOf()

    /** The screens that clicks say aren't drawn, or null, with the click that says it. */
    internal val missingClicks: MutableList<Pair<String?, String>> = mutableListOf()

    internal val underConstruction: MutableList<String> = mutableListOf()

    /** The routes of the screens with a sample, by Penpot name. */
    internal val routes: MutableMap<String, String> = mutableMapOf()

    /** The boards that are the samples of components, whose clicks go nowhere. */
    private fun samples(): PenpotSampleBoards = PenpotSampleBoards(root.objects("screens"))

    fun generate(): PenpotGeneratedScreens {
        // The boards of an overlay, as `Share (dialog)` and `Share (sheet)`, are one screen
        val boards: Map<String, List<JsonObject>> =
            root.objects("screens").groupBy {
                PenpotOverlayKind.screen(it.string("screen").orEmpty())
            }
        val files: MutableMap<String, String> = sortedMapOf()
        val generated: MutableMap<String, List<String>> = sortedMapOf()
        val samples: MutableList<ScreenSample> = mutableListOf()
        val built: MutableList<Pair<PenpotScreenWriter, List<String>>> = mutableListOf()
        val checked: MutableList<PenpotScreenWriter> = mutableListOf()
        violations += PenpotRules.tokens.check(tokenNames)
        violations += PenpotRules.boardFiles.check(root.objects("screens"))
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
            val boardsSubject = PenpotScreenBoardsSubject(name, variants)
            val reported: String = boardsSubject.reported
            val misplaced: List<JsonObject> = boardsSubject.misplaced
            val duplicated: List<String> = boardsSubject.duplicated
            violations += PenpotRules.screenBoards.check(boardsSubject)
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
                PenpotScreenWriter(
                        this,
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
            violations += PenpotRules.screenMarks.check(boardsSubject)
            val unfinished: Set<String> =
                if (readsUnfinished) emptySet()
                else
                    variants.filter(::isUnderConstruction).mapNotNull { it.string("width") }.toSet()
            // Without its notice a screen under construction can't be drawn, which is said once
            if (unfinished.isNotEmpty() && !hasNotice) continue
            val partial: Set<String> =
                variants.filter(::isUnderConstruction).mapNotNull { it.string("width") }.toSet()
            val screen =
                PenpotScreenWriter(
                    this,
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
            val finished: List<PenpotBoardSubject> =
                drawable.filterNot(::isUnderConstruction).map { variant ->
                    PenpotBoardSubject(variant.string("screen").orEmpty(), variant) {
                        apis[it.child("copy")?.string("component")]?.hasClicks == true
                    }
                }
            // Each rule over all the boards, so the warnings of one kind are together
            PenpotRules.boards.forEach { rule ->
                finished.forEach { warnings += rule.check(it) }
            }
            if (drawn.isEmpty() || BreakpointTokenRule.Token !in tokenNames) continue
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
                            "$board: it is under construction, and only what it omits goes back: say `${PenpotMarks.said(PenpotMarks.Navigation)}` in the layer that does"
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
            mismatches += PenpotRules.copyChanges.check(PenpotCopyChangeSubject(change, copies))
        }
        val graph: MutableList<ScreenGraphLink> = mutableListOf()
        for ((screen: PenpotScreenWriter, widths: List<String>) in built) {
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
            val links: List<ScreenGraphLink> = screen.graph()
            samples +=
                ScreenSample(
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
                    clicks = prefix.takeIf { hasClickEffects },
                )
        }
        samples.forEach { sample ->
            files["${sample.function}Sample.kt"] =
                sampleFile(sample, graph.filter { it.from == sample.function })
        }
        if (files.values.any { ".${PenpotTextBaseline.ScreensFunction}(" in it }) {
            files[PenpotTextBaseline.ScreensFile] = PenpotTextBaseline.screensFile(packageName)
        }
        if (!componentsText && PenpotBaseText.isIn(files.values, prefix)) {
            val text: PenpotGeneratedFile = PenpotBaseText.file(prefix, packageName)
            files[text.fileName] = text.content
        }
        if (files.values.any { ".${PenpotTextWidth.ScreensFunction}(" in it }) {
            files[PenpotTextWidth.ScreensFile] = PenpotTextWidth.screensFile(packageName)
        }
        if (files.values.any { ".${PenpotPictureGlow.Function}(" in it }) {
            files[PenpotPictureGlow.ScreensFile] =
                PenpotPictureGlow.screensFile(packageName, prefix)
            if (!componentsGlow) {
                val design: PenpotGeneratedFile = PenpotPictureGlow.designFile(prefix, packageName)
                files[design.fileName] = design.content
            }
        }
        val navigation = PenpotNavigationGraph(root)
        violations += PenpotRules.navigation.check(navigation)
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
            violations.filterNot(samples()::excuses),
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
            loose =
                PenpotRules.loosePieces.check(
                    PenpotLoosePiecesSubject(root.objects("screens"), designedMains)
                ),
        )
    }

    /** Where a layer is in its board, which says nothing of the layer. */
    internal val PlaceKeys: Set<String> =
        setOf("absolute", "offsets", "layoutItemMargin", "layoutItemAlignSelf")

    /** The styles of a copy in a board that its component takes as parameters. */
    internal val RootParameters: Map<PenpotLayerStyle, String> =
        mapOf(
            PenpotLayerStyle.Color to ContainerColorParameter,
            PenpotLayerStyle.Shape to ShapeParameter,
            PenpotLayerStyle.Border to "border",
            PenpotLayerStyle.Padding to "contentPadding",
            PenpotLayerStyle.Spacing to "spacing",
        )

    /** The ones that a copy only passes if Penpot says that it changes them. */
    internal val RootStyles: Set<PenpotLayerStyle> =
        setOf(PenpotLayerStyle.Border, PenpotLayerStyle.Padding, PenpotLayerStyle.Spacing)
}
