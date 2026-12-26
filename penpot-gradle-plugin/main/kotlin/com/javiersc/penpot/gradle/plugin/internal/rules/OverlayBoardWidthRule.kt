package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.string

/** The board of an overlay has the width of its kind, as a drawer is narrow. */
internal object OverlayBoardWidthRule :
    PenpotRule<PenpotScreenBoardsSubject, PenpotScreenViolation> {

    override val id: String = "overlay-board-width"

    override fun check(subject: PenpotScreenBoardsSubject): List<PenpotScreenViolation> =
        subject.misplaced.map { variant ->
            val board: String = variant.string("screen").orEmpty()
            val kind: PenpotOverlayKind = PenpotOverlayKind.of(board)!!.second
            PenpotScreenViolation(
                board,
                PenpotScreenRule.Boards,
                "a ${kind.suffix} is a `[${kind.widths.single()}]` board: rename " +
                    "`$board [${variant.string("width")}]`",
            )
        }
}
