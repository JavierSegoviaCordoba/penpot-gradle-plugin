package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickAnswer
import com.javiersc.penpot.gradle.plugin.internal.PenpotClickKind
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation

/**
 * What a click does instead of a link is the same in every width, and only the one that leaves the
 * app has a link, the one back.
 */
internal object ClickAnswerRule : PenpotRule<PenpotClickSubject, PenpotScreenViolation> {

    override val id: String = "click-answer"

    override fun check(subject: PenpotClickSubject): List<PenpotScreenViolation> {
        val answer: PenpotClickAnswer = subject.answers.values.firstOrNull() ?: return emptyList()
        val answers: Map<String, PenpotClickAnswer> = subject.answers
        val other: List<String> = answers.filterValues { it != answer }.keys.toList()
        val bare: List<String> =
            subject.clickWidths.filter { it !in answers && it !in subject.links }
        val links: List<String> = subject.links.keys.toList()
        val message: String =
            when {
                other.isNotEmpty() ->
                    "has $answer in ${subject.widths(answers.filterValues { it == answer }.keys)} " +
                        "and does something else in ${subject.widths(other)}: say the same in every width"
                bare.isNotEmpty() ->
                    "has $answer only in ${subject.widths(answers.keys)}: say it in " +
                        "${subject.widths(bare)} too, or remove it"
                answer.kind != PenpotClickKind.External && links.isNotEmpty() ->
                    "has $answer in ${subject.widths(answers.keys)} and a link in " +
                        "${subject.widths(links)}: a click does one thing, so keep one"
                else -> return emptyList()
            }
        return listOf(
            PenpotScreenViolation(
                subject.screen,
                PenpotScreenRule.Navigation,
                "${subject.where} $message",
                layer = subject.layers,
            )
        )
    }
}
