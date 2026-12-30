package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** The name of a component is a valid name of a composable. */
internal object NameRule : PenpotComponentCheck {

    override val id: String = "component-name"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            when {
                subject.functionName.isEmpty() ->
                    violation(
                        PenpotComponentRule.Names,
                        "the name `${subject.component.name}` has no letters: rename it",
                    )
                subject.functionName.first().isDigit() ->
                    violation(
                        PenpotComponentRule.Names,
                        "`${subject.functionName}` starts with a number: rename it in Penpot",
                    )
            }
        }
}
