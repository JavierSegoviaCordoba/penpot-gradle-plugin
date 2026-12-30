package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotTokenKind

/** The duration of the focus is a number. */
internal object FocusedTokenRule : PenpotComponentCheck {

    override val id: String = "focused-token"

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        subject.findings {
            subject.facts.focused?.let { focused ->
                val token: String = focused.duration ?: return@let
                if (subject.tokensByName[token]?.type !in PenpotTokenKind.Float.types) {
                    violation(
                        PenpotComponentRule.Tokens,
                        "the component has the duration `$token` in `${focused.said}`, " +
                            "which isn't a number token: say one with its milliseconds, or " +
                            "none",
                    )
                }
            }
        }
}
