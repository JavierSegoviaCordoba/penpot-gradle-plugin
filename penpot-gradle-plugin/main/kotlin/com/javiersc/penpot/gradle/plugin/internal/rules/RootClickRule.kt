package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** A click drawn on the root board needs `@clickable`. */
internal object RootClickRule : PenpotComponentCheck {

    override val id: String = "root-click"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val clicked: Boolean =
                subject.component.variants.any {
                    "click" in it.root.interactions && it.marks.clickable == null
                }
            if (clicked) {
                violation(
                    PenpotComponentRule.Annotations,
                    "the root board has a click interaction, and the component isn't clickable: add " +
                        "the line `@clickable`, or `@clickable: button`, to its annotation, or " +
                        "remove the interaction",
                )
            }
        }
}
