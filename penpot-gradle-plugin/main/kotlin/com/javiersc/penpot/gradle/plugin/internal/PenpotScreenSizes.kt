package com.javiersc.penpot.gradle.plugin.internal

import kotlin.math.abs
import kotlinx.serialization.json.JsonObject

/**
 * The size of a layer in its [parent]: fill, hug, a sizing token or the one of its main; and its
 * [opacity].
 */
internal fun PenpotScreenWriter.size(node: JsonObject, parent: ScreenParent): List<String> =
    limited(node, horizontal = true, parent) +
        limited(node, horizontal = false, parent) +
        listOfNotNull(if (growsWithFill(node)) contentHeight(listOf(node)) else null) +
        alignSelf(node, parent) +
        listOfNotNull(opacity(node))

/**
 * The opacity of a layer, or the one that a copy has and its main doesn't, as `alpha(…)` with its
 * token. A blur, or an effect that a copy changes of its component, is a violation.
 */
internal fun PenpotScreenWriter.opacity(node: JsonObject): String? {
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
                    "`$name`: its opacity is ${value.format()} without a token: ${generator.hints.apply(PenpotTokenHints.Kind.Opacity, value)}",
                )
                return null
            }
    val opacity: String = token(token, "the opacity of `$name`") ?: return null
    imports += "androidx.compose.ui.draw.alpha"
    return "alpha($opacity)"
}

/**
 * [node], whose height is a token, is at least that high, and grows with its texts, which would be
 * cut with a larger font, as in the components. Not one whose picture, or whose layer that fills
 * its height, has the height that the texts leave.
 */
internal fun PenpotScreenWriter.growsWithTexts(node: JsonObject): Boolean {
    if (node.string("type") != "frame" || !drawsText(node) { true }) return false
    return boardsOf(node).none { board ->
        hasFillingLayer(board) || board.objects("children").any(::fillsWithPicture)
    }
}

/** The boards that draw [node]: itself, or the mains of its component if it is a copy. */
internal fun PenpotScreenWriter.boardsOf(node: JsonObject): List<JsonObject> {
    val component: String = node.child("copy")?.string("component") ?: return listOf(node)
    return generator.mains[component].orEmpty()
}

/** [layer] is a picture without a height of its own, or a board that one fills. */
internal fun PenpotScreenWriter.fillsWithPicture(layer: JsonObject): Boolean {
    val hasHeight: Boolean = layer.child("appliedTokens")?.string("height") != null
    if (hasHeight || layer.string("layoutItemVSizing") == "auto") return false
    val isPicture: Boolean = layer.child("copy")?.string("group") == ImagesGroup || "image" in layer
    return isPicture || boardsOf(layer).any { it.objects("children").any(::fillsWithPicture) }
}

/** [layer] is as high as its board, by its sizing or by its constraints. */
internal fun PenpotScreenWriter.fillsHeight(layer: JsonObject): Boolean =
    layer.string("layoutItemVSizing") == "fill" ||
        layer.string("constraintsV") in setOf("topbottom", "scale")

/** [node] is higher than its token with its texts, and one of its layers fills it. */
internal fun PenpotScreenWriter.growsWithFill(node: JsonObject): Boolean =
    node.string("layoutItemVSizing").let { it == null || it == "fix" } &&
        node.child("appliedTokens")?.string("height") != null &&
        growsWithTexts(node) &&
        boardsOf(node).any { it.objects("children").any(::fillsHeight) }

/**
 * The row [node] is as high as its highest layer, and another one fills that height: without it
 * that layer would take all the height that the screen has left.
 */
internal fun PenpotScreenWriter.hugsFilledHeight(node: JsonObject): Boolean =
    node.string("layoutItemVSizing") == "auto" &&
        node.objects("children").any {
            it.flag("absolute") != true &&
                it.flag("hidden") != true &&
                it.string("layoutItemVSizing") == "fill"
        }

/** [node] draws a calendar, also inside a component. */
internal fun PenpotScreenWriter.drawsCalendar(node: JsonObject): Boolean {
    if (node.flag("hidden") == true) return false
    if (generator.apis[node.child("copy")?.string("component")]?.calendar != null) return true
    return boardsOf(node).any { it.objects("children").any(::drawsCalendar) }
}

/** The height that [layers], the content of a board, have, for the ones that fill it. */
internal fun PenpotScreenWriter.contentHeight(layers: List<JsonObject>): String {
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
 * …).fillMaxWidth()`. A `weight(1f)` is an exact size, which a maximum after it can't change, so a
 * layer that fills with a maximum is `weight(1f, fill = false).widthIn(max = …).fillMaxWidth()`.
 *
 * A board that wraps breaks its lines by the minimum sizes of the layers that fill it, as Penpot
 * does, not by their content, as a text that would be longer than its line: a layer that fills it
 * with a minimum and no maximum starts at that size, `width(min)`, and its `weight(1f)` grows it to
 * fill its line.
 */
internal fun PenpotScreenWriter.limited(
    node: JsonObject,
    horizontal: Boolean,
    parent: ScreenParent,
): List<String> {
    val size: String? = axis(node, horizontal, parent)
    val limits: ScreenLimits = limits(node, horizontal) ?: return listOfNotNull(size)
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
 * The minimum and maximum sizes of a layer along an axis, from their sizing tokens, as `widthIn(min
 * = SampleTheme.size.column)`, null without them. One without a token is a violation.
 */
internal fun PenpotScreenWriter.limits(node: JsonObject, horizontal: Boolean): ScreenLimits? {
    val name: String = node.string("name").orEmpty()
    val dimension: String = if (horizontal) "width" else "height"
    val axis: String = if (horizontal) "W" else "H"
    val values: Map<String, String> =
        listOf("min" to "minimum", "max" to "maximum")
            .mapNotNull { (bound, what) ->
                val key = "layoutItem${bound.replaceFirstChar(Char::uppercaseChar)}$axis"
                val value: Double = node.double(key)?.takeIf { it > 0.0 } ?: return@mapNotNull null
                val token: String? = node.child("appliedTokens")?.string(key)
                if (token == null) {
                    problem(
                        PenpotScreenRule.Sizes,
                        "`$name`: its $what $dimension ${value.format()} has no token: ${generator.hints.apply(PenpotTokenHints.Kind.Size, value)}",
                    )
                    return@mapNotNull null
                }
                token(token, "the $what $dimension of `$name`")?.let { bound to it }
            }
            .toMap()
    if (values.isEmpty()) return null
    val function: String = if (horizontal) "widthIn" else "heightIn"
    return ScreenLimits(function, min = values["min"], max = values["max"])
}

internal fun PenpotScreenWriter.axis(
    node: JsonObject,
    horizontal: Boolean,
    parent: ScreenParent,
): String? {
    val name: String = node.string("name").orEmpty()
    val sizing: String =
        node.string(if (horizontal) "layoutItemHSizing" else "layoutItemVSizing") ?: "fix"
    val dimension: String = if (horizontal) "width" else "height"
    // It hugs its content, up to what the other layers of its row leave
    if (horizontal && parent == ScreenParent.Row && node in yieldingLayers) return Shrink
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
    aspectRatio(node, horizontal)?.let {
        return it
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
            "`${copy.string("component")}` is ${main.format()}: use that size, hug, fill or ${generator.hints.apply(PenpotTokenHints.Kind.Size, value, to = "its $dimension")}"
        else
            "make it fill, hug or ${generator.hints.apply(PenpotTokenHints.Kind.Size, value, to = "its $dimension")}"
    problem(PenpotScreenRule.Sizes, "`$name`: $dimension ${value.format()} is fixed: $fix")
    return null
}

/**
 * The component of [copy] leaves its size along one axis to the layout it is in: a main of it is
 * fixed there without a sizing token nor limits, so its composable doesn't have that size, and a
 * copy that keeps it has to say it, as the components do. Along the height, only the mains whose
 * height is their caller's are, the ones that spread their layers or have a layer that fills it; a
 * component written by hand has no size of Penpot along any axis. The icons and the images are
 * sized by their own drawings, and the official components of Material 3, marked with `@material`,
 * by Material.
 */
internal fun PenpotScreenWriter.leavesSize(copy: JsonObject, horizontal: Boolean): Boolean {
    val component: String = copy.string("component") ?: return false
    if (copy.string("group") in setOf(IconsGroup, ImagesGroup)) return false
    val isHandWritten: Boolean = component in generator.handWritten
    val variants: List<JsonObject> = generator.mains[component].orEmpty()
    val isMaterial: Boolean = variants.any { main ->
        PenpotMarks(main.child("copy")?.string("annotation"), generator.customMarks).material !=
            null
    }
    if (isMaterial) return false
    return variants.any { main ->
        isFixedWithoutToken(main, horizontal) &&
            (isHandWritten || horizontal || spreadsLayers(main) || hasFillingLayer(main))
    }
}

/** [node] is fixed along one axis without a sizing token, a minimum or a maximum. */
internal fun PenpotScreenWriter.isFixedWithoutToken(
    node: JsonObject,
    horizontal: Boolean,
): Boolean {
    val sizing: String =
        node.string(if (horizontal) "layoutItemHSizing" else "layoutItemVSizing") ?: "fix"
    val dimension: String = if (horizontal) "width" else "height"
    val axis: String = if (horizontal) "W" else "H"
    val hasLimits: Boolean =
        listOf("Min", "Max").any { bound ->
            (node.double("layoutItem$bound$axis") ?: 0.0) > 0.0
        }
    return sizing == "fix" && node.child("appliedTokens")?.string(dimension) == null && !hasLimits
}

/** A column that spreads its layers with `space-between`: its height is its caller's. */
internal fun PenpotScreenWriter.spreadsLayers(node: JsonObject): Boolean =
    node.string("layout") == "flex" &&
        node.string("layoutJustifyContent") == "space-between" &&
        node.string("layoutFlexDir") == "column"

/** A column with a layer that fills its height: its height is its caller's. */
internal fun PenpotScreenWriter.hasFillingLayer(node: JsonObject): Boolean =
    node.string("layout") == "flex" &&
        node.string("layoutWrapType") != "wrap" &&
        node.string("layoutFlexDir") == "column" &&
        node.objects("children").any { layer ->
            layer.flag("absolute") != true && layer.string("layoutItemVSizing") == "fill"
        }

/**
 * The names of the layers from the board that is drawing down to [node], as `content › card`, or
 * its own name if it isn't one of its layers.
 */
internal fun PenpotScreenWriter.layerPath(node: JsonObject): String =
    "`${layersDownTo(node).joinToString(" › ") { it.string("name").orEmpty() }}`"

/** The layers from the board that is drawing, out of it, down to [node]. */
internal fun PenpotScreenWriter.layersDownTo(node: JsonObject): List<JsonObject> {
    fun find(layer: JsonObject, path: List<JsonObject>): List<JsonObject>? {
        val here: List<JsonObject> = path + layer
        if (layer === node) return here
        return layer.objects("children").firstNotNullOfOrNull { find(it, here) }
    }
    return currentBoard?.let { board -> find(board, emptyList())?.drop(1) } ?: listOf(node)
}

internal fun PenpotScreenWriter.alignSelf(node: JsonObject, parent: ScreenParent): List<String> {
    if (parent == ScreenParent.Box) return emptyList()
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
