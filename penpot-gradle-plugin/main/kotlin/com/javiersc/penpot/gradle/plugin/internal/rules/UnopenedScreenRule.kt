package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotOverlayKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/**
 * Every screen is opened by some click, or by the app from outside, or is the state of another one.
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
                    "no click opens `$name`: link a click to it in the prototype, or say " +
                        "`${PenpotDestination.Screen(PenpotOverlayKind.withoutKind(name)).said}` " +
                        "in the layer that opens it. If the app opens it from outside, " +
                        "say `screen.outside` in its board, and if it is " +
                        "a state of another screen, `screen.state`",
                )
            }
}
