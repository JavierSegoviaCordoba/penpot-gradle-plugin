package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** An icon has one color, the one of each copy. */
internal object IconColorRule : PenpotRule<PenpotIconSubject, PenpotComponentViolation> {

    override val id: String = "icon-color"

    override val stopsTheRest: Boolean = true

    override fun check(subject: PenpotIconSubject): List<PenpotComponentViolation> {
        if (subject.colors.isEmpty()) return emptyList()
        return listOf(
            PenpotComponentViolation(
                subject.label,
                PenpotComponentRule.Icons,
                "its drawing has the colors ${subject.colors.joinToString { "`$it`" }}, and an " +
                    "icon has one, which the code tints: move it to the group of the " +
                    "images, `${subject.imagesGroup}`, or use one color",
            )
        )
    }
}
