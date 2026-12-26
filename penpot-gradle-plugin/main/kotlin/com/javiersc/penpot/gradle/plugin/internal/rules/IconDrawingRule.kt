package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** The variants of an icon with one name have one drawing. */
internal object IconDrawingRule : PenpotRule<PenpotIconSubject, PenpotComponentViolation> {

    override val id: String = "icon-drawing"

    override fun check(subject: PenpotIconSubject): List<PenpotComponentViolation> {
        if (subject.variants.size <= 1) return emptyList()
        val variants: String = subject.variants.joinToString(" and ") { "`$it`" }
        return listOf(
            PenpotComponentViolation(
                subject.label,
                PenpotComponentRule.Icons,
                "the variants $variants have different drawings, and an icon has one: " +
                    "give each one its name in the property " +
                    "`${subject.nameProperty}`, or the same drawing",
            )
        )
    }
}
