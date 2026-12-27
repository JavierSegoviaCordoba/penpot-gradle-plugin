package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The column of the layers of a screen, out of the pinned ones, which scrolls if the height of the
 * board hugs its layers. One of a fixed height is as high as the window, and scrolls only if its
 * layers don't fit: see [scrollIfTaller]. With [bars], the padding of the bars pinned over it, its
 * layers start under the top ones and end over the bottom ones.
 */
internal fun PenpotScreenWriter.columnCode(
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
        (size ?: if (bars == null) windowSize(board) else listOf("fillMaxSize()")).toMutableList()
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
            ScreenParent.Column,
            indent = 1,
        )
    }
    return scrolledCode(board, modifier, modifiers, children, bars)
}

/**
 * The column of the [children] of a [board] that scrolls. An [isWrapped] one is as high as them up
 * to the window, as a dialog, whose buttons stay in sight if they are fixed.
 */
internal fun PenpotScreenWriter.scrolledCode(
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
        children.forEach { child(it, ScreenParent.Column, indent = 2) }
        return ""
    }
    imports += "androidx.compose.foundation.rememberScrollState"
    imports += "androidx.compose.foundation.verticalScroll"
    val top: List<JsonObject> = if (firstScrolled < 0) children else children.take(firstScrolled)
    val scrolled: List<JsonObject> =
        if (firstScrolled < 0) emptyList() else children.subList(firstScrolled, lastScrolled + 1)
    val bottom: List<JsonObject> =
        if (lastScrolled < 0) emptyList() else children.drop(lastScrolled + 1)
    // The padding over the first layer that scrolls and under the last one scrolls with
    // them, so the scroll doesn't cut the effects of their clicks
    val scrolledPadding: List<String> =
        listOfNotNull("p1".takeIf { top.isEmpty() }, "p3".takeIf { bottom.isEmpty() })
            .takeIf { scrolled.isNotEmpty() }
            .orEmpty()
    modifiers += padding(board, ScreenPaddingSides.keys - scrolledPadding.toSet())
    // The gap of the board is between the layers that scroll and around the scroll too
    val code = StringBuilder()
    code.append("    Column(\n        modifier = $modifier${chain(modifiers)},\n")
    arrangement.forEach { code.append("        $it,\n") }
    code.append("    ) {\n")
    top.forEach { code.append(child(it, ScreenParent.Column, indent = 2)) }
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
        scrolled.forEach { code.append(child(it, ScreenParent.Column, indent = 3)) }
        code.append("        }\n")
    }
    bottom.forEach { code.append(child(it, ScreenParent.Column, indent = 2)) }
    code.append("    }\n")
    return code.toString()
}

/**
 * The board of an overlay: its width is the one of its sizing token, or the one that the window
 * gives it, as the one of a dialog, and it scrolls if its height hugs its layers. Its fill, corners
 * and shadow are the ones of the board. A menu is as big as its layers, and what opens it scrolls
 * it, as the shadow of the menu can go out of its board.
 */
internal fun PenpotScreenWriter.overlayCode(board: JsonObject): String {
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
        ScreenParent.Column,
        indent = 1,
    )
}

/**
 * The scroll of a board as high as its window, which its layers need in a lower window or with a
 * larger font: its height is the one of the window, or the one of its layers if they are taller.
 * Only a layer that fills what the other ones leave needs that height known before they are drawn,
 * which the ones of a calendar don't have.
 */
internal fun PenpotScreenWriter.scrollIfTaller(layers: List<JsonObject>): List<String> {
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

internal fun PenpotScreenWriter.children(frame: JsonObject): List<JsonObject> =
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
internal fun PenpotScreenWriter.isSeen(board: JsonObject): Boolean =
    (board.double("fills") ?: 0.0) > 0 || (board.double("strokes") ?: 0.0) > 0

/** [node] has a click, in a copy inside it too. */
internal fun PenpotScreenWriter.hasClicks(node: JsonObject): Boolean {
    val component: String? = node.child("copy")?.string("component")
    return if (component != null) generator.apis[component]?.hasClicks == true
    else node.objects("children").any(::hasClicks)
}

/** The variant of the [copy] of [api] isn't clicked, as it has no `@clickable`. */
internal fun PenpotScreenWriter.isUnclicked(api: PenpotComponentApi, copy: JsonObject): Boolean {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return api.unclicked.any { variant ->
        variant.keys == properties.keys &&
            variant.all { (name, value) -> properties.string(name) == value }
    }
}

/** What the effects of a click on the variant of the [copy] of [api] cover. */
internal fun PenpotScreenWriter.clickLook(
    api: PenpotComponentApi,
    copy: JsonObject,
): PenpotClickEffects.Look? {
    val properties: JsonObject = copy.child("properties").orEmptyObject()
    return api.clickLooks.entries
        .firstOrNull { (variant) ->
            variant.keys == properties.keys &&
                variant.all { (name, value) -> properties.string(name) == value }
        }
        ?.value ?: api.clickLooks.values.firstOrNull()
}

/** The [clickLook] of the copy [node], if its component is clicked whole. */
internal fun PenpotScreenWriter.clickedLook(node: JsonObject): PenpotClickEffects.Look? {
    val copy: JsonObject = node.child("copy") ?: return null
    val api: PenpotComponentApi =
        generator.apis[copy.string("component")]?.takeIf { it.isClicked } ?: return null
    return clickLook(api, copy).takeIf { !isUnclicked(api, copy) }
}

/** The clicked copies of [board] that are only an icon. */
internal fun PenpotScreenWriter.circles(board: JsonObject): List<PenpotClickEffects.Clicked> =
    board.objects("children").mapNotNull { copy ->
        val kind: PenpotClickEffects.Kind? = clickedLook(copy)?.kind
        val width: Double? = copy.double("width")
        val height: Double? = copy.double("height")
        if (kind != PenpotClickEffects.Kind.Circle || width == null || height == null) null
        else PenpotClickEffects.Clicked(kind, width, height)
    }

/**
 * Finds the space of the clicked [copies] of a [board], up to their neighbors and to the edges of a
 * board with a background.
 */
internal fun PenpotScreenWriter.markClickSpaces(board: JsonObject, copies: List<JsonObject>) {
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
        val prefix: String = generator.theme.removeSuffix("Theme")
        clickSpaces[copy] =
            PenpotClickEffects.space(prefix) +
                spaces.joinToString(prefix = "(", postfix = ")") { (side, code) ->
                    "$side = $code"
                }
    }
}

internal fun PenpotScreenWriter.frame(
    composable: String,
    modifier: String,
    modifiers: List<String>,
    arguments: List<String>,
    children: List<JsonObject>,
    parent: ScreenParent,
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
 * If a [board] of the screen is a list of the caller, as `rows[]`: see [PenpotScreenNames]. The
 * ones inside the items of another list are a sample of those items.
 */
internal fun PenpotScreenWriter.isList(board: JsonObject): Boolean =
    literal == 0 && !isBoardUnfinished && !drawsNotice && PenpotScreenNames.isList(board)

/** An item whose place asks for the row or the column that it is in: see [alignSelf]. */
internal fun PenpotScreenWriter.isPlacedInScope(item: JsonObject, parent: ScreenParent): Boolean =
    item.string(if (parent.isRow) "layoutItemHSizing" else "layoutItemVSizing") == "fill" ||
        item.string("layoutItemAlignSelf") != null

/**
 * The items of a [list] of the screen, as the ones of a component: a parameter with them and
 * another one that draws each one, whose samples are the [layers] of the design. An item is drawn
 * in the row or the column of its list, so it can fill what the other ones leave.
 */
internal fun PenpotScreenWriter.itemsCode(
    list: JsonObject,
    layers: List<JsonObject>,
    parent: ScreenParent,
    indent: Int,
): String {
    val names: List<String> = placedLists[list] ?: listOf(PenpotScreenNames.listName(list))
    val name: String = names.last()
    val type: String = "T" + PenpotScreenNames.listName(list).toPascalName()
    val outerLinks: MutableList<PenpotClickLink> = itemLinks
    itemLinks = mutableListOf()
    literal++
    val items: List<String> = layers.map { "{\n${child(it, parent, 4)}            }" }
    literal--
    val drawn: List<PenpotClickLink> = itemLinks
    itemLinks = outerLinks
    // Only the items that fill what the other ones leave, or go to a side, need their place
    val scope: String? =
        if (layers.none { isPlacedInScope(it, parent) }) null
        else if (parent.isRow) "RowScope" else "ColumnScope"
    val receiver: String = scope?.let { "$it." }.orEmpty()
    val itemsLeaf =
        ScreenLeaf(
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
        ScreenLeaf(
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

internal fun PenpotScreenWriter.chain(modifiers: List<String>, indent: Int = 2): String =
    if (modifiers.isEmpty()) ""
    else modifiers.joinToString("") { "\n${"    ".repeat(indent + 1)}.$it" }

internal fun PenpotScreenWriter.child(node: JsonObject, parent: ScreenParent, indent: Int): String =
    inLayer(node.string("name").orEmpty()) {
        val state = ScreenDrawnState(this)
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
internal fun PenpotScreenWriter.partOf(node: JsonObject): String? {
    val width: String = partsWidth?.takeIf { !isInPart } ?: return null
    if (generator.screenParts.isOnlyPlace(node, width)) return null
    val still: String =
        generator.screenParts.shared(node, width)?.let { generator.literal(it) }.orEmpty()
    return "${PenpotScreenNavigationCode.PartFunction}($still)"
}

/** What the board that is drawing takes from its caller before one of its layers. */
internal class ScreenDrawnState(private val writer: PenpotScreenWriter) {
    private val first: Int = writer.problems.size
    private val leavesBefore: Map<String, ScreenLeaf> = LinkedHashMap(writer.leaves)
    private val importsBefore: Set<String> = writer.imports.toSet()
    private val typesBefore: Set<String> = writer.typeParameters.toSet()
    private val samplesBefore: Map<String, String?> = LinkedHashMap(writer.variantSamples)
    private val linksBefore: Map<String, PenpotClickLink> = LinkedHashMap(writer.variantLinks)
    private val clicksBefore: Set<String> = LinkedHashSet(writer.variantClicks)
    private val itemLinksBefore: Map<String, List<PenpotClickLink>> =
        LinkedHashMap(writer.variantItemLinks)
    private val marksBefore: Map<String, PenpotClickMark?> = LinkedHashMap(writer.variantMarks)
    private val itemsBefore: Set<PenpotItemClick> = LinkedHashSet(writer.variantItems)
    private val submitButtonsBefore: Int = writer.submitButtons.size
    private val submitFieldsBefore: Int = writer.submitFields.size
    private val startFocusBefore: Int = writer.startFocus.size

    /** If the layer has a problem of its own, and not only of the boxes in it. */
    fun hasFaults(): Boolean = (first until writer.problems.size).any { it !in writer.boxed }

    /** Forgets what the layer takes: a box takes its place, whatever is wrong in it. */
    fun restore() {
        writer.boxed += first until writer.problems.size
        writer.leaves.clear()
        writer.leaves.putAll(leavesBefore)
        writer.imports.retainAll(importsBefore)
        writer.typeParameters.retainAll(typesBefore)
        writer.variantSamples.clear()
        writer.variantSamples.putAll(samplesBefore)
        writer.variantLinks.clear()
        writer.variantLinks.putAll(linksBefore)
        writer.variantClicks.clear()
        writer.variantClicks.addAll(clicksBefore)
        writer.variantItemLinks.clear()
        writer.variantItemLinks.putAll(itemLinksBefore)
        writer.variantMarks.clear()
        writer.variantMarks.putAll(marksBefore)
        writer.variantItems.clear()
        writer.variantItems.addAll(itemsBefore)
        // A button in the box is still the one that Enter clicks, which does nothing
        val buttons: List<ScreenSubmitButton> = writer.submitButtons.drop(submitButtonsBefore)
        writer.submitButtons.dropLast(buttons.size, buttons.map(ScreenSubmitButton::inBox))
        writer.submitFields.dropLast(writer.submitFields.size - submitFieldsBefore)
        writer.startFocus.dropLast(writer.startFocus.size - startFocusBefore)
    }

    private fun <T> MutableList<T>.dropLast(count: Int, others: List<T> = emptyList()) {
        subList(size - count, size).clear()
        addAll(others)
    }
}
