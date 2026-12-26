package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** Collects what a rule finds in a component. */
internal class PenpotComponentFindings(private val subject: PenpotComponentSubject) {
    val found: MutableList<PenpotComponentViolation> = mutableListOf()

    fun violation(rule: PenpotComponentRule, message: String) {
        found += subject.violation(rule, message)
    }
}

/** The violations that [look] finds in the component. */
internal fun PenpotComponentSubject.findings(
    look: PenpotComponentFindings.() -> Unit
): List<PenpotComponentViolation> = PenpotComponentFindings(this).apply(look).found
