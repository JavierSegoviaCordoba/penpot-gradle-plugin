package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/**
 * The content of a component that isn't generated isn't checked, but nobody would read what is
 * wrong in what it says.
 */
internal object SkippedComponentFactsRule : PenpotRule<PenpotComponent, PenpotComponentViolation> {

    override val id: String = "skipped-component-facts"

    override fun check(subject: PenpotComponent): List<PenpotComponentViolation> =
        ComponentFactsRule.of(subject.name, subject)
}
