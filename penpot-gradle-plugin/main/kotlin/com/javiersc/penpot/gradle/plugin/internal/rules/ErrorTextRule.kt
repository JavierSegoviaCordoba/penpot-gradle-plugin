package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** The variant with the error shows the text of the error. */
internal object ErrorTextRule : PenpotComponentCheck {

    override val id: String = "error-text"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.facts.error
                ?.takeIf { subject.drawnStates.error.isNotEmpty() && !subject.hasFieldCopy }
                ?.let { error ->
                    val text: String = error.text
                    val lacks: Boolean =
                        subject.drawnStates.error.any { state ->
                            textsOf(state.drawn).none { it.name.trim() == text && !it.isHidden }
                        }
                    if (lacks) {
                        violation(
                            PenpotComponentRule.Blueprint,
                            "the component has `${error.said}`, and " +
                                "the variant with the error doesn't show a text `$text`: name it so",
                        )
                    }
                }
        }
}
