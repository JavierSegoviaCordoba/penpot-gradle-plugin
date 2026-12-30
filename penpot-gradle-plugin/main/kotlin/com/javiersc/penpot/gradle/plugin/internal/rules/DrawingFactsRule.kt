package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact

/** An icon or an image can only be written by hand: it has no click nor text. */
internal object DrawingFactsRule : PenpotRule<PenpotDrawnComponent, PenpotComponentViolation> {

    override val id: String = "drawing-facts"

    override fun check(subject: PenpotDrawnComponent): List<PenpotComponentViolation> {
        return subject.drawings
            .flatMap { it.facts.all }
            .distinct()
            .map { fact ->
                if (fact is PenpotFact.Custom) {
                    "only some variants have `${fact.said}`: say it in every variant, or remove it"
                } else {
                    "the component has `${fact.said}`, which is for a component that isn't an " +
                        "icon nor an image: remove it"
                }
            }
            .map { PenpotComponentViolation(subject.name, PenpotComponentRule.Blueprint, it) }
    }
}
