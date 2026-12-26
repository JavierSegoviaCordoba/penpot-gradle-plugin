package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickMark
import com.javiersc.penpot.gradle.plugin.internal.PenpotItemClick
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/** Every item of a list has one answer: a link or a mark. */
internal object ItemClickRule : PenpotRule<PenpotItemClickSubject, PenpotScreenViolation> {

    override val id: String = "item-click"

    override fun check(subject: PenpotItemClickSubject): List<PenpotScreenViolation> {
        val click: PenpotItemClick = subject.click
        val marker: PenpotClickMark? = click.marker
        val message: String =
            when {
                marker == null && !click.marked && !click.hasLink ->
                    "has no link nor mark: each item has its own, so link it in the prototype, " +
                        "or write in its name " +
                        "`${PenpotMarks.mark(PenpotMarks.Navigate, "<screen>")}`, " +
                        "`${PenpotMarks.mark(PenpotMarks.External, "<where>")}`, " +
                        "`${PenpotMarks.mark(PenpotMarks.Missing)}` or " +
                        "`${PenpotMarks.mark(PenpotMarks.Action)}`"
                marker != null && marker.kind != PenpotClickKind.External && click.hasLink ->
                    "has $marker and a link: a click does one thing, so keep one"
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
