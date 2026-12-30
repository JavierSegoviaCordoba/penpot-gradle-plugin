package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** Writes the code of one screen, from the boards of its widths. */
internal class PenpotScreenWriter(
    internal val generator: PenpotScreensGenerator,
    val name: String,
    /** The Penpot names of its boards, by width, as `Share (sheet)` for an overlay. */
    val boardNames: Map<String, String>,
    /** The kind of each board of an overlay, by width, empty for a screen. */
    val kinds: Map<String, PenpotOverlayKind>,
    /** The widths whose boards are under construction. */
    val unfinished: Set<String>,
    /**
     * The widths whose boards are under construction and are read whole, to check them: only the
     * clicks that the screen under construction draws answer for what they do.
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

    /** The files that it uses with other screens and with the components. */
    val sharedFiles: MutableSet<PenpotSharedFile> = mutableSetOf()

    val leaves: MutableMap<String, ScreenLeaf> = linkedMapOf()

    /** The items of the lists of the wide board that aren't the ones of the narrow one. */
    internal val wideItems: MutableMap<String, String> = mutableMapOf()

    val imports: MutableSet<String> =
        sortedSetOf("androidx.compose.runtime.Composable", "androidx.compose.ui.Modifier")

    internal var problems: MutableList<PenpotScreenViolation> = mutableListOf()

    /** The layers of the board down to the one that is drawing, by name. */
    internal val layerNames: MutableList<String> = mutableListOf()

    /** The values that the design doesn't give, so the screen has no sample. */
    val lacks: MutableSet<String> = linkedSetOf()

    internal var label: String = name

    /** The board that is drawing, which the paths of its layers start from. */
    internal var currentBoard: JsonObject? = null

    /** The board that is drawing is under construction. */
    internal var isBoardUnfinished: Boolean = false

    /** The kind of the board that is drawing, null in a screen. */
    internal var boardKind: PenpotOverlayKind? = null

    /** The width of the board that is drawing, if what changes in it with a screen fades. */
    internal var partsWidth: String? = null

    /** The layer that is drawing is inside a part, or is one. */
    internal var isInPart: Boolean = false

    /** The modifier of the part that is starting, which its first modifiers take. */
    internal var partModifier: String? = null

    /** The board that is drawing is a panel at a side of the window. */
    internal var isAtSide: Boolean = false

    /** The body of the board of [width], or null if it breaks a rule. */
    fun variant(width: String, board: JsonObject): String? {
        label = "${boardNames[width] ?: name} [$width]"
        problems = mutableListOf()
        overridden(board)
        generator.changedByHand += generator.handChanges.changes(board).map { label to it }
        outdated(board)
        val ruled: JsonObject? =
            generator.stringRules?.ruled(board) {
                problem(PenpotScreenRule.Blueprint, it)
            }
        return draw(width, ruled ?: board)
    }

    internal fun draw(width: String, board: JsonObject): String? {
        currentBoard = board
        isBoardUnfinished = width in unfinished
        boardKind = kinds[width]
        isAtSide = boardKind?.isAtSide(width) == true
        partsWidth = width.takeIf { !isOverlay && generator.screenParts.hasShared(it) }
        isInPart = false
        consumed.clear()
        variantLinks.clear()
        variantClicks.clear()
        variantItemLinks.clear()
        variantAnswers.clear()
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
        val state = ScreenDrawnState(this)
        val drawn: String = keys(rootCode(board))
        sharedClicks()
        checkParameters()
        screenNames.numbered(board).forEach { (name, count) ->
            generator.warnings +=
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
        generator.violations += problems.distinct()
        if (width == Widths.last()) {
            variantSamples.forEach { (key, items) ->
                val leaf: ScreenLeaf = leaves[key] ?: return@forEach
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
        variantAnswers.forEach { (key, answer) ->
            answersByWidth.getOrPut(key, ::linkedMapOf)[width] = answer
            // What the callback does, as the design says it
            val leaf: ScreenLeaf? = leaves[key]
            if (answer != null && leaf != null) leaves[key] = leaf.withDoc(answer.doc())
        }
        itemClicks += variantItems
        return code
    }

    /** The layers whose links are callbacks of the screen, to report the other ones. */
    internal val consumed: MutableSet<JsonObject> =
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    internal val variantLinks: MutableMap<String, PenpotClickLink> = linkedMapOf()

    /** The links of the items of the lists of the board that is drawing, by leaf. */
    internal val variantItemLinks: MutableMap<String, List<PenpotClickLink>> = linkedMapOf()

    internal val variantClicks: MutableSet<String> = linkedSetOf()

    /** The links of the clicks of the screen, by leaf and width. */
    internal val linksByWidth: MutableMap<String, MutableMap<String, PenpotClickLink>> =
        linkedMapOf()

    /** The clicks of the screen, by leaf, with the widths whose boards have them. */
    internal val clicksByWidth: MutableMap<String, MutableSet<String>> = linkedMapOf()

    /** The values, the links and the clicks of all the boards, also the ones that fail. */
    internal val checkedLeaves: MutableMap<String, ScreenLeaf> = linkedMapOf()

    internal val checkedLinks: MutableMap<String, MutableMap<String, PenpotClickLink>> =
        linkedMapOf()

    internal val checkedClicks: MutableMap<String, MutableSet<String>> = linkedMapOf()

    /** The link of each click of the screen, the one of any of its boards. */
    internal val resolved: MutableMap<String, PenpotClickLink> = linkedMapOf()

    /**
     * The links of the items of each list, by the leaf of its items and by width. The items are of
     * the caller, which gives them their clicks, so only the sample has these links.
     */
    internal val itemLinksByWidth: MutableMap<String, MutableMap<String, List<PenpotClickLink>>> =
        linkedMapOf()

    /** The links of the items of the list that is drawing. */
    internal var itemLinks: MutableList<PenpotClickLink> = mutableListOf()

    /** The items of each list by the leaf of what draws one, whose documentation has them. */
    internal val itemsOf: MutableMap<String, String> = mutableMapOf()

    /** The widths of the boards that have each resolved link, as `narrow`. */
    internal val resolvedWidths: MutableMap<String, List<String>> = linkedMapOf()

    /** What the last click that [link] read is. */
    internal var lastClick: ScreenClickInfo = ScreenClickInfo(saysSomething = false, answer = null)

    /** The layers that a screen under construction draws, if only these are checked. */
    internal var kept: Set<JsonObject>? = null

    /** What each click of the board that is drawing does instead of a link, by leaf, or null. */
    internal val variantAnswers: MutableMap<String, PenpotClickAnswer?> = linkedMapOf()

    /** The clicks of the items of the lists of the board that is drawing. */
    internal val variantItems: MutableSet<PenpotItemClick> = linkedSetOf()

    /** What the clicks of the screen do instead of a link, by leaf and width. */
    internal val answersByWidth: MutableMap<String, MutableMap<String, PenpotClickAnswer?>> =
        linkedMapOf()

    /** The clicks of the items of the lists of all the boards, each one once. */
    internal val itemClicks: MutableSet<PenpotItemClick> = linkedSetOf()

    /** The clicks of radios, checkboxes and switches, which need no destination. */
    internal val choiceClicks: MutableSet<String> = linkedSetOf()

    /**
     * The calls of the sample for the clicks that go somewhere, by leaf: `back()` or
     * `navigate(PenpotScreenRoutes.HomeScreen)`, out of the links to screens without sample.
     */
    internal val linkCalls: Map<String, String> by lazy {
        leaves.values
            .mapNotNull { leaf ->
                val link: PenpotClickLink = resolved[leaf.key] ?: return@mapNotNull null
                leaf.key to (linkCall(link.screen) ?: return@mapNotNull null)
            }
            .toMap()
    }

    internal val names: Map<String, String> by lazy {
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
            val byName: Map<String, List<ScreenLeaf>> =
                leaves.values.groupBy { it.name(counts.getValue(it.key)) }
            val clashes: List<ScreenLeaf> =
                byName.filter { it.value.size > 1 || it.key == "modifier" }.values.flatten()
            val growing: List<ScreenLeaf> = clashes.filter {
                counts.getValue(it.key) < it.path.size
            }
            if (growing.isEmpty()) break
            growing.forEach { counts[it.key] = counts.getValue(it.key) + 1 }
        }
        leaves.values.associate { it.key to it.name(counts.getValue(it.key)) }
    }

    /** Inside the items of a list, whose values are the ones of the design. */
    internal var literal: Int = 0

    /** The type parameters of the lists, as `TRules` for `List<TRules>`. */
    val typeParameters: MutableSet<String> = linkedSetOf()

    /** The names of the copies and the texts of the boards: see [PenpotScreenNames]. */
    internal val screenNames: PenpotScreenNames by lazy {
        val boards: List<JsonObject> =
            generator.root
                .objects("screens")
                .filter { PenpotOverlayKind.screen(it.string("screen").orEmpty()) == name }
                .mapNotNull { it.child("root") }
        PenpotScreenNames(boards, ::copyName)
    }

    /** The names of the copies and the texts of the board that is drawing, by layer. */
    internal var placedNames: Map<JsonObject, String> = emptyMap()

    /** The names of the lists of the board that is drawing: see [PenpotScreenNames.lists]. */
    internal var placedLists: Map<JsonObject, List<String>> = emptyMap()

    /** The values of the design of the leaves of the board that is drawing, by key. */
    internal val variantSamples: MutableMap<String, String?> = mutableMapOf()

    internal fun String.named(): String =
        replace(Regex("\u0001([^\u0001]*)\u0001")) { names.getValue(it.groupValues[1]) }

    /**
     * The type parameters of the lists whose items have one name, by the leaf of each one: the
     * `rows` of two lists are `TTripsRows` and `TNotesRows`, as the caller has other data in each
     * one.
     */
    internal val ownTypes: Map<String, Pair<String, String>> by lazy {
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

    /** The clicks of the items of the lists of a sample, which go where the design links. */
    internal fun String.withItemClicks(): String =
        replace(Regex("\u0003([^\u0003]*)\u0003")) { mark ->
            linkCall(mark.groupValues[1].ifEmpty { null })?.let { "{ $it }" } ?: "{}"
        }

    /** The copies with the space of the bars at the start and at the end of the content. */
    internal val insets: MutableMap<JsonObject, Boolean> =
        java.util.IdentityHashMap<JsonObject, Boolean>()

    /** The sides of the content that start or end with a bar inset, as `top`. */
    internal val insetSides: MutableSet<String> = mutableSetOf()

    /** The space around the clicked copies whose neighbors are near, as a modifier. */
    internal val clickSpaces: MutableMap<JsonObject, String> = java.util.IdentityHashMap()

    /** The problems, by their place in [problems], whose layer is drawn as a box. */
    internal val boxed: MutableSet<Int> = mutableSetOf()

    /** The bars pinned to an edge of the board that they don't touch, drawn as boxes. */
    internal val awayBars: MutableSet<JsonObject> =
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** The boards with a box in the place of a layer with a fault. */
    val faulty: MutableSet<String> = linkedSetOf()

    /**
     * The row or the copy that scrolls horizontally around the layers drawn now, as `` `chips` ``,
     * which gives them no width: one inside it can't scroll too.
     */
    internal var scrollingRow: String? = null

    /** The start of the names of what is generated with the theme, as `ScreenSample`. */
    internal val collapsePrefix: String = generator.theme.removeSuffix("Theme")

    /** The layers of the rows that hide the texts of their buttons: see [markCollapseRow]. */
    internal val collapseLayers: MutableSet<JsonObject> =
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** The layers that give way in their rows: see [markYieldingLayer]. */
    internal val yieldingLayers: MutableSet<JsonObject> =
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** The notice of a board under construction is drawing. */
    internal var drawsNotice: Boolean = false

    /** What the clicks of the board that is drawing do, by the key of their callback. */
    internal val variantActions: MutableMap<String, MutableList<ScreenClickAction>> = linkedMapOf()

    /**
     * The code of each parameter of the copy that is drawing, also of the ones that only its
     * variant has.
     */
    internal var drawnParameters: MutableList<Pair<PenpotComponentParameter, String>> =
        mutableListOf()

    internal var itemIcons: ScreenItemIcons? = null

    /** The number of the year that is drawing, which its text shows, as `2026`. */
    internal var drawnYear: String? = null

    /** The space over and under the years of the board, which scrolls with them. */
    internal var yearPadding: String? = null

    /** The buttons of the board drawing, which Enter can click. */
    internal val submitButtons: MutableList<ScreenSubmitButton> = mutableListOf()

    /** The fields of the board drawing whose Enter clicks its button. */
    internal val submitFields: MutableList<String> = mutableListOf()

    /** The copies of the board drawing that have the focus when it opens. */
    internal val startFocus: MutableList<String> = mutableListOf()

    /**
     * What Enter does in a copy of a password whose own field is a copy in its slot: the field
     * drawn in it takes it.
     */
    internal var slotEnter: PenpotEnter? = null

    /** The copy drawn next is the content of a slot that the focus skips. */
    internal var slotNotFocusable: Boolean = false

    /** The boards of the screen whose keys move the focus, with its `FocusManager`. */
    internal var usesFocusManager: Boolean = false

    internal var usesSpin: Boolean = false

    /** The keys of a copy do something, with the helper [PenpotKeyboard.OnKey]. */
    internal var usesKeys: Boolean = false
}
