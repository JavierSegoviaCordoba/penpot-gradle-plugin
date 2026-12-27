package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.InteractionStates
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotDrawnStates
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant
import com.javiersc.penpot.gradle.plugin.internal.said

/** Variants are visual: pressed, hover and focus are what Compose does. */
internal object InteractionStateRule : PenpotComponentCheck {

    override val id: String = "interaction-state"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val variants: List<PenpotVariant> = subject.component.variants
            if (subject.namesSeveralComponents) return@findings
            variants.forEach { variant ->
                variant.properties.forEach { (property, value) ->
                    val isFocused: Boolean =
                        value.trim().equals(PenpotDrawnStates.Focused, ignoreCase = true)
                    // With the mark, what is wrong is what [PenpotDrawnStates.problems] says
                    val isMarked: Boolean =
                        isFocused &&
                            subject.marks.focused &&
                            subject.drawnStates.problems.isNotEmpty()
                    if (value.trim().lowercase() in InteractionStates && !isMarked) {
                        val isField: Boolean = subject.marks.textField != null && isFocused
                        val fix: String =
                            if (isField) {
                                "add `${PenpotMarks.said(PenpotMarks.Focused)}` to the " +
                                    "component, so the field draws it, or remove it"
                            } else {
                                "remove it"
                            }
                        violation(
                            PenpotComponentRule.Variants,
                            "the variant `$property=$value` is an interaction state: Compose " +
                                "handles pressed, hover and focus, $fix",
                        )
                    }
                }
            }
        }
}
