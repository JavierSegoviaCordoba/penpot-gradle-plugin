package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickLink
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickMark

/** A click of the boards of a screen, with what answers it in each width. */
internal class PenpotClickSubject(
    val screen: String,
    /** The layers down to what is clicked. */
    val layers: List<String>,
    /** The widths of the boards with the click. */
    val clickWidths: Set<String>,
    val links: Map<String, PenpotClickLink>,
    /** The marks that say what it does instead of a link, by width. */
    val markers: Map<String, PenpotClickMark>,
    /** It has marks, right or wrong: a wrong one is told where it is read. */
    val hasMarks: Boolean,
    /** It is the one of a radio, a checkbox or a switch, which needs no destination. */
    val isChoice: Boolean,
    /** The design has overlays. */
    val hasOverlays: Boolean,
) {
    val where: String = "`${layers.joinToString(" › ")}`"

    /** Nothing says what it does, and it has to. */
    val isUnanswered: Boolean
        get() = markers.isEmpty() && links.isEmpty() && !isChoice

    fun widths(of: Collection<String>): String = of.joinToString(" and ") { "`[$it]`" }
}
