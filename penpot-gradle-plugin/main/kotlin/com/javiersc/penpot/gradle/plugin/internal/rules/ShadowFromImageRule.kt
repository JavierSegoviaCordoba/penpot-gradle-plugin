package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.said

/** `@shadow-from-image` has a shadow or a gradient that takes the color. */
internal object ShadowFromImageRule :
    PenpotRule<PenpotDrawnComponentSubject, PenpotComponentViolation> {

    override val id: String = "shadow-from-image"

    override fun check(subject: PenpotDrawnComponentSubject): List<PenpotComponentViolation> {
        if (!subject.component.marks.shadowFromImage || subject.usesImageColor) return emptyList()
        return listOf(
            subject.component.violation(
                PenpotComponentRule.Annotations,
                "the component has `${PenpotMarks.said(PenpotMarks.ShadowFromImage)}`, and " +
                    "the component has no drop shadow nor gradient: add one, in the color of " +
                    "an example photo, or remove it",
            )
        )
    }
}
