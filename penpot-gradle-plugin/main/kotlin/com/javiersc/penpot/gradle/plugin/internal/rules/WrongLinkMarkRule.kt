package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenLinks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.said
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** The mark of a link in the name of a layer can be followed. */
internal object WrongLinkMarkRule : PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation> {

    override val id: String = "wrong-link-mark"

    override fun check(subject: PenpotBoardLinksSubject): List<PenpotScreenViolation> {
        val found: MutableList<PenpotScreenViolation> = mutableListOf()
        visitLayers(subject.root) { node: JsonObject, here: List<String> ->
            val told: MutableSet<String> = mutableSetOf()
            node.objects("interactions").forEach { interaction ->
                val problem: String? = interaction.string(PenpotScreenLinks.ProblemKey)
                // The marks that contradict each other have the same words, and are said once
                if (problem != null && told.add(problem)) {
                    found +=
                        PenpotScreenViolation(
                            subject.board,
                            PenpotScreenRule.Links,
                            "`${here.drop(1).joinToString(" › ")}` has `${PenpotScreenLinks.markOf(interaction)?.let(PenpotMarks::said)}`, which $problem",
                            layer = here.drop(1),
                        )
                }
            }
        }
        return found
    }
}
