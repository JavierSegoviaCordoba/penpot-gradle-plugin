package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.string

/** A screen has one board of each width. */
internal object DuplicatedBoardRule : PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation> {

    override val id: String = "duplicated-board"

    override fun check(subject: PenpotScreenBoardsSubject): List<PenpotScreenViolation> =
        subject.duplicated.map { width ->
            val boards: String =
                subject.variants
                    .filter { it.string("width") == width }
                    .joinToString(" and ") { "`${it.string("screen")} [$width]`" }
            PenpotScreenViolation(
                subject.reported,
                PenpotScreenRule.Boards,
                "there are several boards $boards: rename one",
            )
        }
}
