package com.javiersc.penpot.gradle.plugin.internal

/**
 * The value of the variants at [indexes], as a `when` of the property that tells them apart best,
 * with another one inside for the values of it that aren't enough: a component with many variants
 * would be too long with a line for each one.
 */
internal fun PenpotComponentWriter.nestedValue(
    indexes: List<Int>,
    variants: List<PenpotVariant>,
    values: List<String>,
): String {
    if (indexes.distinctBy(values::get).size == 1) return values[indexes.first()]
    fun parts(property: String): Map<String, List<Int>> = indexes.groupBy {
        variants[it].properties.getValue(property)
    }
    val property: String =
        scopeProperties
            .filter { parts(it).size > 1 }
            .minBy { name -> parts(name).values.sumOf { it.distinctBy(values::get).size } }
    val branches: List<Pair<List<String>, String>> =
        parts(property)
            .map { (value, part) -> value to nestedValue(part, variants, values) }
            .groupBy({ it.second }, { "${enumOf(property)}.${entryName(it.first)}" })
            .map { (value, names) -> names to value }
    if (branches.size == 1) return branches.single().second
    val code: String =
        branches.withIndex().joinToString("; ") { (index, branch) ->
            val (names: List<String>, value: String) = branch
            "${if (index == branches.lastIndex) "else" else names.joinToString()} -> $value"
        }
    readVariants += property
    return "when (${parameterName(property)}) { $code }"
}

/**
 * The default of a slot marked with `()`, declared at [indent]: a lambda with the design's content
 * of each variant, one call if they can share it, else a `when` of the variant, empty in the
 * variants without the layer.
 */
internal fun PenpotComponentWriter.slotDefault(
    calls: List<Call?>,
    indent: String = "    ",
): String = "{\n${slotBody(calls, "$indent    ")}$indent}"

/** The statements of [slotDefault] at [indent]. */
internal fun PenpotComponentWriter.slotBody(calls: List<Call?>, indent: String): String =
    buildString {
        val present: List<Call> = calls.filterNotNull()
        val plan: SealedProperty? = sealed
        when {
            present.size == calls.size && present.all { it.sameShape(present.first()) } ->
                renderCall(merge(present), indent = indent)
            plan != null && scope == null ->
                append(
                    sealedWhen(plan, indent) { sealedValue, inner ->
                        slotBody(sealedValue.indices.map(calls::get), inner)
                    }
                )
            // None of the variants of a value of the sealed property has the layer
            present.isEmpty() -> Unit
            else -> {
                if (scope != null) scopeVaries = true
                val variants: List<PenpotVariant> = scopeVariants
                appendLine("$indent${whenHeader()} {")
                calls.forEachIndexed { index, call ->
                    val isLast: Boolean = index == calls.lastIndex
                    append("$indent    ${branch(variants[index], isLast)} -> ")
                    if (call == null) appendLine("{}")
                    else renderCall(call, indent = "$indent    ", inline = true)
                }
                appendLine("$indent}")
            }
        }
    }

internal fun PenpotComponentWriter.merge(calls: List<Call>): Call {
    val first: Call = calls.first()
    return first.copy(
        arguments =
            first.arguments.indices.map { index ->
                val arguments: List<Arg> = calls.map { it.arguments[index] }
                val nested: List<Call> = arguments.mapNotNull { it.call }
                val name: String? = first.arguments[index].name
                if (nested.size == arguments.size && nested.all { it.sameShape(nested.first()) }) {
                    Arg(name = name, call = merge(nested))
                } else {
                    val values: List<String> = arguments.map { it.text() }
                    val hasLambdas: Boolean = arguments.any { it.isLambda }
                    Arg(
                        name = name,
                        value = value(values, hasLambdas),
                        isLambda = hasLambdas && values.distinct().size == 1,
                    )
                }
            },
        modifiers = first.modifiers.indices.map { i -> merge(calls.map { it.modifiers[i] }) },
        children =
            first.children?.indices?.map { i ->
                merge(calls.map { requireNotNull(it.children)[i] })
            },
    )
}
