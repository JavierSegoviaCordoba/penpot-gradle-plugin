package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/** The size of the box of a layer, about the one of the design. */
internal fun PenpotScreenWriter.faultModifiers(
    node: JsonObject,
    parent: ScreenParent,
): List<String> {
    fun size(key: String): Int = kotlin.math.round(node.double(key) ?: 0.0).toInt()
    val fills: Boolean = node.string("layoutItemHSizing") == "fill"
    imports += "androidx.compose.ui.unit.dp"
    imports += "androidx.compose.foundation.layout.heightIn"
    val width: String? =
        when {
            fills && parent == ScreenParent.Row -> "weight(1f)"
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
 * The box that takes the place of a [node] with a fault, with its name and the links of its layers,
 * so the rest of the screen is drawn and the other screens are reached from it.
 */
internal fun PenpotScreenWriter.faultCode(
    node: JsonObject,
    modifiers: List<String>,
    indent: Int,
    modifier: String = "Modifier",
): String {
    faulty += label
    val pad: String = "    ".repeat(indent)
    val name: String = node.child("copy")?.string("component") ?: node.string("name").orEmpty()
    val screens: MutableSet<String?> = linkedSetOf()
    fun visit(layer: JsonObject) {
        layer
            .objects("interactions")
            .filter { it.string("event") == null && PenpotScreenLinks.ProblemKey !in it }
            .forEach { interaction ->
                consumed += layer
                val screen: String? = interaction.string("screen")?.let(PenpotOverlayKind::screen)
                val isBack: Boolean = interaction.string("action") in setOf("back", "close-overlay")
                if (isBack || screen != null) screens += screen.takeIf { !isBack }
            }
        layer.objects("children").forEach(::visit)
    }
    visit(node)
    return buildString {
        append("$pad$FaultFunction(\n")
        append("$pad    name = ${generator.literal(name)},\n")
        append("$pad    modifier = $modifier${chain(modifiers, indent + 1)},\n")
        if (screens.isNotEmpty()) {
            append("$pad    links = listOf(\n")
            screens.forEach { screen ->
                append(
                    "$pad        ${generator.literal(screen ?: "back")} to ${faultClick(screen)},\n"
                )
            }
            append("$pad    ),\n")
        }
        append("$pad)\n")
    }
}

/** The click of a link of a box, which goes to [screen], or back if it is null. */
internal fun PenpotScreenWriter.faultClick(screen: String?): String {
    val link = PenpotClickLink(screen, null)
    if (literal > 0) {
        itemLinks += link
        return itemMark(screen)
    }
    val leaf =
        ScreenLeaf(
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

internal fun PenpotScreenWriter.layer(node: JsonObject, parent: ScreenParent, indent: Int): String {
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
            val vertical: Boolean = node.string("layoutFlexDir")?.startsWith("column") == true
            if (node.string("layoutFlexDir")?.endsWith("reverse") == true)
                problem(
                    PenpotScreenRule.Layout,
                    "`$name` is reversed: use a row or a column",
                )
            val wraps: Boolean = node.string("layoutWrapType") == "wrap"
            val scrolls: Boolean = scrollsHorizontally(node, vertical, wraps)
            val givesWay: Boolean = !vertical && !wraps && !scrolls && markYieldingLayer(node)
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
                        if (scrolls) horizontalScroll(PenpotScrolledRow.isAtEnd(node)) else null
                    ) +
                    padding(node) +
                    listOfNotNull(
                        if (isCollapseRow) "${PenpotCollapse.row(collapsePrefix)}()" else null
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
                            wraps && vertical -> ScreenParent.FlowColumn
                            wraps -> ScreenParent.FlowRow
                            vertical -> ScreenParent.Column
                            else -> ScreenParent.Row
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
 * The scroll of a row whose layers don't fit in its width, as a row of chips, which starts at its
 * end if the design shows it so.
 */
internal fun PenpotScreenWriter.horizontalScroll(isAtEnd: Boolean = false): String {
    imports += "androidx.compose.foundation.horizontalScroll"
    return "horizontalScroll(${scrollState(isAtEnd)})"
}

internal fun PenpotScreenWriter.scrollState(isAtEnd: Boolean): String {
    imports += "androidx.compose.foundation.rememberScrollState"
    return PenpotScrolledRow.state(isAtEnd)
}
