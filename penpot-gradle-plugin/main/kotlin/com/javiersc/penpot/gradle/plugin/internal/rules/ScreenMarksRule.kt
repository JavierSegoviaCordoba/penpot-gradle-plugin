package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.string
import com.javiersc.penpot.gradle.plugin.internal.strings

/** The marks after the width of a board are valid. */
internal object ScreenMarksRule : PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation> {

    override val id: String = "screen-marks"

    override fun check(subject: PenpotScreenBoardsSubject): List<PenpotScreenViolation> =
        subject.variants.flatMap { variant ->
            PenpotMarks.ofScreen(variant.strings("marks")).errors.map {
                PenpotScreenViolation(
                    "${variant.string("screen")} [${variant.string("width")}]",
                    PenpotScreenRule.Marks,
                    it,
                )
            }
        }
}
