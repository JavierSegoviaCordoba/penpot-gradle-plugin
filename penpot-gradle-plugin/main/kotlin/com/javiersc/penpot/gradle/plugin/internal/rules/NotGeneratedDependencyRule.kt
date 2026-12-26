package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** What a component draws is generated too. */
internal object NotGeneratedDependencyRule :
    PenpotRule<PenpotResultSubject, PenpotComponentViolation> {

    override val id: String = "not-generated-dependency"

    override val stopsTheRest: Boolean = true

    override fun check(subject: PenpotResultSubject): List<PenpotComponentViolation> {
        val missing: Set<String> = subject.uses - subject.valid
        if (missing.isEmpty()) return emptyList()
        return listOf(
            PenpotComponentViolation(
                component = subject.component,
                rule = PenpotComponentRule.Layers,
                message =
                    "it draws ${missing.joinToString { "`$it`" }}, which is not generated: " +
                        "fix its violations, or include it",
                cause = missing.first().takeIf { missing.all(subject.failed::contains) },
            )
        )
    }
}
