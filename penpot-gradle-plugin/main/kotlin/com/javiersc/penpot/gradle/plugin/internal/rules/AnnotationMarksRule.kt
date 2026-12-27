package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant
import com.javiersc.penpot.gradle.plugin.internal.said

/**
 * The lines of the annotations of a component are valid, and else its marks are in every variant.
 * With a wrong one, the other marks aren't looked at.
 */
internal object AnnotationMarksRule : PenpotComponentCheck {

    override val id: String = "annotation-marks"

    override val stopsTheRest: Boolean = true

    override fun check(subject: PenpotComponentSubject): List<PenpotComponentViolation> =
        of(subject.component.name, subject.source)

    /** The ones of [component], told as of [name]: of a skipped component they are told too. */
    fun of(name: String, component: PenpotComponent): List<PenpotComponentViolation> =
        errors(component).map {
            PenpotComponentViolation(name, PenpotComponentRule.Annotations, it)
        }

    private fun errors(component: PenpotComponent): List<String> {
        val variants: List<PenpotVariant> = component.variants
        fun List<PenpotVariant>.which(): String =
            if (size == 1) "the variant ${single().label()} has"
            else "the variants ${joinToString { it.label() }} have"
        val errors: Map<String, List<PenpotVariant>> =
            variants
                .flatMap { variant -> variant.marks.errors.map { it to variant } }
                .groupBy({ it.first }, { it.second })
        if (errors.isNotEmpty()) {
            return errors.map { (error, wrong) ->
                val where: String =
                    if (wrong.size == variants.size) ""
                    else wrong.joinToString(prefix = " (", postfix = ")") { it.label() }
                "$error$where"
            }
        }
        // A variant without `@clickable` isn't clicked, but the ones that have it agree on how
        val clicks: Map<PenpotClickable, List<PenpotVariant>> =
            variants.filter { it.marks.clickable != null }.groupBy { it.marks.clickable!! }
        if (clicks.size > 1) {
            return listOf(
                "its variants are clicked in different ways: " +
                    clicks.entries.joinToString("; ") { (clickable, having) ->
                        "${having.joinToString { it.label() }} " +
                            "${if (having.size == 1) "has" else "have"} " +
                            "`${PenpotMarks.said(PenpotMarks.Clickable, clickable.value)}`"
                    } +
                    ": say the same in every variant that is clicked"
            )
        }
        val all: List<String> =
            variants
                .flatMap { it.marks.marks }
                .filter { !it.startsWith(PenpotMarks.mark(PenpotMarks.Clickable)) }
                .distinct()
        return all.associateWith { mark -> variants.filter { mark in it.marks.marks } }
            .filterValues { it.size < variants.size }
            .map { (mark, having) ->
                "only ${having.which()} `${PenpotMarks.said(mark)}`: add it to every variant, or " +
                    "remove it"
            }
    }
}
