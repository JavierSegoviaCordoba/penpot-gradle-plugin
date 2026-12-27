package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.said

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
                "${subject.where} goes nowhere in ${subject.widths(subject.clickWidths)}: " +
                    "link it in the prototype, or say " +
                    "`${PenpotMarks.said(PenpotMarks.Navigate, "<screen>")}`, " +
                    "`${PenpotMarks.said(PenpotMarks.External, "<where>")}`, " +
                    "`${PenpotMarks.said(PenpotMarks.Missing)}` or " +
                    "`${PenpotMarks.said(PenpotMarks.Action)}`",
                layer = subject.layers,
            )
        )
    }
}
