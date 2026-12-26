package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickLink
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** The link of a click is the same in every board with the click, and goes to a screen. */
internal object LinkAcrossWidthsRule : PenpotRule<PenpotLinkSubject, PenpotScreenViolation> {

    override val id: String = "link-across-widths"

    override fun check(subject: PenpotLinkSubject): List<PenpotScreenViolation> {
        val message: String = problem(subject) ?: return emptyList()
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Links,
                "`${subject.layers.joinToString(" › ")}` $message",
                layer = subject.layers,
            )
        )
    }

    private fun problem(subject: PenpotLinkSubject): String? {
        val byWidth: Map<String, PenpotClickLink> = subject.byWidth
        val link: PenpotClickLink = byWidth.values.first()
        // Each board has its own links: a click linked in one board only is a mismatch
        val missing: List<String> = subject.clickWidths.filter { it !in byWidth }
        return when {
            byWidth.values.distinctBy { it.screen }.size > 1 -> {
                val links: String =
                    byWidth.entries.joinToString(" and ") { "${it.value} in `[${it.key}]`" }
                "links to $links: link both boards to the same screen"
            }
            missing.isNotEmpty() ->
                "links to $link only in ${byWidth.keys.joinToString(" ") { "`[$it]`" }}: link it " +
                    "in ${missing.joinToString(" ") { "`[$it]`" }} too, or remove the link"
            link.screen != null && link.screen !in subject.screens ->
                "links to ${PenpotOverlayKind.unnamed(link.screen)}"
            else -> null
        }
    }
}
