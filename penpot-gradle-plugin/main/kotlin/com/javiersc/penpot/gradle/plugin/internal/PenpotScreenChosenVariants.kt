package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The variant [drawn] in the design, which the app can change if it also chooses the text
 * of the copy among several ones: a status with other words has its own color.
 */
internal fun PenpotScreenWriter.chosenVariant(
    node: JsonObject,
    api: PenpotComponentApi,
    parameter: PenpotComponentParameter,
    path: List<String>,
    drawn: String,
): String {
    // The `state` of a button is what is done with it, whatever its text says
    if (parameter.layer == "state") return drawn
    if (literal > 0 || drawsNotice || path.isEmpty() || !choosesText(node, api))
        return drawn
    fun leaf(local: String): ScreenLeaf =
        ScreenLeaf(
            path = path,
            local = local,
            type = "${parameter.type}?",
            sample = "null",
            imports = parameter.imports,
            doc =
                "the `${parameter.layer}` of ${path.joinToString(" › ") { "`$it`" }}, which goes with its text, or null for the one of the design.",
            isOptional = true,
        )
    val named: ScreenLeaf = leaf(parameter.name)
    // The board of the other width can draw it with another enum, as the one of its size
    val isTaken: Boolean = leaves[named.key]?.let { it.type != named.type } == true
    val ownName: String = parameter.type.removePrefix(api.function).toCamelName()
    return "${placeholder(if (isTaken) leaf(ownName) else named)} ?: $drawn"
}

/** If the app chooses a text of the [copy] of [api] among several strings. */
internal fun PenpotScreenWriter.choosesText(copy: JsonObject, api: PenpotComponentApi): Boolean =
    hasChosenText(copy) || generator.mains[api.penpotName].orEmpty().any(::hasChosenText)

/** The copies inside it have their own variants. */
internal fun PenpotScreenWriter.hasChosenText(layer: JsonObject): Boolean =
    layer.objects("children").any { child ->
        if (child.string("type") == "text") generator.stringRules?.rule(child)?.isChosen == true
        else child.child("copy") == null && hasChosenText(child)
    }
