package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The paints of a board: its shadow, from a shadow token, and its fill, from a color token, both
 * with the shape of its corners.
 */
internal fun PenpotScreenWriter.style(node: JsonObject): List<String> {
    val name: String = node.string("name").orEmpty()
    val tokens: JsonObject = node.child("appliedTokens").orEmptyObject()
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
                    "`$name` has a fill without a token: ${generator.hints.applyColor(node.string(PenpotLayerStyles.FillColorKey))}",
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
internal fun PenpotScreenWriter.clickBounds(board: JsonObject, shape: String?): String? {
    fun mayHaveClicks(node: JsonObject): Boolean =
        hasClicks(node) || hasLink(node) || node.objects("children").any(::mayHaveClicks)
    if (!isSeen(board) || board.objects("children").none(::mayHaveClicks)) return null
    return PenpotClickEffects.bounds(generator.theme.removeSuffix("Theme")) +
        "(${shape?.let { "shape = $it" }.orEmpty()})"
}

/** The stroke of a board inside its [shape], from its tokens, or the one of some sides. */
internal fun PenpotScreenWriter.border(node: JsonObject, shape: String?): String? {
    val name: String = node.string("name").orEmpty()
    val tokens: JsonObject = node.child("appliedTokens").orEmptyObject()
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
                        generator.hints.apply(PenpotTokenHints.Kind.Border, value),
                    )
            width?.let { "$side = $it" }
        }
    if (color == null || null in widths) return null
    usesSideBorder = true
    return "penpotScreenSideBorder(${(listOf("color = $color") + widths).joinToString()})"
}

/**
 * The shape of the corners of a board, from its radius tokens, as `RoundedCornerShape(topStart =
 * SampleTheme.radius.xl, topEnd = SampleTheme.radius.xl)`, null if it has none. A radius without a
 * token is a violation.
 */
internal fun PenpotScreenWriter.shape(node: JsonObject): String? {
    val name: String = node.string("name").orEmpty()
    val tokens: JsonObject = node.child("appliedTokens").orEmptyObject()
    val corners: List<String?> = RadiusCorners.map { (key, corner) ->
        val token: String? = tokens.string(key)
        when {
            token != null -> token(token, "the $corner radius of `$name`")
            (node.double(key) ?: 0.0) != 0.0 -> {
                problem(
                    PenpotScreenRule.Tokens,
                    "`$name`: its $corner radius is ${node.double(key)!!.format()} without a token: ${generator.hints.apply(PenpotTokenHints.Kind.Radius, node.double(key))}",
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
internal fun PenpotScreenWriter.boardGlow(node: JsonObject): String? {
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
            "`$name` is `${written(PenpotMarks.Glow, glow.value)}`, and it doesn't have one picture: say it in the picture that glows, with its shadow, or remove it",
        )
        return null
    }
    val painter: String = drawing(picture, "`${picture.string("name")}`") ?: return null
    return glow(node, glow, painter, shape(node), crops = true)
}

/**
 * The [glow] behind the picture [painter], with the drop shadows of [node], whose color is the one
 * of the picture: see [PenpotPictureGlow].
 */
internal fun PenpotScreenWriter.glow(
    node: JsonObject,
    glow: PenpotGlow,
    painter: String,
    shape: String?,
    crops: Boolean,
): String? {
    val shadows: List<PenpotShadow> = node.objects(PenpotPictureGlow.ShadowsKey).map(::PenpotShadow)
    val token: String? = node.child("appliedTokens")?.string("shadow")
    if (shadows.isEmpty() && token == null) {
        problem(
            PenpotScreenRule.Marks,
            "`${node.string("name")}` is `${written(PenpotMarks.Glow, glow.value)}`, and it has no drop shadow, which gives the glow its offset, blur and opacity: add one to it, or remove it",
        )
        return null
    }
    imports += "androidx.compose.ui.graphics.shadow.Shadow"
    val drawn: String =
        if (token != null) {
            val value: String =
                token(token, "the shadow of `${node.string("name")}`") ?: return null
            if ((generator.shadowLayers[token] ?: 1) > 1) "$value.drop" else "listOf($value)"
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
    sharedFiles += PenpotSharedFile.PictureGlow
    return "${PenpotPictureGlow.Function}(image = $painter, shape = $outline, " +
        "shadows = $drawn, reflects = ${glow == PenpotGlow.Reflection}, crops = $crops)"
}

/** The drop shadow of a board, from a shadow token, drawn with its [shape]. */
internal fun PenpotScreenWriter.shadow(node: JsonObject, shape: String?): String? {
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
    if ((generator.shadowLayers[token] ?: 1) > 1) return shadows("drop", "$shadow.drop", shape)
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
internal fun PenpotScreenWriter.innerShadows(node: JsonObject, shape: String?): String? {
    val token: String = node.child("appliedTokens")?.string("shadow") ?: return null
    if ((generator.shadowLayers[token] ?: 1) <= 1) return null
    // A token that the theme doesn't have is already a violation of [shadow]
    val shadow: String = token(token, "the shadow of `${node.string("name")}`") ?: return null
    return shadows("inner", "$shadow.inner", shape)
}

/** Draws the [shadows] of a [kind], `drop` or `inner`, as Penpot: the first one on top. */
internal fun PenpotScreenWriter.shadows(kind: String, shadows: String, shape: String?): String {
    imports += "androidx.compose.ui.draw.${kind}Shadow"
    imports += "androidx.compose.ui.graphics.shadow.Shadow"
    if (shape == null) imports += "androidx.compose.ui.graphics.RectangleShape"
    return "then($shadows.asReversed().fold<Shadow, Modifier>(Modifier) { modifier, shadow -> " +
        "modifier.${kind}Shadow(shape = ${shape ?: "RectangleShape"}, shadow = shadow) })"
}

/** The padding of [node], only the sides [keys] of [ScreenPaddingSides]. */
internal fun PenpotScreenWriter.padding(
    node: JsonObject,
    keys: Set<String> = ScreenPaddingSides.keys,
): List<String> {
    val padding: JsonObject = node.child("layoutPadding") ?: return emptyList()
    val sides: Map<String, String> = ScreenPaddingSides.filterKeys { it in keys }
    val values: List<String> = sides.mapNotNull { (key, side) ->
        spacing(node, key, padding.double(key), "its $side padding")?.let { "$side = $it" }
    }
    if (values.isEmpty()) return emptyList()
    imports += "androidx.compose.foundation.layout.padding"
    return listOf("padding(${values.joinToString()})")
}

/** The padding of a copy as the argument of its component. */
internal fun PenpotScreenWriter.paddingValues(node: JsonObject): String {
    imports += "androidx.compose.foundation.layout.PaddingValues"
    val padding: JsonObject? = node.child("layoutPadding")
    val values: List<String> = ScreenPaddingSides.mapNotNull { (key, side) ->
        spacing(node, key, padding?.double(key), "its $side padding")?.let { "$side = $it" }
    }
    if (values.isNotEmpty()) return "PaddingValues(${values.joinToString()})"
    imports += "androidx.compose.ui.unit.dp"
    return "PaddingValues(0.dp)"
}

/** The first modifiers of [node]: the one of its part of the screen, and its margins. */
internal fun PenpotScreenWriter.margins(node: JsonObject): List<String> {
    val part: List<String> = listOfNotNull(partModifier)
    partModifier = null
    return part + marginPadding(node)
}

internal fun PenpotScreenWriter.marginPadding(node: JsonObject): List<String> {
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
internal fun PenpotScreenWriter.spacing(
    node: JsonObject,
    key: String,
    value: Double?,
    what: String,
): String? {
    val token: String? = node.child("appliedTokens")?.string(key)
    if (token != null) return token(token, "$what of `${node.string("name")}`")
    if ((value ?: 0.0) != 0.0) {
        problem(
            PenpotScreenRule.Tokens,
            "`${node.string("name")}`: $what is ${value!!.format()} without a token: ${generator.hints.apply(PenpotTokenHints.Kind.Spacing, value)}",
        )
    }
    return null
}

internal fun PenpotScreenWriter.gap(node: JsonObject, vertical: Boolean): String? {
    val key: String = if (vertical) "rowGap" else "columnGap"
    return spacing(node, key, node.child("layoutGap")?.double(key), "its gap")
}

/**
 * An [arrangement] that spreads the layers, with the [gap] as the minimum space between them, as in
 * Penpot and in the components: Compose's ones have none, so a layer that fills the rest, or a long
 * text, would touch the next one.
 */
internal fun PenpotScreenWriter.spread(arrangement: String, gap: String?): String {
    if (gap == null) return arrangement
    usesMinimumGap = true
    return "PenpotScreenMinimumGap($arrangement, $gap)"
}

/**
 * The arrangement of the layers of a board along its flow, and their alignment across it. One that
 * [wraps] its layers, a flow row or column, also spaces its lines with its other gap, and aligns
 * the layers of each line.
 */
internal fun PenpotScreenWriter.arrangement(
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
    fun alignment(name: String): String =
        "Alignment.$name".also { imports += PenpotComponentImports.Alignment }
    val main: String? =
        when (justify) {
            "start" -> gap?.let { "Arrangement.spacedBy($it)" }
            "center" ->
                gap?.let { "Arrangement.spacedBy($it, ${alignment(center)})" }
                    ?: "Arrangement.Center"
            "end" ->
                gap?.let { "Arrangement.spacedBy($it, ${alignment(end)})" } ?: "Arrangement.$end"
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
            "center" -> alignment(if (vertical) "CenterHorizontally" else "CenterVertically")
            "end" -> alignment(if (vertical) "End" else "Bottom")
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
    if (main != null || lines != null) imports += "androidx.compose.foundation.layout.Arrangement"
    return arguments
}

/** If the layers in the flow of [node] have the [sizing] across it, as `fill`. */
internal fun PenpotScreenWriter.areAcross(
    node: JsonObject,
    vertical: Boolean,
    sizing: String,
): Boolean =
    node
        .objects("children")
        .filter { it.flag("absolute") != true }
        .all {
            it.string(if (vertical) "layoutItemHSizing" else "layoutItemVSizing") == sizing
        }
