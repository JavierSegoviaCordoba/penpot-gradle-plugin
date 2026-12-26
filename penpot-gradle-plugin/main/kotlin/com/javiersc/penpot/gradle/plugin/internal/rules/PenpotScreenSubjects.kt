package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentApi
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** The boards of one screen, or of one overlay, in every width. */
internal class PenpotScreenBoardsSubject(
    /** The screen, as its boards are grouped. */
    val name: String,
    val variants: List<JsonObject>,
) {
    /** The screen as its first board names it, which the faults of all its boards are of. */
    val reported: String = variants.first().string("screen").orEmpty()

    /** The boards of an overlay at a width that its kind doesn't have. */
    val misplaced: List<JsonObject> = variants.filter { variant ->
        val kind: PenpotOverlayKind? =
            PenpotOverlayKind.of(variant.string("screen").orEmpty())?.second
        kind != null && variant.string("width") !in kind.widths
    }

    /** The widths with several boards. */
    val duplicated: List<String> =
        variants.groupBy { it.string("width") }.filterValues { it.size > 1 }.keys.filterNotNull()
}

/** The component that is the notice of the screens under construction. */
internal class PenpotNoticeSubject(
    /** The components marked as the notice. */
    val notices: List<String>,
    /** Some screen is under construction. */
    val isUsed: Boolean,
    val apis: Map<String, PenpotComponentApi>,
    /** The components that aren't generated for their own violations. */
    val failed: Set<String>,
    val mains: Map<String, List<JsonObject>>,
)
