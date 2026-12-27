package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The ratio of a board, or of a copy of a component, with Penpot's proportion lock whose other axis
 * fills and this one is fixed without a token, as a cover that fills a column: its size follows the
 * one that it gets, as `fillMaxWidth().aspectRatio(796f / 318f)`. The components do the same: see
 * [aspectRatio] of their writer.
 */
internal fun PenpotScreenWriter.aspectRatio(node: JsonObject, horizontal: Boolean): String? {
    if (node.string("type") != "frame" || node.flag(ProportionLockKey) != true) return null
    if (!isFixedWithoutToken(node, horizontal)) return null
    val otherSizing: String? =
        node.string(if (horizontal) "layoutItemVSizing" else "layoutItemHSizing")
    if (otherSizing != "fill") return null
    val width: Double = node.double("width")?.takeIf { it > 0.0 } ?: return null
    val height: Double = node.double("height")?.takeIf { it > 0.0 } ?: return null
    imports += PenpotComponentImports.AspectRatio
    val ratio = "${width.designNumber()}f / ${height.designNumber()}f"
    return if (horizontal) "aspectRatio($ratio, matchHeightConstraintsFirst = true)"
    else "aspectRatio($ratio)"
}

/** Kept only when it is on: see [aspectRatio]. */
internal const val ProportionLockKey: String = "proportionLock"
