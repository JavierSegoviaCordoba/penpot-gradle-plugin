package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** The variants of `@focused`, `@error` and `@scaled` are there and can be told apart. */
internal object DrawnStatesRule : PenpotComponentCheck {

    override val id: String = "drawn-states"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.drawnStates.problems.forEach {
                violation(PenpotComponentRule.Annotations, it)
            }
        }
}
