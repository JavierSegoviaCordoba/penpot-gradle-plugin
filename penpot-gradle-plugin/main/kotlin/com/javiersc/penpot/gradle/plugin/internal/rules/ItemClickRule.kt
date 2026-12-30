package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickAnswer
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotDestination
import com.javiersc.penpot.gradle.plugin.internal.PenpotItemClick
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** Every item of a list has one answer: a link, or what it does. */
internal object ItemClickRule : PenpotRule<PenpotItemClickSubject, PenpotScreenViolation> {

    override val id: String = "item-click"

    override fun check(subject: PenpotItemClickSubject): List<PenpotScreenViolation> {
        val click: PenpotItemClick = subject.click
        val answer: PenpotClickAnswer? = click.answer
        val message: String =
            when {
                answer == null && !click.saysSomething && !click.hasLink ->
                    "goes nowhere: each item has its own, so link it in the prototype, " +
                        "or say " +
                        "`${PenpotDestination.Screen("<screen>").said}`, " +
                        "`${PenpotDestination.Outside("<where>").said}`, " +
                        "`click.missing` or " +
                        "`click.action`"
                answer != null && answer.kind != PenpotClickKind.External && click.hasLink ->
                    "has $answer and a link: a click does one thing, so keep one"
                else -> return emptyList()
            }
        val item: String = click.text?.let { " `$it`" }.orEmpty()
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Navigation,
                "`${click.layers.joinToString(" › ")}`, the item$item, $message",
                layer = click.layers,
            )
        )
    }
}
