package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotComponent
import com.javiersc.penpot.gradle.plugin.internal.PenpotFacts
import com.javiersc.penpot.gradle.plugin.internal.PenpotVariant

/**
 * The combinations of the variant properties of a component that its composable takes and Penpot
 * does not draw, as a day that is selected and today. A call can ask for them and gets another
 * variant, so the design is told about them.
 *
 * They are counted and not listed one by one: a row with six properties has more than a thousand.
 */
internal object MissingVariantsRule : PenpotRule<PenpotVariantGroups, String> {

    override val id: String = "missing-variants"

    /** How many of them a warning names. */
    private const val MaxNamed: Int = 5

    /** A calendar and an official component draw their variants in their own way. */
    override fun check(subject: PenpotVariantGroups): List<String> {
        val facts: PenpotFacts = subject.component.facts
        if (facts.material != null || facts.calendar != null) return emptyList()
        return listOfNotNull(warning(subject.component, subject.groups))
    }

    /** What [component] is told, or null if every combination of each of the [groups] is drawn. */
    private fun warning(component: PenpotComponent, groups: List<List<PenpotVariant>>): String? {
        var count = 0L
        val named: MutableList<String> = mutableListOf()
        groups.forEach { variants ->
            val values: Map<String, List<String>> =
                variants
                    .flatMap { it.properties.entries }
                    .groupBy({ it.key }, { it.value })
                    .mapValues { it.value.distinct() }
            val drawn: Set<Map<String, String>> = variants.map { it.properties }.toSet()
            val all: Long = values.values.fold(1L) { product, of -> product * of.size }
            count += all - drawn.size
            // The ones that change one value of a drawn variant, which a call gets to first
            nextTo(variants, values)
                .filterNot { it.properties in drawn }
                .distinctBy { it.properties }
                .take(MaxNamed - named.size)
                .forEach { named += "`${it.label()}`" }
        }
        if (count <= 0L) return null
        val more: String = if (count > named.size) "; and ${count - named.size} more" else ""
        val what: String =
            if (count == 1L) "1 combination of its variants that is"
            else "$count combinations of its variants that are"
        return "`${component.name}` takes $what not drawn in Penpot, so a call with one of them " +
            "draws another variant: ${named.joinToString("; ")}$more. Draw the ones that an app " +
            "needs"
    }

    private fun nextTo(
        variants: List<PenpotVariant>,
        values: Map<String, List<String>>,
    ): Sequence<PenpotVariant> =
        variants.asSequence().flatMap { variant ->
            values.asSequence().flatMap { (property, of) ->
                of.asSequence().map { value ->
                    variant.copy(properties = variant.properties + (property to value))
                }
            }
        }
}
