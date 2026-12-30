package com.javiersc.penpot.gradle.plugin.internal

/**
 * The variant [drawn] in the design, which the app can change if Penpot Blueprint says that its
 * property is of the app, as the color of a status, which goes with its words.
 */
internal fun PenpotScreenWriter.chosenVariant(
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    drawn: String,
): String {
    val isOfApp: Boolean = parameter.layer in api.facts.variants?.chosenByApp.orEmpty()
    if (!isOfApp || literal > 0 || drawsNotice || path.isEmpty()) return drawn
    fun leaf(local: String): ScreenLeaf =
        ScreenLeaf(
            path = path,
            local = local,
            type = "${parameter.type}?",
            sample = "null",
            imports = parameter.imports,
            doc =
                "the `${parameter.layer}` of ${path.joinToString(" › ") { "`$it`" }}, or null for the one of the design.",
            isOptional = true,
        )
    val named: ScreenLeaf = leaf(parameter.name)
    // The board of the other width can draw it with another enum, as the one of its size
    val isTaken: Boolean = leaves[named.key]?.let { it.type != named.type } == true
    val ownName: String = parameter.type.removePrefix(api.function).toCamelName()
    return "${placeholder(if (isTaken) leaf(ownName) else named)} ?: $drawn"
}
