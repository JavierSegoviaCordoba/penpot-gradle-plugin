package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact

/** A component clicked as selected or not says both in its variants. */
internal object SelectionRule : PenpotComponentCheck {

    override val id: String = "selection"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val clickable: PenpotClickable = subject.facts.clickable ?: return@findings
            val needsSelection: Boolean = clickable.isSelectable || clickable.isToggleable
            if (needsSelection && !subject.saysSelection) {
                val written: String = PenpotFact.Click(clickable).said
                violation(
                    PenpotComponentRule.Blueprint,
                    "it is `$written`, which is selected or not, and no variant says it: add a " +
                        "variant property with the values `selected=yes` and `selected=no`, or " +
                        "another value of `click`",
                )
            }
        }
}
