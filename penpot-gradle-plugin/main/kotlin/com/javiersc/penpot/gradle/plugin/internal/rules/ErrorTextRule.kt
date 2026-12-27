package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.said

/** The variant with the error shows the text of `@error`. */
internal object ErrorTextRule : PenpotComponentCheck {

    override val id: String = "error-text"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.marks.error
                ?.takeIf { subject.drawnStates.error.isNotEmpty() && !subject.hasFieldCopy }
                ?.let { text ->
                    val lacks: Boolean =
                        subject.drawnStates.error.any { state ->
                            textsOf(state.drawn).none { it.name.trim() == text && !it.isHidden }
                        }
                    if (lacks) {
                        violation(
                            PenpotComponentRule.Annotations,
                            "the component has `${PenpotMarks.said(PenpotMarks.Error, text)}`, and " +
                                "the variant with the error doesn't show a text `$text`: name it so",
                        )
                    }
                }
        }
}
