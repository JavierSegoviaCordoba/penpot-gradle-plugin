package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation

/** An icon or an image has a name that the code can read it by, and only it. */
internal object DrawingNameRule : PenpotRule<PenpotDrawingNameSubject, PenpotComponentViolation> {

    override val id: String = "drawing-name"

    override fun check(subject: PenpotDrawingNameSubject): List<PenpotComponentViolation> {
        val message: String =
            when {
                subject.isNameless -> "its name has no letters nor numbers: give it one with them"
                subject.namesakes.isNotEmpty() ->
                    "it is `${subject.access}`, as " +
                        "${subject.namesakes.joinToString { "`$it`" }}: rename one"
                subject.isGroup ->
                    "it is `${subject.access}`, which has other images inside: rename one"
                else -> return emptyList()
            }
        return listOf(PenpotComponentViolation(subject.label, PenpotComponentRule.Names, message))
    }
}
