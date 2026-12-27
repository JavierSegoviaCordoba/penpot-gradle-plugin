package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField
import com.javiersc.penpot.gradle.plugin.internal.said

/** The states of a code are the ones of its cells. */
internal object CodeFieldStatesRule : PenpotComponentCheck {

    override val id: String = "code-field-states"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            if (
                subject.marks.textField == PenpotTextField.Code && subject.drawnStates.api() != null
            ) {
                violation(
                    PenpotComponentRule.Annotations,
                    "it is a `${PenpotMarks.said(PenpotMarks.TextField, subject.marks.textField.value)}`, " +
                        "whose cells have its states: remove " +
                        "`${PenpotMarks.said(PenpotMarks.Focused)}` and " +
                        "`${PenpotMarks.said(PenpotMarks.Error)}`",
                )
            }
        }
}
