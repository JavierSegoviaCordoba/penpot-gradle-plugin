package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** Every click answers: with a link, or by saying what it does. */
internal object UnlinkedClickRule : PenpotRule<PenpotClickSubject, PenpotScreenViolation> {

    override val id: String = "unlinked-click"

    override fun check(subject: PenpotClickSubject): List<PenpotScreenViolation> {
        // A click that says something wrong has already been told
        if (!subject.isUnanswered || subject.saysSomething) return emptyList()
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Navigation,
                "${subject.where} goes nowhere in ${subject.widths(subject.clickWidths)}: " +
                    "link it in the prototype, or say " +
                    "`${PenpotDestination.Screen("<screen>").said}`, " +
                    "`${PenpotDestination.Outside("<where>").said}`, " +
                    "`click.missing` or " +
                    "`click.action`",
                layer = subject.layers,
            )
        )
    }
}
