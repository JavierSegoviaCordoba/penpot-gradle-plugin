package com.javiersc.penpot.gradle.plugin.internal

/**
 * The lines that a fixed text shows before its ellipsis: its height by the height of its lines, its
 * font size by its line height. It is a whole number, as Penpot has no other mark of how many lines
 * a text is cut to; else it is a [PenpotComponentRule.Sizes] problem, and null.
 */
internal fun PenpotVariantWriter.fixedLines(shape: PenpotShape): Int? {
    val style: Map<String, String> = shape.textStyles.firstOrNull().orEmpty()
    val fontSize: Double? = style["fontSize"]?.toDoubleOrNull()?.takeIf { it > 0.0 }
    if (fontSize == null) {
        problem(
            PenpotComponentRule.Sizes,
            "${shape.what()} is fixed at height ${shape.height.designNumber()}, and has no " +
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
        "${(count * line).designNumber()} ($count ${if (count == 1) "line" else "lines"})"
    problem(
        PenpotComponentRule.Sizes,
        "${shape.what()} is fixed at height ${shape.height.designNumber()}, which is " +
            "${(shape.height / line).designNumber()} lines of ${line.designNumber()}: set its " +
            "height to ${option(fewer)} or ${option(fewer + 1)} to cut it there with " +
            "an ellipsis, or set it to auto height to wrap it",
    )
    return null
}

internal fun PenpotVariantWriter.lineHeight(style: Map<String, String>): Double =
    style["lineHeight"]?.toDoubleOrNull() ?: PenpotTextLines.DefaultLineHeight

/**
 * The text [shape] is one line in a [board] whose height is a token, without the place for a second
 * one, as the number of a badge.
 */
internal fun PenpotVariantWriter.hasOnlyOneLine(shape: PenpotShape, board: PenpotShape?): Boolean {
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
 * The copies that draw [shape] on several lines, in any variant where it grows as in this one: the
 * variants of a checkbox wrap its label together, but the one line of an overline doesn't follow a
 * hint whose main already wraps.
 */
internal fun PenpotVariantWriter.wrappedCopies(shape: PenpotShape): List<PenpotWrappedText> {
    fun texts(board: PenpotShape): List<PenpotShape> =
        board.children.flatMap {
            if (it.type == "text") listOf(it) else texts(it)
        }
    return generator.wrappedTexts[writing.component.name].orEmpty().filter { copy ->
        copy.layer == shape.name.trim() &&
            writing.component.variants
                .filter { it.properties == copy.properties }
                .flatMap { texts(it.root) }
                .any { it.name.trim() == copy.layer && it.growType == shape.growType }
    }
}

/** A copy of the component draws [shape], of auto width, on several lines, or its main. */
internal fun PenpotVariantWriter.wrapsInCopies(shape: PenpotShape): Boolean =
    shape.type == "text" &&
        shape.growType == "auto-width" &&
        (shape.lines > 1 || wrappedCopies(shape).isNotEmpty())

/**
 * Why [shape], as wide as its text in the main, can't wrap as its copies do, and what to do in
 * Penpot, or null if it can: a board around it is in a row that scrolls, or where another layer has
 * the width that it leaves, which it would take whole. A board with a width of its own bounds it,
 * and a layer that gives way in its row (see [yieldingLayers]) takes only what the others leave.
 */
internal fun PenpotVariantWriter.oneLineReason(shape: PenpotShape, board: PenpotShape?): String? {
    if (hasOnlyOneLine(shape, board) && !grows(board)) return tightBoard(board)
    var layer: PenpotShape = shape
    while (true) {
        val row: PenpotShape = boardOf(layer) ?: return null
        val hasOwnWidth: Boolean = layer !== shape && layer.horizontalSizing == "fix" && row.hasFlow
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
internal fun PenpotVariantWriter.grows(board: PenpotShape?): Boolean =
    board != null && growsWithTexts(board, horizontal = false)

internal fun PenpotVariantWriter.tightBoard(board: PenpotShape?): String =
    "${board?.what() ?: "its board"} has the height of one line: make it hug, or " +
        "shorten the text of the copy"

/**
 * A text of [lines] in this variant that its main or a copy of it draws on more is a
 * [PenpotComponentRule.Sizes] problem, as the code would cut it, for that [reason].
 */
internal fun PenpotVariantWriter.checkCut(shape: PenpotShape, lines: Int, reason: String) {
    val copy: PenpotWrappedText = mostLines(shape)
    if (copy.lines <= lines) return
    problem(
        PenpotComponentRule.Sizes,
        "${shape.what()} is cut to $lines ${if (lines == 1) "line" else "lines"}, " +
            "and it has ${copy.lines} in `${copy.place}`: $reason",
    )
}

/** The copy of this variant that draws [shape] on the most lines, or its main. */
internal fun PenpotVariantWriter.mostLines(shape: PenpotShape): PenpotWrappedText {
    val main =
        PenpotWrappedText(
            component = writing.component.name,
            properties = variant.properties,
            layer = shape.name,
            lines = shape.lines,
            place = writing.component.name,
        )
    val copies: List<PenpotWrappedText> =
        wrappedCopies(shape).filter {
            it.properties == variant.properties
        }
    return (copies + main).maxBy { it.lines }
}

/**
 * The most lines of [shape] before its ellipsis that a mark says, as `@lines: 2` in its name, or in
 * the annotation, with the name of the text if it has several ones; null without a mark.
 */
internal fun PenpotVariantWriter.markedLines(shape: PenpotShape): Int? =
    shape.maxLines
        ?: writing.marks.maxLines.firstOrNull { it.layer == shape.name.trim() }?.count
        ?: writing.marks.maxLines.firstOrNull { it.layer == null }?.count

/**
 * A copy says the most lines of [shape] with `@lines` in its name, by its name or as the only text
 * of the component, so they are a parameter.
 */
internal fun PenpotVariantWriter.isLimitedByCopies(shape: PenpotShape): Boolean {
    val layers: Set<String?> = generator.limitedTexts[writing.component.name].orEmpty()
    return shape.name.trim() in layers ||
        (null in layers && allLayers().count { it.type == "text" } == 1)
}

/**
 * How a text takes its lines, so none is cut in silence, and what `maxLines` is:
 * - The lines of an `@lines` mark, with an ellipsis: see [markedLines].
 * - One of auto width is one line, with an ellipsis where it doesn't fit, unless a maximum width,
 *   its line breaks or a copy that draws it on several lines wrap it, as a label in a narrow
 *   screen: see [oneLineReason].
 * - One of auto height wraps in all the lines it needs, unless its [board] [hasOnlyOneLine]: then
 *   it is one line with an ellipsis.
 * - A fixed one has an ellipsis at its [fixedLines].
 *
 * They are a parameter, as `titleMaxLines`, if a copy says others.
 */
internal fun PenpotVariantWriter.lineArguments(
    shape: PenpotShape,
    parent: Parent,
    board: PenpotShape?,
): List<Arg> {
    val marked: Int? =
        when {
            shape.shrink == null -> markedLines(shape)
            // One that gets smaller to fit is on one line, unless its mark says more
            shrinkOf(shape) != null -> markedLines(shape) ?: 1
            // Its size is the smallest one already, so it takes the lines that it needs
            else -> PenpotLines.All
        }
    val isLimited: Boolean = isLimitedByCopies(shape)
    val lines: Int? =
        (marked ?: designLines(shape, parent, board, checks = !isLimited)).takeIf {
            it != PenpotLines.All
        }
    val maxLines: String =
        if (!isLimited) lines?.toString() ?: return emptyList()
        else {
            val name: String =
                param(
                    shape,
                    type = "Int",
                    kind = ParamKind.Style,
                    content = PenpotParameterContent.MaxLines(shape.name.trim()),
                    doc =
                        "the most lines of `${shape.name.trim()}`, which ends with an " +
                            "ellipsis if it has more, the design's by default.",
                    name = "${shape.name.trim()} max lines",
                    checkLayerName = false,
                ) ?: return emptyList()
            paramDefaults[name] = lines?.toString() ?: "Int.MAX_VALUE"
            name
        }
    return listOf(Arg("maxLines", maxLines), Arg("overflow", "TextOverflow.Ellipsis"))
}

/**
 * The most lines of a text by how it grows in Penpot, or null for one that wraps in all the ones it
 * needs. With [checks], a text that has more in a copy is a problem.
 */
internal fun PenpotVariantWriter.designLines(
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
                            "the height of the main, or say `" +
                            PenpotMarks.saidLines(most, shape.name.trim()) +
                            "` in that text of the copy",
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
