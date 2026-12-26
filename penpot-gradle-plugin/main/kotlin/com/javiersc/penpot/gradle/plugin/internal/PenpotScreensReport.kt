package com.javiersc.penpot.gradle.plugin.internal

/** Its [PenpotGeneratedStrings.undecided] texts have their own part of the report. */
internal val PenpotGeneratedScreens.allWarnings: List<String>
    get() =
        warnings +
            mismatches
                .filter { it.rule != PenpotScreenRule.Texts }
                .map(PenpotScreenViolation::toString)
                .distinct()

/**
 * The generated screens, the ones that break a rule, with why, what the design lacks, and the links
 * of its prototype.
 */
internal fun PenpotGeneratedScreens.textReport(): String = buildString {
    appendLine("Generated: ${generated.size}")
    generated.forEach { (screen, widths) ->
        appendLine("  $screen ${widths.joinToString(" ") { "[$it]" }}")
    }
    appendLine()
    if (underConstruction.isNotEmpty()) {
        appendLine("Under construction: ${underConstruction.size}")
        underConstruction.forEach { appendLine("  - $it") }
        appendLine()
    }
    appendLine("Violations: ${violations.size}")
    violations
        .groupBy { it.screen }
        .forEach { (screen, violations) ->
            appendLine("  $screen (${violations.size})")
            violations.forEach { appendLine("    - ${it.message}") }
        }
    appendLine()
    appendLine("The design lacks: ${lacks.size}")
    lacks.forEach { appendLine("  - $it") }
    appendLine()
    appendLine("Warnings: ${allWarnings.size}")
    allWarnings.forEach { appendLine("  - $it") }
    appendLine()
    appendLine("Links: ${links.size}")
    links.forEach { appendLine("  - $it") }
    appendLine()
    appendLine("Clicks without a link nor mark: ${unlinked.size}")
    unlinked.forEach { appendLine("  - $it") }
    appendLine()
    appendLine("Missing screens, which clicks say aren't drawn yet: ${missing.size}")
    missing.forEach { screen ->
        appendLine("  - ${screen.name ?: "without a name"}")
        screen.clicks.forEach { appendLine("      $it") }
    }
    appendLine()
    appendLine("Clicks that leave the app and don't come back: ${leaving.size}")
    leaving.forEach { appendLine("  - $it") }
    appendLine()
    appendLine(
        "Groups of tabs where none has a link nor a mark, taken as options of the same screen: ${tabChoices.size}"
    )
    tabChoices.forEach { appendLine("  - $it") }
    appendLine()
    appendLine("States that no click opens, which only informs: ${closedStates.size}")
    closedStates.forEach { appendLine("  - $it") }
    strings?.let { appendStrings(it) }
}

private fun StringBuilder.appendStrings(strings: PenpotGeneratedStrings) {
    appendLine()
    appendLine("Strings: ${strings.entries.size}")
    appendLine()
    appendLine(
        "Texts with words and a number or a quote, which are parameters until a mark says if they are data, with `@data`, or strings, with `@string` or `@plural`: ${strings.undecided.size}"
    )
    strings.undecided.forEach { appendLine("  - $it") }
    appendLine()
    appendLine(
        "Layers with many texts, which are strings: if they are data, as names, mark them with `@data` in their mains, and if not with `@string`, and they leave this list: ${strings.review.size}"
    )
    strings.review.forEach { appendLine("  - $it") }
    appendLine()
    appendLine(
        "Texts of lists, which are data: if they are fixed options, as the tabs of a menu, mark them with `@string`, and if not with `@data`, and they leave this list: ${strings.lists.size}"
    )
    strings.lists.forEach { appendLine("  - $it") }
    appendLine()
    appendLine(
        "Strings that look like a name: if they are data, mark them with `@data`, and if not with `@string`, and they leave this list: ${strings.names.size}"
    )
    strings.names.forEach { appendLine("  - $it") }
    appendLine()
    appendLine(
        "Strings of one word that are in several places, which can be other words in another language: give one its own key, as `@string: status.open`, if they are: ${strings.roles.size}"
    )
    strings.roles.forEach { appendLine("  - $it") }
}
