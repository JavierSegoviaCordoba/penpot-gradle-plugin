package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** Components with one name are variants of one component. */
internal object RepeatedComponentRule : PenpotComponentCheck {

    override val id: String = "repeated-component-name"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            if (subject.namesSeveralComponents) {
                violation(
                    PenpotComponentRule.Names,
                    "${subject.component.variants.size} components have this name: rename them, or " +
                        "make them variants of one component",
                )
            }
        }
}
