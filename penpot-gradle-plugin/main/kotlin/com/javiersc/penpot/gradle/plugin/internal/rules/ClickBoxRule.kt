package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickEffects

/**
 * A component that is clicked has a box: a background, or space of its own around its content.
 * Without one the code makes up the one of its hover, so two that should be alike, as a link and a
 * checkbox with its text, are of different sizes.
 *
 * A row between the lines of a list isn't told, as its hover keeps off them.
 */
internal object ClickBoxRule : PenpotRule<PenpotClickBoxSubject, String> {

    override val id: String = "click-box"

    override fun check(subject: PenpotClickBoxSubject): List<String> {
        if (subject.component.facts.material != null) return emptyList()
        val around: List<Pair<String, PenpotClickEffects.Look>> =
            subject.looks
                .filter { (_, look) ->
                    look.kind == PenpotClickEffects.Kind.Around && !look.isListed
                }
                .map { (variant, look) -> variant.label() to look }
        return around
            .groupBy({ (_, look) -> missing(look) }, { (label, _) -> label })
            .filterKeys { it != null }
            .map { (missing, labels) ->
                val where: String =
                    if (labels.size == subject.looks.size) "" else " in ${names(labels)}"
                "`${subject.component.name}` is clicked and has neither a background nor space " +
                    "$missing its content$where, so the code makes up the size of its hover: give " +
                    "it a padding at both sides and the height of a sizing token"
            }
    }

    private fun missing(look: PenpotClickEffects.Look): String? =
        when {
            !look.hasSides && !look.hasTops -> "around"
            !look.hasSides -> "at the sides of"
            !look.hasTops -> "above and below"
            else -> null
        }

    private fun names(labels: List<String>): String {
        val more: String = if (labels.size > Shown) " and ${labels.size - Shown} more" else ""
        return labels.take(Shown).joinToString() + more
    }

    /** How many variants a warning names. */
    private const val Shown: Int = 3
}
