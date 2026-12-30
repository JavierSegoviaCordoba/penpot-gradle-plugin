package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun PenpotScreenWriter.rootCode(board: JsonObject): String {
    imports += "androidx.compose.foundation.layout.Column"
    if (isMenuRow(board)) return menuRowCode(board)
    if (
        board.string("layout") != "flex" ||
            board.string("layoutFlexDir") !in listOf("column", "column-reverse")
    ) {
        problem(
            PenpotScreenRule.Layout,
            "the board isn't a vertical flex layout: give it one, so its layers are placed by the layout, or a row with a menu that is `navigation` first and a column with the rest that fills the width",
        )
        board.objects("children").forEach(::checkUnplaced)
        return ""
    }
    if (board.string("layoutFlexDir") == "column-reverse")
        problem(PenpotScreenRule.Layout, "the board is a reversed column: use a column")
    if (isOverlay && hasYears(board)) {
        problem(
            PenpotScreenRule.Blueprint,
            "an overlay has a board with `${PenpotFact.Calendar(PenpotCalendarView.Year).said}`, whose years scroll in a whole screen: draw one month in the overlay",
        )
        return ""
    }
    // A panel is as high as the window, so its layers are placed as the ones of a screen
    if (isOverlay && boardKind != PenpotOverlayKind.Panel) return overlayCode(board)
    imports += "androidx.compose.foundation.layout.fillMaxSize"
    val bars: ScreenBars? = bars(board)
    if (bars != null) {
        return barsCode(board, bars, "modifier", windowSize(board) + style(board))
    }
    return columnCode(board, modifier = "modifier", style = style(board), bars = null)
}

/**
 * If the [board] of a screen is a row of a menu, which is `navigation`, and a column with the rest
 * of the screen, which fills the width that the menu leaves.
 */
internal fun PenpotScreenWriter.isMenuRow(board: JsonObject): Boolean {
    if (isOverlay || board.string("layout") != "flex") return false
    if (board.string("layoutFlexDir") != "row") return false
    if (board.string("layoutWrapType") == "wrap") return false
    val layers: List<JsonObject> = board.objects("children").filter { it.flag("absolute") != true }
    val content: JsonObject = layers.takeIf { it.size == 2 }?.last() ?: return false
    val menu: JsonObject = layers.first()
    return (menu.facts.isNavigation || factsOf(menu).isNavigation) &&
        layers.first().string("layoutItemHSizing") != "fill" &&
        content.child("copy") == null &&
        content.string("layout") == "flex" &&
        content.string("layoutFlexDir") == "column" &&
        content.string("layoutItemHSizing") == "fill"
}

/**
 * A screen with its menu at its side, as high as the window, and its content, which scrolls apart
 * from it as the column of a screen: see [columnCode]. The menu scrolls only in a window lower than
 * it.
 */
internal fun PenpotScreenWriter.menuRowCode(board: JsonObject): String {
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
    code.append("    ) {\n        Column(\n            modifier =\n                Modifier")
    code.append(chain(listOf("fillMaxHeight()") + scrollIfTaller(listOf(menu)), indent = 4))
    code.append(",\n        ) {\n")
    code.append(child(menu, ScreenParent.Column, indent = 3))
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
 * The [content] beside a menu of [menuWidth] with the layers [pinned] over it, whose distances are
 * the ones to its edges: the board of the screen has them, as its layers.
 */
internal fun PenpotScreenWriter.withPinned(
    content: JsonObject,
    pinned: List<JsonObject>,
    menuWidth: Double,
): JsonObject {
    if (pinned.isEmpty()) return content
    val moved: List<JsonObject> = pinned.mapNotNull { layer ->
        val offsets: JsonObject = layer.child("offsets").orEmptyObject()
        val start: Double = (offsets.double("left") ?: 0.0) - menuWidth
        if (start < -SizeTolerance) {
            problem(
                PenpotScreenRule.Layout,
                "`${layer.string("name")}` is pinned over the menu of the screen too: make it as wide as `${content.string("name")}`, over it",
            )
            checkUnplaced(layer)
            return@mapNotNull null
        }
        JsonObject(layer + ("offsets" to JsonObject(offsets + ("left" to JsonPrimitive(start)))))
    }
    return JsonObject(content + ("children" to JsonArray(content.objects("children") + moved)))
}

/**
 * The size of the board of a screen: the one of the window, or for a panel at its side the height
 * of the window and the width of its sizing token.
 */
internal fun PenpotScreenWriter.windowSize(board: JsonObject): List<String> {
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
internal class ScreenBars(
    val top: List<Pair<JsonObject, String>>,
    val bottom: List<Pair<JsonObject, String>>,
    /** If the top ones are pinned under the status bar, and not to the top of the board. */
    val belowStatusBar: Boolean,
    /** If the bottom ones are pinned over the navigation bar. */
    val aboveNavigationBar: Boolean,
)

/**
 * The layers of the board with an absolute position, which are pinned over the screen as its
 * constraints say: to its top or to its bottom, at the edge of the board or of its system bar
 * there, and to its start, its end, its center or both sides. Each one is drawn with its alignment,
 * as `TopStart`, and the content scrolls under them, with their heights as its padding. Null
 * without them, or with a problem if one isn't at an edge.
 */
internal fun PenpotScreenWriter.bars(board: JsonObject): ScreenBars? {
    val pinned: List<JsonObject> = board.objects("children").filter { it.flag("absolute") == true }
    if (pinned.isEmpty()) return null
    val statusBar: Double = systemBar(board, PenpotSystemBar.Status)
    val navigationBar: Double = systemBar(board, PenpotSystemBar.Navigation)
    val top: MutableList<Pair<JsonObject, String>> = mutableListOf()
    val bottom: MutableList<Pair<JsonObject, String>> = mutableListOf()
    val topEdges: MutableSet<Boolean> = mutableSetOf()
    val bottomEdges: MutableSet<Boolean> = mutableSetOf()
    for (layer: JsonObject in pinned) {
        val name: String = layer.string("name").orEmpty()
        val offsets: JsonObject = layer.child("offsets").orEmptyObject()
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
                if (bar > 0.0) "at the ${edge.lowercase()} of the board or of its system bar"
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
            val distanceH: Double = if (horizontal == "right") offset("right") else offset("left")
            problem(
                PenpotScreenRule.Layout,
                "`$name` has an absolute position ${distanceH.format()} from the ${if (horizontal == "right") "end" else "start"} of the board, without a token: pin it to a side, to both or to the center, in a board with padding tokens for its layers, or place it with the layout",
            )
            checkUnplaced(layer)
            continue
        }
        // A layer pinned to both sides stretches with the screen, so it fills its width
        val placed: JsonObject =
            if (fills) JsonObject(layer + ("layoutItemHSizing" to JsonPrimitive("fill"))) else layer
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
    return ScreenBars(
        top = top,
        bottom = bottom,
        belowStatusBar = topEdges.singleOrNull() == true,
        aboveNavigationBar = bottomEdges.singleOrNull() == true,
    )
}

/**
 * Finds the copies with the space of the bars at the start of the content of a screen with [bars],
 * as high as its top ones, and at its end, as high as its bottom ones, so the board shows its
 * content out from under its bars, as the app: they are the padding of the bars. A side with bars
 * and without an inset is a problem, and has their height as its padding.
 */
internal fun PenpotScreenWriter.insets(board: JsonObject, bars: ScreenBars) {
    insets.clear()
    insetSides.clear()
    // Its insets are in the content that it omits: the notice is between its bars
    if (isBoardUnfinished) return
    val content: List<JsonObject> =
        board.objects("children").filter { child ->
            child.flag("absolute") != true &&
                child.flag("fixedScroll") != true &&
                factsOf(child).systemBar !in SystemBars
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
        else listOf(layer).filter { factsOf(it).systemBar == PenpotSystemBar.Pinned }
    fun side(first: Boolean, pinned: List<Pair<JsonObject, String>>, edge: String) {
        if (pinned.isEmpty()) return
        val inset: JsonObject? =
            chain(first).lastOrNull()?.takeIf { layer ->
                factsOf(layer).systemBar == PenpotSystemBar.Pinned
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
                "$names ${if (pinned.size > 1) "are" else "is"} pinned over the $edge of the content, which doesn't ${if (first) "start" else "end"} with a copy of a component with `systemBar: pinned`: put one there, as high as the bar, so the board shows the content as the app",
            )
            return
        }
        val bar: Double = pinned.maxOf { it.first.double("height") ?: 0.0 }
        val height: Double = inset.double("height") ?: 0.0
        if (abs(height - bar) > SizeTolerance) {
            generator.notes.getOrPut(PenpotScreenNotes.Insets, ::linkedSetOf) +=
                "$label: `${inset.string("name")}` is ${height.format()} high, and $names ${bar.format()}"
        }
        insets[inset] = first
        insetSides += edge
    }
    side(first = true, pinned = bars.top, edge = "top")
    side(first = false, pinned = bars.bottom, edge = "bottom")
}

/** The padding of the [bars] on the sides of the content without an inset, if any. */
internal fun PenpotScreenWriter.barsPadding(bars: String): String? {
    val sides: List<String> = listOf("top", "bottom") - insetSides
    if (sides.isEmpty()) return null
    imports += "androidx.compose.foundation.layout.padding"
    if (sides.size == 2) return "padding(paddingValues = $bars)"
    val side: String = sides.single()
    return "padding($side = $bars.calculate${side.replaceFirstChar(Char::uppercaseChar)}Padding())"
}

/** The height of the copy of the board that is the [bar] of the system, 0 without it. */
internal fun PenpotScreenWriter.systemBar(board: JsonObject, bar: PenpotSystemBar): Double =
    board.objects("children").firstOrNull { factsOf(it).systemBar == bar }?.double("height") ?: 0.0

/** A screen with [bars] pinned over its content, which scrolls under them. */
internal fun PenpotScreenWriter.barsCode(
    board: JsonObject,
    bars: ScreenBars,
    modifier: String,
    modifiers: List<String>,
): String {
    helpers += PenpotScreenHelper.Bars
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
                append(child(layer, ScreenParent.Box, indent = 5))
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
