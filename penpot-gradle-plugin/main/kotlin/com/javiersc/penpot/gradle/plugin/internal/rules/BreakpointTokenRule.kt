package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** The design system says from which width the screens are wide. */
internal object BreakpointTokenRule : PenpotRule<Set<String>, PenpotScreenViolation> {

    override val id: String = "breakpoint-token"

    /** The name of the token. */
    const val Token: String = "breakpoint.wide"

    override fun check(subject: Set<String>): List<PenpotScreenViolation> {
        if (Token in subject) return emptyList()
        return listOf(
            PenpotScreenViolation(
                PenpotScreenViolation.Everywhere,
                PenpotScreenRule.Tokens,
                "the token `$Token` doesn't exist: add it to the design system, as the width " +
                    "from which the screens are wide",
            )
        )
    }
}
