package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * If a [row] hides the text of a button of it marked with `@collapse`, or of a row in it, where its
 * layers don't fit. A row in another one has no width of its own, so the outer one, which has the
 * title that is beside the button, is the one that knows it.
 */
internal fun PenpotScreenWriter.markCollapseRow(row: JsonObject): Boolean {
    if (row in collapseLayers) return false
    fun isRow(node: JsonObject): Boolean =
        node.child("copy") == null &&
            node.string("layout") == "flex" &&
            node.string("layoutFlexDir")?.startsWith("column") != true
    fun collapses(node: JsonObject): Boolean =
        node.objects("children").any { layer ->
            val component: String? = layer.child("copy")?.string("component")
            if (component == null) isRow(layer) && collapses(layer) else collapses(layer, component)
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
internal fun PenpotScreenWriter.collapses(node: JsonObject, component: String): Boolean =
    PenpotCollapse.of(component, node.strings("marks")) != null ||
        node.child("copy")?.string("annotation")?.let {
            PenpotMarks(it, generator.customMarks).collapse
        } != null

/**
 * Finds the layer of a [row] of one line that gives way when they don't fit, as the components do,
 * so none of them is cut: it takes the width that the others leave, up to its own, with `weight(1f,
 * fill = false)`. It is the first one with a text that isn't a value, as an amount, else the first
 * one with a text. The last one already takes what the ones before it leave. No layer gives way in
 * a row with one that fills it, which does, nor in a row of equals: see
 * [PenpotTextLines.areEquals].
 */
internal fun PenpotScreenWriter.markYieldingLayer(row: JsonObject): Boolean {
    val flow: List<JsonObject> = row.objects("children").filter { it.flag("absolute") != true }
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
internal fun PenpotScreenWriter.drawsText(layer: JsonObject, test: (String) -> Boolean): Boolean =
    layer.flag("hidden") != true &&
        (layer.string("text")?.let(test) == true ||
            layer.objects("children").any { drawsText(it, test) })

/**
 * [node] is a copy that hugs its layers, of a component with a layer that fills its width, as the
 * figures of a card in a row: its composable would take all the width that it gets, and the layers
 * after it would have none, or another line.
 */
internal fun PenpotScreenWriter.hugsFillingLayers(node: JsonObject): Boolean =
    generator.apis[node.child("copy")?.string("component")]?.fillsWidth == true

/**
 * The own width of a board that hugs its layers when one of them fills it, or gives way, whose
 * `weight` is a part of the width of the row, which has none in a parent that scrolls.
 */
internal fun PenpotScreenWriter.ownWidth(): String {
    imports += "androidx.compose.foundation.layout.IntrinsicSize"
    imports += "androidx.compose.foundation.layout.width"
    return "width(IntrinsicSize.Max)"
}

/**
 * If a board scrolls its layers horizontally: a row of one line marked with `@scroll: horizontal`
 * in its name, as `filters @scroll: horizontal`, or one whose layers are wider than it in the
 * design, where Penpot cuts them, as it clips its content. Only a row that fills its parent or has
 * a fixed width scrolls: one that hugs its layers is as wide as them, and in a row that scrolls too
 * it would have no width, so both are violations, as the mark on a column or a board that wraps its
 * layers. The layers of a row that scrolls can't fill its width, which they have no end of.
 */
internal fun PenpotScreenWriter.scrollsHorizontally(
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
 * If the layers of a row of one line are wider than it in the design, where Penpot cuts them as it
 * clips its content: a row that fills its parent or has a fixed width, whose layers hug their
 * content or have a fixed width. A row that shows its content out of it, or whose layers fill it,
 * says nothing of a scroll.
 */
internal fun PenpotScreenWriter.cutsItsLayers(node: JsonObject): Boolean {
    if (node.flag("showContent") == true) return false
    if (node.string("layoutItemHSizing") == "auto") return false
    val width: Double = node.double("width") ?: return false
    val layers: List<JsonObject> = node.objects("children").filter { it.flag("absolute") != true }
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
 * A board that wraps its layers and hugs them across its lines, as a `FlowRow` whose height hugs
 * its lines: it measures them without the limit of its parent, as Penpot, which draws every line of
 * a hugging board even past the end of a board of a fixed height. A flow row or column doesn't
 * place the lines that pass that limit, so a line a few pixels taller than in Penpot, by the texts,
 * would be gone. Null for one that doesn't hug them.
 */
internal fun PenpotScreenWriter.unboundedLines(node: JsonObject, vertical: Boolean): String? {
    val sizing: String? = node.string(if (vertical) "layoutItemHSizing" else "layoutItemVSizing")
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
 * If two layers of a board without a flex layout overlap, as a label over a picture, which a row or
 * a column can't draw: by their [offsets] in the board.
 */
internal fun PenpotScreenWriter.overlaps(board: JsonObject): Boolean {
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
