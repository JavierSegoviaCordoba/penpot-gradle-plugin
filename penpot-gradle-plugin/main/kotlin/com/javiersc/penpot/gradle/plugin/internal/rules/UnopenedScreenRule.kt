package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/**
 * Every screen is opened by some click, or by the app from outside with `@entry`, or is the state
 * of another one.
 */
internal object UnopenedScreenRule : PenpotRule<PenpotNavigationGraph, PenpotScreenViolation> {

    override val id: String = "unopened-screen"

    override fun check(subject: PenpotNavigationGraph): List<PenpotScreenViolation> =
        subject.boards.keys
            .filterNot { it in subject.states || it in subject.entries || subject.isOpened(it) }
            .map { key ->
                val name: String = subject.name(key)
                PenpotScreenViolation(
                    name,
                    PenpotScreenRule.Navigation,
                    "no click opens `$name`: link a click to it in the prototype, or write " +
                        "`${PenpotMarks.mark(PenpotMarks.Navigate, PenpotOverlayKind.withoutKind(name))}` " +
                        "in the name of the layer that opens it. If the app opens it from outside, " +
                        "mark its board as `${boardMark(name, PenpotMarks.Entry)}`, and if it is " +
                        "a state of another screen, as `${boardMark(name, PenpotMarks.State)}`",
                )
            }

    /** `Home [wide] @entry`, how the board of a screen is marked. */
    private fun boardMark(screen: String, mark: String): String =
        "${PenpotOverlayKind.withoutKind(screen)} [wide] ${PenpotMarks.mark(mark)}"
}
