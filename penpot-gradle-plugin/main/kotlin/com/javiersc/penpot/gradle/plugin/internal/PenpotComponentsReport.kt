package com.javiersc.penpot.gradle.plugin.internal

/**
 * The report of a component generation: the generated components, how many are excluded, the ones
 * written by hand, the ones that are not generated, and their violations grouped by rule with
 * counts, the rules with more violations first, so the design system can be fixed rule by rule.
 */
internal fun PenpotGeneratedComponents.textReport(): String = buildString {
    appendLine("Generated Penpot components: ${generated.size}")
    generated.forEach { appendLine("- $it") }
    appendLine()
    val byComponent: Map<String, List<PenpotComponentViolation>> = violations.groupBy {
        it.component
    }
    listOf("icons" to icons, "images" to images)
        .filter { (_, names) -> names.isNotEmpty() }
        .forEach { (what, names) ->
            appendLine("Generated Penpot $what: ${names.size}")
            names.sorted().forEach { appendLine("- $it") }
            appendLine()
        }
    if (excluded.isNotEmpty()) {
        appendLine("Excluded Penpot components: ${excluded.size}")
        appendLine()
    }
    if (skipped.isNotEmpty()) {
        appendLine(
            "Not generated, as Penpot Blueprint says that they are `custom`: ${skipped.size}"
        )
        skipped.forEach { appendLine("- $it") }
        appendLine()
    }
    if (systemBars.isNotEmpty()) {
        appendLine("Not generated, as the system draws them: ${systemBars.size}")
        systemBars.forEach { appendLine("- $it") }
        appendLine()
    }
    if (custom.isNotEmpty()) {
        appendLine("Written by hand, by the name of their `custom`: ${custom.size}")
        custom.forEach { (component, name) ->
            appendLine("- $component: `$name`")
        }
        appendLine()
    }
    if (officials.isNotEmpty()) {
        appendLine("Official components in the theme of Material 3: ${officials.size}")
        officials.forEach { official ->
            val unused: String =
                if (official.unusedTokens.isEmpty()) ""
                else
                    ", which doesn't use the tokens " +
                        official.unusedTokens.joinToString { "`$it`" }
            appendLine("- ${official.component}: `${official.official}`$unused")
        }
        appendLine()
    }
    appendLine("Penpot components that are not generated: ${byComponent.size}")
    byComponent.forEach { (component, list) -> appendLine("- $component (${list.size})") }
    appendLine()
    appendLine("Violations by rule: ${violations.size}")
    PenpotComponentRule.entries
        .map { rule -> rule to violations.filter { it.rule == rule } }
        .filter { (_, list) -> list.isNotEmpty() }
        .sortedByDescending { (_, list) -> list.size }
        .forEach { (rule, list) ->
            appendLine("- ${rule.name}, ${rule.description}: ${list.size}")
            list.forEach { appendLine("  - $it") }
        }
    if (warnings.isNotEmpty()) {
        appendLine()
        appendLine("Warnings:")
        warnings.forEach { appendLine("- $it") }
    }
}

/**
 * The error of `strict`: every violation, by component, with how to fix it in Penpot, and where the
 * report is.
 */
internal fun PenpotGeneratedComponents.strictError(reportPath: String): String = buildString {
    val byComponent: Map<String, List<PenpotComponentViolation>> = violations.groupBy {
        it.component
    }
    appendLine(
        "The Penpot components must be fully defined. Violations: " +
            "${violations.size}, components: ${byComponent.size}"
    )
    byComponent.forEach { (component, list) ->
        appendLine()
        appendLine("$component (${list.size})")
        list.forEach { appendLine("  - ${it.message}") }
    }
    appendLine()
    appendLine("Fix them in Penpot and build again.")
    append("Report: $reportPath")
}
