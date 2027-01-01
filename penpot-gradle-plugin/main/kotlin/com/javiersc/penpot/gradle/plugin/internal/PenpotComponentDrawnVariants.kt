package com.javiersc.penpot.gradle.plugin.internal

/**
 * The variants that a call can ask for, in the groups that the code tells apart, without the
 * properties that change nothing, as any value of them is right.
 */
internal fun PenpotComponentWriter.askedVariants(): List<List<PenpotVariant>> {
    val told: Set<String> = readVariants + branchedVariants + setOfNotNull(sealed?.property)
    return (sealed?.values?.map { it.variants } ?: listOf(component.variants)).map { variants ->
        (propertyNames - told)
            .filter { property -> isSameInAll(property, variants) }
            .fold(variants) { rest, property ->
                rest
                    .map { it.copy(properties = it.properties - property) }
                    .distinctBy { it.properties }
            }
    }
}

/**
 * The [variants] are drawn equal with any value of [property], which the code doesn't read: the
 * design has them with one and with another, and the rest the same. Without that, as with two
 * variants that change in everything, nobody knows what a combination of both looks like.
 */
private fun isSameInAll(property: String, variants: List<PenpotVariant>): Boolean {
    val together: List<Set<String?>> =
        variants
            .groupBy { it.properties - property }
            .values
            .map { same -> same.map { it.properties[property] }.toSet() }
    val all: Set<String?> = variants.map { it.properties[property] }.toSet()
    var known: Set<String?> = all.take(1).toSet()
    while (true) {
        val more: Set<String?> = together.filter { it.any(known::contains) }.flatten().toSet()
        if (more.size == known.size) return known.size == all.size
        known = more
    }
}

/**
 * The first statements of the composable, which fail for a combination of variants that Penpot
 * doesn't draw, as the last branch of a `when` would draw another one. Nothing if all of them are,
 * or for a calendar and an official component, which draw their variants in their own way. Call it
 * with the rest of the code already written, as it only asks for what that one reads.
 */
internal fun PenpotComponentWriter.requireDrawnVariants(): String {
    if (facts.material != null || facts.calendar != null) return ""
    val plan: SealedProperty? = sealed
    val asked: List<List<PenpotVariant>> = askedVariants()
    if (plan == null) return required(asked.single(), "${functionName}Drawn", "    ")
    return buildString {
        plan.values.zip(asked).forEach { (value, variants) ->
            val name = "${value.type.replace(".", "")}Drawn"
            val code: String = inScope(value) { required(variants, name, "            ") }
            if (code.isEmpty()) return@forEach
            val property: String = parameterName(plan.property)
            appendLine("    if ($property is ${value.type}) {")
            appendLine("        with($property) {")
            append(code)
            appendLine("        }")
            appendLine("    }")
        }
    }
}

/** The call for the [variants], whose combinations are the private value [name]. */
private fun PenpotComponentWriter.required(
    variants: List<PenpotVariant>,
    name: String,
    indent: String,
): String {
    val properties: List<String> =
        variants.first().properties.keys.filter { property ->
            variants.distinctBy { it.properties[property] }.size > 1
        }
    val combinations = PenpotDrawnCombinations(properties, variants)
    if (!combinations.hasMissing) return ""
    helpers += RequireDrawn
    helpers += buildString {
        appendLine(
            "/** The variants that Penpot draws: each line has all the combinations of its values. */"
        )
        appendLine("private val $name: List<List<Set<Enum<*>>>> =")
        appendLine("    listOf(")
        combinations.boxes.forEach { box ->
            val sets: String =
                box.zip(properties).joinToString { (values, property) ->
                    values.joinToString(prefix = "setOf(", postfix = ")") {
                        "${enumOf(property)}.${entryName(it)}"
                    }
                }
            appendLine("        listOf($sets),")
        }
        appendLine("    )")
    }
    val fixed: PenpotVariant = variants.first()
    val own: String = sealed?.property?.let { " / $it=${fixed.properties.getValue(it)}" }.orEmpty()
    return buildString {
        appendLine("${indent}requireDrawn(")
        appendLine("$indent    component = \"${"${component.name}$own".inQuotes()}\",")
        appendLine("$indent    asked =")
        appendLine("$indent        listOf(")
        properties.forEach {
            appendLine("$indent            \"${parameterName(it)}\" to ${parameterName(it)},")
        }
        appendLine("$indent        ),")
        appendLine("$indent    drawn = $name,")
        appendLine("$indent)")
    }
}

private fun String.inQuotes(): String =
    replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
