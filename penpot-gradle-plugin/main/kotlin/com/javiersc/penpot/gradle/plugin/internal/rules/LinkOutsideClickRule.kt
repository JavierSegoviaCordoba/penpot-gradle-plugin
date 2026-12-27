package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenLinks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.said
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** A link is in a layer that a copy clicks, or it goes nowhere. */
internal object LinkOutsideClickRule : PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation> {

    override val id: String = "link-outside-click"

    override fun check(subject: PenpotBoardLinksSubject): List<PenpotScreenViolation> {
        val found: MutableList<PenpotScreenViolation> = mutableListOf()
        visitLayers(subject.root) { node: JsonObject, here: List<String> ->
            if (node !in subject.consumed) {
                node
                    .objects("interactions")
                    .filter { it.string(PenpotScreenLinks.ProblemKey) == null }
                    .forEach { found += violation(subject, it, here.drop(1)) }
            }
        }
        return found
    }

    private fun violation(
        subject: PenpotBoardLinksSubject,
        interaction: JsonObject,
        layers: List<String>,
    ): PenpotScreenViolation {
        val what: String =
            when {
                interaction.string("event") != null ->
                    "a `${interaction.string("event")}` interaction"
                interaction.string(PenpotScreenLinks.MarkKey) != null &&
                    interaction.string("action") in PenpotScreenLinks.Markers ->
                    "`${PenpotScreenLinks.markOf(interaction)?.let(PenpotMarks::said)}`"
                else -> "a link to ${interaction.string("screen")?.let { "`$it`" } ?: "back"}"
            }
        return PenpotScreenViolation(
            subject.board,
            PenpotScreenRule.Links,
            "`${layers.joinToString(" › ")}` has $what, but it isn't a click of a copy, so it " +
                "goes nowhere: say `click` in the layer of its component, " +
                "or remove the link",
            layer = layers,
        )
    }
}
