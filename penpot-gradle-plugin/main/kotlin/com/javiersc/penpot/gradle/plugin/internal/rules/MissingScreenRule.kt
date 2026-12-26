package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickMark
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** The screens that clicks ask for are drawn, unless the build allows missing ones. */
internal object MissingScreenRule : PenpotRule<PenpotMissingClickSubject, PenpotScreenViolation> {

    override val id: String = "missing-screen"

    override fun check(subject: PenpotMissingClickSubject): List<PenpotScreenViolation> {
        if (subject.allowsMissing) return emptyList()
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Navigation,
                "${subject.what}${message(subject.marker)}",
                layer = subject.layers,
            )
        )
    }

    private fun message(marker: PenpotClickMark): String {
        val screen: String = marker.text?.let { "the screen `$it`" } ?: "the screen"
        return "has $marker: $screen isn't drawn yet. Draw it and link the click, or let the " +
            "build go on without it with `allowsMissing` in `screens {}` or " +
            "`-Ppenpot.allowMissing=true`"
    }
}
