package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotHandChanges
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** A copy changes by hand something that the code doesn't have. */
internal object CopyChangeRule : PenpotRule<PenpotCopyChangeSubject, PenpotScreenViolation> {

    override val id: String = "copy-change"

    override fun check(subject: PenpotCopyChangeSubject): List<PenpotScreenViolation> {
        if (subject.change.isDrawn) return emptyList()
        return listOf(
            PenpotScreenViolation(
                subject.copies.first(),
                PenpotScreenRule.Overrides,
                "${subject.change.sentence(subject.copies.size)}, which the code doesn't have: " +
                    "put it in the component, or make a variant",
            )
        )
    }
}

/** A change by hand, with the boards of the copies that have it. */
internal class PenpotCopyChangeSubject(
    val change: PenpotHandChanges.Change,
    val copies: List<String>,
)
