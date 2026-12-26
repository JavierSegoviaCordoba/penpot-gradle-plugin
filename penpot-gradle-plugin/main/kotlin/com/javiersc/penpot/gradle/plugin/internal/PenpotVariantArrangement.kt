package com.javiersc.penpot.gradle.plugin.internal

internal fun PenpotVariantWriter.arrangement(shape: PenpotShape, isRow: Boolean): Arg? {
    val gapKey: String = if (isRow) "columnGap" else "rowGap"
    val gapValue: Double = shape.gap[gapKey] ?: 0.0
    val designGap: String? =
        if (!shape.isSet(gapKey, gapValue)) null
        else
            tokenReference(shape, shape.tokens[gapKey], PenpotTokenKind.Dp, gapKey) {
                "${shape.prefix()}the gap ${gapValue.designNumber()} has no token: " +
                    generator.hints.apply(PenpotTokenHints.Kind.Spacing, gapValue)
            } ?: return null
    // The root of a component that takes its spacing spaces its layers by it
    val gap: String? =
        if (shape === variant.root && writing.style.spacing != null) {
            styleDefault("spacing") {
                designGap ?: "0.dp".also { writing.imports += PenpotComponentImports.Dp }
            }
            "spacing"
        } else {
            styleParameter(shape, PenpotLayerStyle.Spacing)?.let {
                if (designGap == null) writing.imports += PenpotComponentImports.Dp
                "$it ?: ${designGap ?: "0.dp"}"
            } ?: designGap
        }
    if (gap != null && !shape.justifyContent.startsWith("space")) flowGaps[shape] = gap
    if (isEqualRow(shape, isRow)) return equalShares(gap)
    val argument: String = if (isRow) "horizontalArrangement" else "verticalArrangement"
    val value: String? =
        when (shape.justifyContent) {
            "start" -> gap?.let { "Arrangement.spacedBy($it)" }
            "center" ->
                if (gap == null) "Arrangement.Center"
                else {
                    val alignment: String =
                        if (isRow) "Alignment.CenterHorizontally" else "Alignment.CenterVertically"
                    writing.imports += PenpotComponentImports.Alignment
                    "Arrangement.spacedBy($gap, $alignment)"
                }
            "end" ->
                if (gap == null) if (isRow) "Arrangement.End" else "Arrangement.Bottom"
                else {
                    writing.imports += PenpotComponentImports.Alignment
                    "Arrangement.spacedBy($gap, ${if (isRow) "Alignment.End" else "Alignment.Bottom"})"
                }
            "space-between" -> spread("Arrangement.SpaceBetween", gap)
            "space-around" -> spread("Arrangement.SpaceAround", gap)
            "space-evenly" -> spread("Arrangement.SpaceEvenly", gap)
            else -> {
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}justify `${shape.justifyContent}` is not " +
                        "supported: use start, center, end or a space between, " +
                        "around or evenly",
                )
                null
            }
        }
    if (value == null) return null
    writing.imports += PenpotComponentImports.Arrangement
    return Arg(argument, value)
}

/**
 * If the layers of the row [shape] share all of its width, in more than two parts, with nothing
 * that a `Row` has and the layout of the shares doesn't: a layer aligned on its own, or a list
 * whose items get their width from the code that calls it.
 */
internal fun PenpotVariantWriter.isEqualRow(shape: PenpotShape, isRow: Boolean): Boolean {
    if (!isRow || shape.justifyContent != "start" || shape.wrap == "wrap") return false
    val layers: List<PenpotShape> = shape.children.filterNot { it.isAbsolute || it.isHidden }
    val isSizedList: Boolean =
        shape.name.trim().endsWith(ListMark) &&
            shape.children.none { it.horizontalSizing == "fix" } &&
            PenpotSizedList(writing.component.name, shape.name.trim()) in generator.screenSizedLists
    return layers.size > 2 &&
        !isSizedList &&
        layers.all {
            it.horizontalSizing == "fill" &&
                it.maxWidth == null &&
                it.alignSelf !in setOf("start", "center", "end") &&
                kotlin.math.abs(it.width - layers.first().width) < 0.1
        }
}

/** The row of the layers with equal shares, which is a function of this file. */
internal fun PenpotVariantWriter.equalSharesRow(): String =
    "${writing.functionName}${EqualSharesClass}Row"

/** The arguments of the row of the layers with equal shares, with the [gap] between them. */
internal fun PenpotVariantWriter.equalShares(gap: String?): Arg {
    if (gap == null) writing.imports += PenpotComponentImports.Dp
    writing.imports += EqualSharesImports
    writing.helpers +=
        EqualShares.replace(EqualSharesClass, "${writing.functionName}$EqualSharesClass")
    return Arg("spacing", gap ?: "0.dp")
}

/**
 * An [arrangement] that spreads the layers, with the [gap] as the minimum space between them, as in
 * Penpot: Compose's ones have none, so a layer that fills the rest, or a long text, would touch the
 * next one.
 */
internal fun PenpotVariantWriter.spread(arrangement: String, gap: String?): String {
    if (gap == null) return arrangement
    writing.imports += MinimumGapImports
    // A class of each file, as private classes of a package can't share a name
    val gapClass = "${writing.functionName}$MinimumGapClass"
    writing.helpers += MinimumGap.replace(MinimumGapClass, gapClass)
    return "$gapClass($arrangement, $gap)"
}

/** The gap between the lines of a flex layout that wraps. */
internal fun PenpotVariantWriter.crossArrangement(shape: PenpotShape, isRow: Boolean): Arg? {
    val gapKey: String = if (isRow) "rowGap" else "columnGap"
    val gapValue: Double = shape.gap[gapKey] ?: 0.0
    if (!shape.isSet(gapKey, gapValue)) return null
    val gap: String =
        tokenReference(shape, shape.tokens[gapKey], PenpotTokenKind.Dp, gapKey) {
            "${shape.prefix()}the gap ${gapValue.designNumber()} has no token: " +
                generator.hints.apply(PenpotTokenHints.Kind.Spacing, gapValue)
        } ?: return null
    writing.imports += PenpotComponentImports.Arrangement
    // Penpot stretches the lines to the board, so its layers are at its end or center
    val sizing: String? = if (isRow) shape.verticalSizing else shape.horizontalSizing
    val side: String? =
        when (shape.alignItems.takeIf { sizing != PenpotItemSizes.Hug }) {
            "end" -> if (isRow) "Alignment.Bottom" else "Alignment.End"
            "center" -> if (isRow) "Alignment.CenterVertically" else "Alignment.CenterHorizontally"
            else -> null
        }
    if (side != null) writing.imports += PenpotComponentImports.Alignment
    return Arg(
        if (isRow) "verticalArrangement" else "horizontalArrangement",
        "Arrangement.spacedBy(${listOfNotNull(gap, side).joinToString()})",
    )
}

internal fun PenpotVariantWriter.alignment(shape: PenpotShape, isRow: Boolean): Arg? {
    val value: String =
        when (shape.alignItems) {
            "start" -> return null
            "center" -> if (isRow) "Alignment.CenterVertically" else "Alignment.CenterHorizontally"
            "end" -> if (isRow) "Alignment.Bottom" else "Alignment.End"
            else -> {
                // Each layer already fills the board, so nothing is left to stretch
                val parent: Parent = if (isRow) Parent.Row else Parent.Column
                val areFilled: Boolean =
                    shape.alignItems == "stretch" &&
                        shape.children
                            .filterNot { it.isAbsolute }
                            .all { fillsAxis(it, horizontal = !isRow, parent) }
                if (areFilled) return null
                problem(
                    PenpotComponentRule.Unsupported,
                    "${shape.prefix()}align items `${shape.alignItems}` is not " +
                        "supported: use fill on the layers instead",
                )
                return null
            }
        }
    writing.imports += PenpotComponentImports.Alignment
    return Arg(if (isRow) "verticalAlignment" else "horizontalAlignment", value)
}
