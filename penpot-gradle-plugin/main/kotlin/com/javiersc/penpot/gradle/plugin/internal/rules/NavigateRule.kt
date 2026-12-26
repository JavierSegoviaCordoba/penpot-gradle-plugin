package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks

/** Only a clickable component navigates. */
internal object NavigateRule : PenpotComponentCheck {

    override val id: String = "navigate-without-click"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val screen: String = subject.marks.navigate ?: return@findings
            if (subject.marks.clickable == null) {
                violation(
                    PenpotComponentRule.Annotations,
                    "it is `${PenpotMarks.mark(PenpotMarks.Navigate, screen)}`, and the " +
                        "component isn't clickable: add the line `@clickable`, or " +
                        "`@clickable: button`, to its annotation, or write the link in the " +
                        "name of the layer that is clicked",
                )
            }
        }
}
