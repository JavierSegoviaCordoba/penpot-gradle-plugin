package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.facts
import com.javiersc.penpot.gradle.plugin.internal.screenErrors
import com.javiersc.penpot.gradle.plugin.internal.string

/** What a board says of its screen can be together. */
internal object ScreenFactsRule : PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation> {

    override val id: String = "screen-facts"

    override fun check(subject: PenpotScreenBoardsSubject): List<PenpotScreenViolation> =
        subject.variants.flatMap { variant ->
            variant.facts.screenErrors().map {
                PenpotScreenViolation(
                    "${variant.string("screen")} [${variant.string("width")}]",
                    PenpotScreenRule.Blueprint,
                    it,
                )
            }
        }
}
