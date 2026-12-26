package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** Every click answers: with a link, or with a mark that says what it does. */
internal object UnlinkedClickRule : PenpotRule<PenpotClickSubject, PenpotScreenViolation> {

    override val id: String = "unlinked-click"

    override fun check(subject: PenpotClickSubject): List<PenpotScreenViolation> {
        // A click with a mark that is wrong has already been told
        if (!subject.isUnanswered || subject.hasMarks) return emptyList()
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Navigation,
                "${subject.where} has no link nor mark in ${subject.widths(subject.clickWidths)}: " +
                    "link it in the prototype, or write in its name " +
                    "`${PenpotMarks.mark(PenpotMarks.Navigate, "<screen>")}`, " +
                    "`${PenpotMarks.mark(PenpotMarks.External, "<where>")}`, " +
                    "`${PenpotMarks.mark(PenpotMarks.Missing)}` or " +
                    "`${PenpotMarks.mark(PenpotMarks.Action)}`",
                layer = subject.layers,
            )
        )
    }
}
