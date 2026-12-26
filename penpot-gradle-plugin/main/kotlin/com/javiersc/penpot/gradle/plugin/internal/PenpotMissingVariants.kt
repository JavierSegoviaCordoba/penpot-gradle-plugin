package com.javiersc.penpot.gradle.plugin.internal

/**
 * The combinations of the variant properties of a component that its composable takes and Penpot
 * does not draw, as a day that is selected and today. A call can ask for them and gets another
 * variant, so the design is told about them.
 *
 * They are counted and not listed one by one: a row with six properties has more than a thousand.
 */
internal object PenpotMissingVariants {

    /** How many of them a warning names. */
    private const val MaxNamed: Int = 5

    /**
     * What [component] is told, or null if every combination is drawn. Each group of [groups] has
     * the variants that the composable tells apart by every combination of their values: all of
     * them, or the ones of each value of the property that is a sealed interface.
     */
    fun warning(component: PenpotComponent, groups: List<List<PenpotVariant>>): String? {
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
