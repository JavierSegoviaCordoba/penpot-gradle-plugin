package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.InteractionStates
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotTextField
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant

/** Variants are visual: pressed, hover and focus are what Compose does. */
internal object InteractionStateRule : PenpotComponentCheck {

    override val id: String = "interaction-state"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            val variants: List<PenpotVariant> = subject.component.variants
            if (subject.namesSeveralComponents) return@findings
            variants.forEach { variant ->
                variant.properties.forEach { (property, value) ->
                    val isFocused: Boolean = value.trim().equals("focused", ignoreCase = true)
                    // If the field says it, what is wrong is what [PenpotDrawnStates.problems] says
                    val isSaid: Boolean =
                        isFocused &&
                            subject.facts.focused != null &&
                            subject.drawnStates.problems.isNotEmpty()
                    if (value.trim().lowercase() in InteractionStates && !isSaid) {
                        // The cells of a code draw its focus
                        val isField: Boolean =
                            isFocused &&
                                subject.facts.textField != null &&
                                subject.facts.textField != PenpotTextField.Code
                        val fix: String =
                            if (isField) {
                                "add `field.focusedVariant` to the " +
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
