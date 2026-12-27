package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.said

/** Only a clickable component navigates. */
internal object NavigateRule : PenpotComponentCheck {

    override val id: String = "navigate-without-click"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val screen: String = subject.marks.navigate ?: return@findings
            if (subject.marks.clickable == null) {
                violation(
                    PenpotComponentRule.Annotations,
                    "it is `${PenpotMarks.said(PenpotMarks.Navigate, screen)}`, and the " +
                        "component isn't clickable: say its `click`, or say the link in " +
                        "the layer that is clicked",
                )
            }
        }
}
