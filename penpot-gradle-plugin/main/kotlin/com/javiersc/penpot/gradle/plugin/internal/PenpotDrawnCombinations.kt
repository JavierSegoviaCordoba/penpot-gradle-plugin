package com.javiersc.penpot.gradle.plugin.internal

/**
 * The combinations of the values of [properties] that the [variants] of Penpot draw. They are as
 * few [boxes] as they can be, as a day has more than a hundred: each one has some values of each
 * property, and all the combinations of them are drawn.
 */
internal class PenpotDrawnCombinations(
    val properties: List<String>,
    private val variants: List<PenpotVariant>,
) {

    private val drawn: List<List<String>> =
        variants.map { variant -> properties.map(variant.properties::getValue) }.distinct()

    val boxes: List<List<List<String>>> =
        properties.indices.fold(drawn.map { values -> values.map(::listOf) }) { boxes, index ->
            boxes
                .groupBy { box -> box.filterIndexed { at, _ -> at != index } }
                .values
                .map { same ->
                    same.first().mapIndexed { at, values ->
                        if (at == index) same.flatMap { it[at] }.distinct() else values
                    }
                }
        }

    /** A combination of the values of the [properties] isn't drawn. */
    val hasMissing: Boolean =
        properties.indices.fold(1L) { product, at ->
            product * drawn.distinctBy { it[at] }.size
        } > drawn.size
}
