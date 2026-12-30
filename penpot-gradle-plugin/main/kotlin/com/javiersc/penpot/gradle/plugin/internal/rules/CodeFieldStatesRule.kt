package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField

/** The states of a code are the ones of its cells. */
internal object CodeFieldStatesRule : PenpotComponentCheck {

    override val id: String = "code-field-states"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            if (
                subject.facts.textField == PenpotTextField.Code && subject.drawnStates.api() != null
            ) {
                violation(
                    PenpotComponentRule.Blueprint,
                    "it is a `${PenpotFact.Field(PenpotTextField.Code).said}`, " +
                        "whose cells have its states: remove " +
                        "`field.focusedVariant` and " +
                        "`field.error`",
                )
            }
        }
}
