package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickMark
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/**
 * The marks of a click say the same in every width, and only the one that leaves the app has a
 * link, the one back.
 */
internal object ClickMarkRule : PenpotRule<PenpotClickSubject, PenpotScreenViolation> {

    override val id: String = "click-mark"

    override fun check(subject: PenpotClickSubject): List<PenpotScreenViolation> {
        val marker: PenpotClickMark = subject.markers.values.firstOrNull() ?: return emptyList()
        val markers: Map<String, PenpotClickMark> = subject.markers
        val other: List<String> = markers.filterValues { it != marker }.keys.toList()
        val bare: List<String> =
            subject.clickWidths.filter { it !in markers && it !in subject.links }
        val links: List<String> = subject.links.keys.toList()
        val message: String =
            when {
                other.isNotEmpty() ->
                    "has $marker in ${subject.widths(markers.filterValues { it == marker }.keys)} " +
                        "and does something else in ${subject.widths(other)}: say the same in every width"
                bare.isNotEmpty() ->
                    "has $marker only in ${subject.widths(markers.keys)}: say it in " +
                        "${subject.widths(bare)} too, or remove it"
                marker.kind != PenpotClickKind.External && links.isNotEmpty() ->
                    "has $marker in ${subject.widths(markers.keys)} and a link in " +
                        "${subject.widths(links)}: a click does one thing, so keep one"
                else -> return emptyList()
            }
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Navigation,
                "${subject.where} $message",
                layer = subject.layers,
            )
        )
    }
}
