package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotShape
import com.javiersc.penpot.gradle.plugin.internal.said

/** The text of each `@collapse` is next to an icon in a row, which is what is left without it. */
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
                    val mark: String = PenpotMarks.said(PenpotMarks.Collapse, layer)
                    val place: String =
                        if (subject.marks.collapse == layer) "the component has `$mark`"
                        else "a copy has `$mark`"
                    violation(
                        PenpotComponentRule.Annotations,
                        "$place, and there is no text `$layer` next to an icon in a row, which is " +
                            "what is left without it: draw the icon, or remove it",
                    )
                }
            }
        }
}
