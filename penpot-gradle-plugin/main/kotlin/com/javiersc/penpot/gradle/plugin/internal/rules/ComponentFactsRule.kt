package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotFact
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant
import com.javiersc.penpot.gradle.plugin.internal.componentErrors

/**
 * What a component says can be together, and else every variant says it. With something wrong, the
 * rest isn't looked at.
 */
internal object ComponentFactsRule : PenpotComponentCheck {

    override val id: String = "component-facts"

    override val stopsTheRest: Boolean = true

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        of(subject.component.name, subject.source)

    /** The ones of [component], told as of [name]: of a skipped component they are told too. */
    fun of(name: String, component: PenpotComponent): List<PenpotComponentViolation> =
        errors(component).map {
            PenpotComponentViolation(name, PenpotComponentRule.Blueprint, it)
        }

    private fun errors(component: PenpotComponent): List<String> {
        val variants: List<PenpotVariant> = component.variants
        fun List<PenpotVariant>.which(): String =
            if (size == 1) "the variant ${single().label()} has"
            else "the variants ${joinToString { it.label() }} have"
        val errors: Map<String, List<PenpotVariant>> =
            variants
                .flatMap { variant -> variant.facts.componentErrors().map { it to variant } }
                .groupBy({ it.first }, { it.second })
        if (errors.isNotEmpty()) {
            return errors.map { (error, wrong) ->
                val where: String =
                    if (wrong.size == variants.size) ""
                    else wrong.joinToString(prefix = " (", postfix = ")") { it.label() }
                "$error$where"
            }
        }
        // A variant without a click isn't clicked, but the ones that have it agree on how
        val clicks: Map<PenpotClickable, List<PenpotVariant>> =
            variants.filter { it.facts.clickable != null }.groupBy { it.facts.clickable!! }
        if (clicks.size > 1) {
            return listOf(
                "its variants are clicked in different ways: " +
                    clicks.entries.joinToString("; ") { (clickable, having) ->
                        "${having.joinToString { it.label() }} " +
                            "${if (having.size == 1) "has" else "have"} " +
                            "`${PenpotFact.Click(clickable).said}`"
                    } +
                    ": say the same in every variant that is clicked"
            )
        }
        val all: List<PenpotFact> =
            variants.flatMap { it.facts.all }.filter { it !is PenpotFact.Click }.distinct()
        return all.associateWith { fact -> variants.filter { fact in it.facts.all } }
            .filterValues { it.size < variants.size }
            .map { (fact, having) ->
                "only ${having.which()} `${fact.said}`: say it in every variant, or remove it"
            }
    }
}
