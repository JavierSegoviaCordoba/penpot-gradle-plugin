package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/**
 * A component whose shadow has the color of its picture has a shadow or a gradient that takes the
 * color.
 */
internal object ShadowFromImageRule :
    PenpotRule<PenpotDrawnComponentSubject, PenpotComponentViolation> {

    override val id: String = "shadow-from-image"

    override fun check(subject: PenpotDrawnComponentSubject): List<PenpotComponentViolation> {
        if (!subject.component.facts.hasShadowOfPicture || subject.usesImageColor)
            return emptyList()
        return listOf(
            subject.component.violation(
                PenpotComponentRule.Blueprint,
                "the component has `effects.glow: shadow`, and " +
                    "the component has no drop shadow nor gradient: add one, in the color of " +
                    "an example photo, or remove it",
            )
        )
    }
}
