package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField

/**
 * The states of a code are the ones of its cells, which have no cursor nor arrows: what the other
 * fields say of themselves isn't for it.
 */
internal object CodeFieldStatesRule : PenpotComponentCheck {

    override val id: String = "code-field-states"

    /** The rules of the states would ask to draw what this one asks to remove. */
    override val stopsTheRest: Boolean = true

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val facts: PenpotFacts = subject.facts
            if (facts.textField != PenpotTextField.Code) return@findings
            val said: List<String> =
                (listOfNotNull(facts.focused, facts.error) +
                        listOfNotNull(PenpotFact.SelectsAll.takeIf { facts.selectsAll }) +
                        facts.keys.map(PenpotFact::Key))
                    .map { "`${it.said}`" }
            if (said.isEmpty()) return@findings
            violation(
                PenpotComponentRule.Blueprint,
                "it is a `${PenpotFact.Field(PenpotTextField.Code).said}`, whose cells have " +
                    "its states and its keys: remove ${said.joinToString(" and ")}",
            )
        }
}
