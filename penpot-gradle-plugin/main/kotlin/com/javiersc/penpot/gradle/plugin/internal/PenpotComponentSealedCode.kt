package com.javiersc.penpot.gradle.plugin.internal

/** The sealed interface of [plan], with a class for each value that holds its [members]. */
internal fun PenpotComponentWriter.sealedInterface(
    plan: SealedProperty,
    members: Map<SealedValue, List<Param>>,
): String = buildString {
    appendLine("/**")
    appendLine(
        " * The `${plan.property}` variants of [$functionName], as Penpot names them, each " +
            "one with what only its variants have."
    )
    appendLine(" */")
    appendLine("public sealed interface ${plan.type} {")
    plan.values.forEach { sealedValue ->
        val fields: List<Param> = members.getValue(sealedValue)
        val name: String = entryName(sealedValue.value)
        val doc = "The `${plan.property}=${sealedValue.value}` variants."
        appendLine()
        if (fields.isEmpty()) {
            appendLine("    /** $doc */")
            appendLine("    public data object $name : ${plan.type}")
            return@forEach
        }
        appendLine("    /**")
        appendLine("     * $doc")
        appendLine("     *")
        fields.forEach {
            appendLine("     * @property ${it.name.removeSurrounding("`")} ${it.doc}")
        }
        appendLine("     */")
        appendLine("    public data class $name(")
        fields.forEach { field ->
            val default: String = field.default?.let { " = $it" }.orEmpty()
            appendLine("        public val ${field.name}: ${field.type}$default,")
        }
        appendLine("    ) : ${plan.type}")
    }
    appendLine("}")
    appendLine()
}
