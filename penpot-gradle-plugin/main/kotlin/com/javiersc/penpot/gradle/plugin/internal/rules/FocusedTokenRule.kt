package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokenKind
import com.javiersc.penpot.gradle.plugin.internal.said

/** The token of `@focused` is a number. */
internal object FocusedTokenRule : PenpotComponentCheck {

    override val id: String = "focused-token"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.marks.focusedDuration?.let { token ->
                if (subject.tokensByName[token]?.type !in PenpotTokenKind.Float.types) {
                    violation(
                        PenpotComponentRule.Tokens,
                        "the component has `${PenpotMarks.said(PenpotMarks.Focused, token)}`, " +
                            "which isn't a number token: write one with its milliseconds, or " +
                            "only `${PenpotMarks.said(PenpotMarks.Focused)}`",
                    )
                }
            }
        }
}
