package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** Two components don't give the same composable. */
internal object SameComposableNameRule : PenpotRule<PenpotResultSubject, PenpotComponentViolation> {

    override val id: String = "same-composable-name"

    override fun check(subject: PenpotResultSubject): List<PenpotComponentViolation> {
        if (subject.namesakes.isEmpty()) return emptyList()
        val others: String = subject.namesakes.joinToString { "`$it`" }
        return listOf(
            PenpotComponentViolation(
                component = subject.component,
                rule = PenpotComponentRule.Names,
                message = "it is the composable `${subject.functionName}`, as $others: rename one",
            )
        )
    }
}
