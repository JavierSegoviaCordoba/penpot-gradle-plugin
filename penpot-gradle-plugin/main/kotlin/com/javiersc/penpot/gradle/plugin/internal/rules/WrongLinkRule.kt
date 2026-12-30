package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenLinks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/** Where the click of a layer goes can be followed. */
internal object WrongLinkRule : PenpotRule<PenpotBoardLinksSubject, PenpotScreenViolation> {

    override val id: String = "wrong-link"

    override fun check(subject: PenpotBoardLinksSubject): List<PenpotScreenViolation> {
        val found: MutableList<PenpotScreenViolation> = mutableListOf()
        visitLayers(subject.root) { node: JsonObject, here: List<String> ->
            val told: MutableSet<String> = mutableSetOf()
            node.objects("interactions").forEach { interaction ->
                val problem: String? = interaction.string(PenpotScreenLinks.ProblemKey)
                // What contradicts itself has the same words, and is said once
                if (problem != null && told.add(problem)) {
                    found +=
                        PenpotScreenViolation(
                            subject.board,
                            PenpotScreenRule.Links,
                            "`${here.drop(1).joinToString(" › ")}` has `${PenpotScreenLinks.destination(interaction)?.said}`, which $problem",
                            layer = here.drop(1),
                        )
                }
            }
        }
        return found
    }
}
