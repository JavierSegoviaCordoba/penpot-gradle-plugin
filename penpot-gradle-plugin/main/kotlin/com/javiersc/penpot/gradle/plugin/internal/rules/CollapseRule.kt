package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape

/** Each text that a row hides is next to an icon in a row, which is what is left without it. */
internal object CollapseRule : PenpotComponentCheck {

    override val id: String = "collapse"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            fun rows(shape: PenpotShape): List<PenpotShape> =
                (if (shape.hasFlow && shape.flexDirection == "row") listOf(shape)
                else emptyList()) + shape.children.flatMap(::rows)
            subject.collapsedTexts.forEach { layer ->
                val isNextToIcon: Boolean =
                    subject.component.variants.any { variant ->
                        rows(variant.root).any { row -> subject.hasIconNextTo(row, layer) }
                    }
                if (!isNextToIcon) {
                    val written: String = PenpotFact.Collapses(layer).said
                    val place: String =
                        if (subject.facts.collapses == layer) "the component has `$written`"
                        else "a copy has `$written`"
                    violation(
                        PenpotComponentRule.Blueprint,
                        "$place, and there is no text `$layer` next to an icon in a row, which is " +
                            "what is left without it: draw the icon, or remove it",
                    )
                }
            }
        }
}
