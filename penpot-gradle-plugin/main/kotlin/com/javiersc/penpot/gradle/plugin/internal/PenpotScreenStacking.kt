package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A board without a flex layout whose layers overlap, as a `Box` that stacks them, the bottom one
 * first. Each layer is placed as its constraints say: at an edge of the board, at its center, or
 * stretched between both edges. A layer away from that place, which only a token could say, is a
 * violation.
 */
internal fun PenpotScreenWriter.stackCode(
    board: JsonObject,
    parent: ScreenParent,
    indent: Int,
): String {
    imports += "androidx.compose.foundation.layout.Box"
    imports += "androidx.compose.ui.Alignment"
    val pad: String = "    ".repeat(indent)
    val modifiers: List<String> =
        margins(board) + size(board, parent) + style(board) + listOfNotNull(boardClick(board))
    val chained: String = chain(modifiers, indent + 1)
    return buildString {
        append("${pad}Box(\n")
        if (chained.isNotEmpty()) append("$pad    modifier = Modifier$chained,\n")
        append("$pad) {\n")
        // Penpot lists the top layer first, a Box draws the last one over the others
        for (layer: JsonObject in board.objects("children").reversed()) {
            val placed: ScreenStackPlacement? = stackPlacement(board, layer)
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
            append(child(placed.layer, ScreenParent.Box, indent + 2))
            append("$pad    }\n")
        }
        append("$pad}\n")
    }
}

/** Where a layer of a stacked board is: its alignment, and if it fills an axis. */
internal class ScreenStackPlacement(
    val layer: JsonObject,
    val alignment: String,
    val fillsWidth: Boolean,
    val fillsHeight: Boolean,
)

/**
 * The place of a [layer] in a stacked [board], from its constraints and its offsets; null with a
 * problem if it is away from an edge or from the center, or pinned to scale.
 */
internal fun PenpotScreenWriter.stackPlacement(
    board: JsonObject,
    layer: JsonObject,
): ScreenStackPlacement? {
    val name: String = layer.string("name").orEmpty()
    val boardName: String = board.string("name").orEmpty()
    val offsets: JsonObject = layer.child("offsets").orEmptyObject()
    fun offset(side: String): Double = offsets.double(side) ?: 0.0
    fun flush(value: Double): Boolean = abs(value) <= SizeTolerance
    /** The alignment along an axis, as `Start`, and if the layer fills it. */
    fun axis(horizontal: Boolean): Pair<String, Boolean>? {
        val constraint: String =
            layer.string(if (horizontal) "constraintsH" else "constraintsV")
                ?: if (horizontal) "left" else "top"
        val (start: String, end: String) = if (horizontal) "left" to "right" else "top" to "bottom"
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
            end -> if (flush(offset(end))) endAlignment to false else away(offset(end), endEdge)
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
        if (horizontal == "Center" && vertical == "Center") "Center" else "$vertical$horizontal"
    val sized: JsonObject =
        JsonObject(
            layer +
                listOfNotNull(
                    ("layoutItemHSizing" to JsonPrimitive("fill")).takeIf { fillsWidth },
                    ("layoutItemVSizing" to JsonPrimitive("fill")).takeIf { fillsHeight },
                )
        )
    return ScreenStackPlacement(sized, alignment, fillsWidth, fillsHeight)
}

internal fun PenpotScreenWriter.text(node: JsonObject, parent: ScreenParent, indent: Int): String {
    imports += "androidx.compose.foundation.text.BasicText"
    val pad: String = "    ".repeat(indent)
    val name: String = node.string("name").orEmpty()
    val tokens: JsonObject = node.child("appliedTokens").orEmptyObject()
    val typography: String? =
        tokens.string("typography")?.let { token(it, "the text style of `$name`") }
    val color: String? = tokens.string("fill")?.let { token(it, "the color of `$name`") }
    if (typography == null)
        problem(PenpotScreenRule.Tokens, "`$name` has no typography token: apply one")
    if (color == null)
        problem(
            PenpotScreenRule.Tokens,
            "`$name` has a color without a token: ${generator.hints.applyColor(node.string(PenpotLayerStyles.FillColorKey), to = "its fill")}",
        )
    val drawn: String = node.string("text").orEmpty()
    val value: String =
        // The number of a year over its months is the one of each year
        if (drawnYear != null && drawn.trim() == drawnYear) YearNumber
        else
            textCode(
                ScreenLeaf(
                    emptyList(),
                    placedNames[node] ?: name,
                    "String",
                    generator.literal(drawn),
                ),
                drawn,
                node,
            )
    val hugs: Boolean = node.string("growType") == "auto-width"
    val modifiers: List<String> =
        margins(node) +
            size(node, parent) +
            listOfNotNull(
                PenpotTextBaseline.arguments(
                        generator.themes,
                        generator.fonts,
                        tokens.string("typography"),
                    )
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
        PenpotTextDecoration.arguments(
                generator.themes,
                generator.fonts,
                tokens.string("typography"),
            )
            .orEmpty()
    if (line.isNotEmpty()) imports += "androidx.compose.ui.unit.sp"
    val function: String = if (line.isEmpty()) "BasicText" else PenpotTextDecoration.ScreensFunction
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
 * The most lines of a text before its ellipsis: the ones of the `@lines` mark in its name, or one
 * if it is as long as its text, without line breaks; null for one that wraps in all the lines it
 * needs.
 */
internal fun PenpotScreenWriter.maxLines(node: JsonObject): Int? {
    val marks: PenpotMarks = PenpotMarks.ofText(node.strings("marks"))
    marks.errors.forEach {
        problem(PenpotScreenRule.Marks, "`${node.string("name")}`: $it")
    }
    val isOneLine: Boolean = node.string("growType") == "auto-width" && PenpotTextLines.Key !in node
    val lines: Int = marks.maxLines.firstOrNull()?.count ?: if (isOneLine) 1 else return null
    imports += "androidx.compose.ui.text.style.TextOverflow"
    return lines
}

/**
 * The alignment of the lines of a text, as `TextAlign.Center`, null for the one of the start, which
 * is the one of the style.
 */
internal fun PenpotScreenWriter.textAlign(node: JsonObject): String? {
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
